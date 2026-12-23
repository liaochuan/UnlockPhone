import org.gradle.api.GradleException

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val appVersionCode = 4
val appVersionNameValue = "1.2.0"

fun envValue(name: String): String? =
    System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }

// 口令不做 Trim：首尾空格也可能是合法口令的一部分；仅把空串视为未设置。
fun envSecret(name: String): String? =
    System.getenv(name)?.takeIf { it.isNotEmpty() }

// Release 签名只从环境变量读取（由 package.ps1 从本地忽略的 package.local.json 导出），
// 不要把 storePassword / keyPassword 写进仓库文件。
val releaseStoreFile = envValue("RELEASE_STORE_FILE")
val releaseStorePassword = envSecret("RELEASE_STORE_PASSWORD")
val releaseKeyAlias = envValue("RELEASE_KEY_ALIAS")
val releaseKeyPassword = envSecret("RELEASE_KEY_PASSWORD")
val releaseStoreType = envValue("RELEASE_STORE_TYPE") ?: "PKCS12"
val releaseSigningTouched = listOf(
    "RELEASE_STORE_FILE",
    "RELEASE_STORE_PASSWORD",
    "RELEASE_KEY_ALIAS",
    "RELEASE_KEY_PASSWORD",
).any { System.getenv(it) != null }
val releaseSigningReady = releaseStoreFile?.let { storeFile ->
    releaseStorePassword != null &&
        releaseKeyAlias != null &&
        releaseKeyPassword != null &&
        file(storeFile).isFile
} == true

// 全部未设置时允许构建未签名 release（例如本地临时 assembleRelease）；
// 只要设置了任意一个签名变量却不完整，就直接报错，避免误以为已签名。
if (releaseSigningTouched && !releaseSigningReady) {
    throw GradleException(
        "Incomplete release signing environment: set RELEASE_STORE_FILE, RELEASE_STORE_PASSWORD, " +
            "RELEASE_KEY_ALIAS and RELEASE_KEY_PASSWORD, and make sure RELEASE_STORE_FILE exists.",
    )
}

// Release 默认只打 arm64-v8a；临时构建其他 ABI 时传 -PabiFilter=arm64-v8a,x86_64。
// Debug 不做过滤，保留全部 ABI 供模拟器使用。
val requestedAbis = (providers.gradleProperty("abiFilter").orNull ?: "arm64-v8a")
    .split(',', ' ')
    .map { it.trim() }
    .filter { it.isNotEmpty() }
    .distinct()
require(requestedAbis.isNotEmpty()) {
    "No ABI specified. Use -PabiFilter=arm64-v8a."
}

android {
    namespace = "com.liaocl.unlockphone"
    compileSdk = 37
    buildToolsVersion = "36.1.0"

    defaultConfig {
        applicationId = "com.liaocl.unlockphone"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionNameValue
    }

    signingConfigs {
        if (releaseSigningReady) {
            create("release") {
                storeFile = file(requireNotNull(releaseStoreFile))
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                storeType = releaseStoreType
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            // 未提供签名环境变量（例如直接 assembleRelease）时保持未签名；
            // package.ps1 要求签名齐全，并在最后用 apksigner 校验通过才算打包成功。
            if (releaseSigningReady) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            ndk {
                abiFilters.addAll(requestedAbis)
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/versions/9/OSGI-INF/MANIFEST.MF",
        )
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    // JVM 单测中提供真实 org.json 实现（Android 单元测试桩里 org.json 会抛 not mocked）。
    testImplementation(libs.org.json)
}
