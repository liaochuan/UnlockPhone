#requires -Version 5.1
<#
.SYNOPSIS
    Builds, verifies and packages the signed release APK of UnlockPhone (default: arm64-v8a only).

.DESCRIPTION
    Settings are read from package.local.json (gitignored). Relative paths inside the config
    file are resolved against the config file's directory. The script:
      1. validates the JDK, Android SDK, keystore and project files;
      2. optionally runs a clean build;
      3. runs :app:testDebugUnitTest unless -SkipTests is given;
      4. builds :app:assembleRelease for the requested ABI(s), default arm64-v8a;
      5. verifies the APK contains exactly the requested ABI set;
      6. verifies the APK signature with apksigner;
      7. copies the verified APK to dist/ and prints its size and SHA-256.

    Signing passwords are only kept in package.local.json and passed to Gradle through
    process environment variables. They are never accepted as command-line arguments,
    are never printed, and all environment changes are restored when the script exits.

    Config fields:
      androidHome, javaHome, storeFile, keyAlias, storePassword, keyPassword
      optional: storeType (default PKCS12)

.EXAMPLE
    .\package.ps1

.EXAMPLE
    .\package.ps1 -SkipTests -Clean

.EXAMPLE
    .\package.ps1 -Abi "arm64-v8a,x86_64" -OutputDir .\dist
#>
[CmdletBinding()]
param(
    [string]$ConfigFile = '',
    [string]$OutputDir = '',
    [string[]]$Abi = @('arm64-v8a'),
    [switch]$SkipTests,
    [switch]$Clean
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
}
catch {
}

function Fail([string]$Message) {
    throw [System.InvalidOperationException]::new($Message)
}

function Get-ConfigValue([string]$Name, [switch]$NoTrim) {
    $property = $script:config.PSObject.Properties[$Name]
    if ($null -eq $property -or $null -eq $property.Value) {
        return ''
    }
    $value = [string]$property.Value
    if ($NoTrim) {
        return $value
    }
    return $value.Trim()
}

function Resolve-ConfigPath([string]$Value, [string]$BaseDirectory, [string]$Label, [string]$PathType) {
    if (-not [System.IO.Path]::IsPathRooted($Value)) {
        $candidate = Join-Path $BaseDirectory $Value
    }
    else {
        $candidate = $Value
    }
    if (-not (Test-Path -LiteralPath $candidate -PathType $PathType)) {
        Fail "$Label does not exist ($PathType): $Value (resolved to $candidate)"
    }
    return (Resolve-Path -LiteralPath $candidate).Path
}

function Invoke-Gradle([string[]]$Arguments) {
    $gradle = Join-Path $script:projectRoot 'gradlew.bat'
    Push-Location -LiteralPath $script:projectRoot
    try {
        & $gradle @Arguments
        $exitCode = $LASTEXITCODE
    }
    finally {
        Pop-Location
    }
    if ($exitCode -ne 0) {
        Fail "Gradle failed (exit $exitCode): gradlew.bat $($Arguments -join ' ')"
    }
}

function Get-ApkAbis([string]$ApkPath) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [System.IO.Compression.ZipFile]::OpenRead($ApkPath)
    try {
        $abis = @(
            $zip.Entries |
                Where-Object { $_.FullName -match '^lib/([^/]+)/' } |
                ForEach-Object { $Matches[1] } |
                Sort-Object -Unique
        )
        return $abis
    }
    finally {
        $zip.Dispose()
    }
}

function Find-ApkSigner([string]$AndroidHome, [string]$PreferredBuildToolsVersion) {
    $buildToolsRoot = Join-Path $AndroidHome 'build-tools'
    if (-not (Test-Path -LiteralPath $buildToolsRoot -PathType Container)) {
        return $null
    }

    # Prefer the exact build-tools version declared in app/build.gradle.kts.
    if ($PreferredBuildToolsVersion) {
        $exact = Join-Path (Join-Path $buildToolsRoot $PreferredBuildToolsVersion) 'apksigner.bat'
        if (Test-Path -LiteralPath $exact -PathType Leaf) {
            return $exact
        }
    }

    # Fallback: numeric versions by semantic version descending, then other names descending.
    $dirs = @(Get-ChildItem -LiteralPath $buildToolsRoot -Directory)
    $numericDirs = @(
        $dirs |
            Where-Object { $_.Name -match '^\d+(\.\d+)+$' } |
            Sort-Object { [version]$_.Name } -Descending
    )
    $otherDirs = @(
        $dirs |
            Where-Object { $_.Name -notmatch '^\d+(\.\d+)+$' } |
            Sort-Object Name -Descending
    )
    foreach ($dir in @($numericDirs + $otherDirs)) {
        $candidate = Join-Path $dir.FullName 'apksigner.bat'
        if (Test-Path -LiteralPath $candidate -PathType Leaf) {
            return $candidate
        }
    }
    return $null
}

function Invoke-Main {
    if (-not $ConfigFile) {
        $ConfigFile = Join-Path $script:projectRoot 'package.local.json'
    }
    if (-not $OutputDir) {
        $OutputDir = Join-Path $script:projectRoot 'dist'
    }

    if (-not (Test-Path -LiteralPath $ConfigFile -PathType Leaf)) {
        Fail "Missing config file: $ConfigFile. Copy package.local.json.example to package.local.json and fill in the values."
    }
    $resolvedConfig = (Resolve-Path -LiteralPath $ConfigFile).Path
    $configDirectory = Split-Path -Parent $resolvedConfig

    try {
        $configText = [System.IO.File]::ReadAllText($resolvedConfig, [System.Text.Encoding]::UTF8)
        $script:config = $configText | ConvertFrom-Json
    }
    catch {
        # Do not echo the parser exception: PowerShell 5.1 may include raw JSON fragments (possibly secrets).
        Fail "Cannot parse config file $resolvedConfig as JSON. Check its syntax; parser details are omitted to avoid echoing secrets."
    }
    if ($null -eq $script:config) {
        Fail "Config file is empty: $resolvedConfig"
    }

    $requiredKeys = @('androidHome', 'javaHome', 'storeFile', 'keyAlias', 'storePassword', 'keyPassword')
    $missing = @()
    foreach ($key in $requiredKeys) {
        if ([string]::IsNullOrWhiteSpace((Get-ConfigValue $key))) {
            $missing += $key
        }
    }
    if ($missing.Count -gt 0) {
        Fail "Config is missing: $($missing -join ', ')"
    }

    $androidHome = Resolve-ConfigPath (Get-ConfigValue 'androidHome') $configDirectory 'androidHome' 'Container'
    $javaHome = Resolve-ConfigPath (Get-ConfigValue 'javaHome') $configDirectory 'javaHome' 'Container'
    $storeFile = Resolve-ConfigPath (Get-ConfigValue 'storeFile') $configDirectory 'storeFile' 'Leaf'
    $keyAlias = Get-ConfigValue 'keyAlias'
    $storePassword = Get-ConfigValue 'storePassword' -NoTrim
    $keyPassword = Get-ConfigValue 'keyPassword' -NoTrim
    $storeType = Get-ConfigValue 'storeType'
    if (-not $storeType) {
        $storeType = 'PKCS12'
    }

    if (-not (Test-Path -LiteralPath (Join-Path $javaHome 'bin\java.exe') -PathType Leaf)) {
        Fail "javaHome does not contain bin\java.exe: $javaHome"
    }
    if (-not (Test-Path -LiteralPath (Join-Path $script:projectRoot 'gradlew.bat') -PathType Leaf)) {
        Fail "gradlew.bat not found in $($script:projectRoot)"
    }
    $buildGradlePath = Join-Path $script:projectRoot 'app\build.gradle.kts'
    if (-not (Test-Path -LiteralPath $buildGradlePath -PathType Leaf)) {
        Fail "app/build.gradle.kts not found in $($script:projectRoot)"
    }

    $allowedAbis = @('arm64-v8a', 'armeabi-v7a', 'x86', 'x86_64')
    $requestedAbis = @(
        $Abi |
            ForEach-Object { $_ -split ',' } |
            ForEach-Object { $_.Trim().ToLowerInvariant() } |
            Where-Object { $_ } |
            Select-Object -Unique
    )
    if ($requestedAbis.Count -eq 0) {
        Fail 'No ABI specified.'
    }
    $unsupportedAbis = @($requestedAbis | Where-Object { $allowedAbis -notcontains $_ })
    if ($unsupportedAbis.Count -gt 0) {
        Fail "Unsupported ABI(s): $($unsupportedAbis -join ', '). Allowed: $($allowedAbis -join ', ')"
    }

    # Read version and build-tools version from app/build.gradle.kts, never hard-code them here.
    $buildGradleText = [System.IO.File]::ReadAllText($buildGradlePath, [System.Text.Encoding]::UTF8)
    $versionCodeMatch = [regex]::Match($buildGradleText, '(?m)^\s*val\s+appVersionCode\s*=\s*(\d+)\s*$')
    $versionNameMatch = [regex]::Match($buildGradleText, '(?m)^\s*val\s+appVersionNameValue\s*=\s*"([^"]+)"\s*$')
    $buildToolsVersionMatch = [regex]::Match($buildGradleText, '(?m)^\s*buildToolsVersion\s*=\s*"([^"]+)"\s*$')
    if (-not $versionCodeMatch.Success -or -not $versionNameMatch.Success -or -not $buildToolsVersionMatch.Success) {
        Fail 'Cannot parse appVersionCode / appVersionNameValue / buildToolsVersion from app/build.gradle.kts.'
    }
    $versionCode = $versionCodeMatch.Groups[1].Value
    $versionName = $versionNameMatch.Groups[1].Value
    $buildToolsVersion = $buildToolsVersionMatch.Groups[1].Value

    $env:JAVA_HOME = $javaHome
    $env:ANDROID_HOME = $androidHome
    $env:ANDROID_SDK_ROOT = $androidHome
    $env:RELEASE_STORE_FILE = $storeFile
    $env:RELEASE_STORE_PASSWORD = $storePassword
    $env:RELEASE_KEY_ALIAS = $keyAlias
    $env:RELEASE_KEY_PASSWORD = $keyPassword
    $env:RELEASE_STORE_TYPE = $storeType

    Write-Host "[package] UnlockPhone $versionName ($versionCode)" -ForegroundColor Cyan
    Write-Host "[package] JAVA_HOME=$javaHome"
    Write-Host "[package] ANDROID_HOME=$androidHome"
    Write-Host "[package] keystore=$storeFile (alias=$keyAlias, type=$storeType)"
    Write-Host "[package] ABIs=$($requestedAbis -join ',')"
    Write-Host "[package] config=$resolvedConfig"

    $commonGradleArgs = @(
        "-Dorg.gradle.java.home=$javaHome",
        '-Dorg.gradle.java.installations.auto-download=false',
        '--no-daemon',
        '--console=plain'
    )

    if ($Clean) {
        Write-Host '[package] Running clean...' -ForegroundColor Cyan
        Invoke-Gradle (@('clean') + $commonGradleArgs)
    }

    $releaseDir = Join-Path $script:projectRoot 'app\build\outputs\apk\release'
    if (Test-Path -LiteralPath $releaseDir) {
        Remove-Item -LiteralPath $releaseDir -Recurse -Force
    }

    $buildArgs = @()
    if (-not $SkipTests) {
        $buildArgs += ':app:testDebugUnitTest'
    }
    $buildArgs += ':app:assembleRelease'
    $buildArgs += "-PabiFilter=$($requestedAbis -join ',')"
    $buildArgs += $commonGradleArgs

    Write-Host '[package] Building and testing signed release APK...' -ForegroundColor Cyan
    Invoke-Gradle $buildArgs

    $releaseApk = Join-Path $releaseDir 'app-release.apk'
    if (-not (Test-Path -LiteralPath $releaseApk -PathType Leaf)) {
        $otherApk = Get-ChildItem -LiteralPath $releaseDir -Filter '*.apk' -File -ErrorAction SilentlyContinue |
            Select-Object -First 1
        if ($null -ne $otherApk) {
            Fail "Signed release APK app-release.apk was not produced (found $($otherApk.Name)). Check signing settings."
        }
        Fail "Release APK not found under $releaseDir"
    }

    $actualAbis = @(Get-ApkAbis $releaseApk)
    $expectedSorted = @($requestedAbis | Sort-Object)
    $actualSorted = @($actualAbis | Sort-Object)
    if (($actualSorted -join ',') -ne ($expectedSorted -join ',')) {
        $actualText = if ($actualSorted.Count -gt 0) { $actualSorted -join ', ' } else { '(none)' }
        Fail "APK ABI mismatch. Expected: $($expectedSorted -join ', '); actual: $actualText."
    }

    # Locate and run apksigner BEFORE touching dist/: a failed verification must not overwrite a good release.
    $apksigner = Find-ApkSigner $androidHome $buildToolsVersion
    if ($null -eq $apksigner) {
        Fail "apksigner.bat not found under $(Join-Path $androidHome 'build-tools')"
    }

    Write-Host "[package] Verifying signature with $apksigner" -ForegroundColor Cyan
    & $apksigner verify --verbose --print-certs $releaseApk
    if ($LASTEXITCODE -ne 0) {
        Fail 'APK signature verification failed; dist/ was not modified.'
    }

    if (-not [System.IO.Path]::IsPathRooted($OutputDir)) {
        $OutputDir = Join-Path $script:projectRoot $OutputDir
    }
    $OutputDir = [System.IO.Path]::GetFullPath($OutputDir)
    if (-not (Test-Path -LiteralPath $OutputDir -PathType Container)) {
        New-Item -ItemType Directory -Path $OutputDir -Force | Out-Null
    }

    $abiSuffix = $requestedAbis -join '-'
    $apkName = "UnlockPhone-$versionName-$abiSuffix.apk"
    $destination = Join-Path $OutputDir $apkName
    $temporaryDestination = "$destination.tmp"
    try {
        Copy-Item -LiteralPath $releaseApk -Destination $temporaryDestination -Force
        Move-Item -LiteralPath $temporaryDestination -Destination $destination -Force
    }
    finally {
        if (Test-Path -LiteralPath $temporaryDestination) {
            Remove-Item -LiteralPath $temporaryDestination -Force -ErrorAction SilentlyContinue
        }
    }

    $apkItem = Get-Item -LiteralPath $destination
    $sizeMb = [Math]::Round($apkItem.Length / 1MB, 2)
    $sha256 = (Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash

    Write-Host ''
    Write-Host '[package] Build OK' -ForegroundColor Green
    Write-Host "  APK    : $destination"
    Write-Host "  Version: $versionName ($versionCode)"
    Write-Host "  ABI    : $($actualSorted -join ', ')"
    Write-Host "  Size   : $sizeMb MB ($($apkItem.Length) bytes)"
    Write-Host "  SHA256 : $sha256"
}

$script:projectRoot = $PSScriptRoot
$script:config = $null

# Snapshot the process environment so this script leaves no signing variables behind,
# whether it is executed as a child process or invoked from an interactive session.
$environmentNames = @(
    'JAVA_HOME',
    'ANDROID_HOME',
    'ANDROID_SDK_ROOT',
    'RELEASE_STORE_FILE',
    'RELEASE_STORE_PASSWORD',
    'RELEASE_KEY_ALIAS',
    'RELEASE_KEY_PASSWORD',
    'RELEASE_STORE_TYPE'
)
$savedEnvironment = @{}
foreach ($name in $environmentNames) {
    $savedEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}

$exitCode = 0
try {
    Invoke-Main
}
catch {
    Write-Host "[package] ERROR: $($_.Exception.Message)" -ForegroundColor Red
    $exitCode = 1
}
finally {
    foreach ($name in $environmentNames) {
        [Environment]::SetEnvironmentVariable($name, $savedEnvironment[$name], 'Process')
    }
}

exit $exitCode
