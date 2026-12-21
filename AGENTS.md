# AGENTS.md

本文件是 `UnlockPhone` 的项目约定。修改打包、签名、ABI 或版本策略时，同步更新本文件与 `README.md`。

## 项目概况

- 应用名：**解锁广播**；包名：`com.liaocl.unlockphone`
- 类型：原生 Android 应用（Kotlin + Jetpack Compose + Material 3）
- 作用：手机持续发送 BLE 广播（Manufacturer Data `USP1` + 虚拟地址），配合 `../UnlockServer` 的兼容版本做 Windows 在场检测与自动解锁
- 版本号来源：`app/build.gradle.kts` 顶部的 `appVersionCode` 与 `appVersionNameValue`（当前 `2` / `1.0.1`）；打包脚本从该文件解析，不写死版本号
- 产物目录：`dist/`（已在 `.gitignore` 忽略）

## 技术栈与工具链

- AGP `9.4.1`、Gradle `9.7.1` wrapper、Kotlin `2.4.20`（AGP 内置 Kotlin，不要再应用 `org.jetbrains.kotlin.android`）
- Jetpack Compose `1.12.1` / Material 3 `1.4.0` / material-icons-extended `1.7.8`
- compileSdk `37` / targetSdk `36` / minSdk `26` / build-tools `36.1.0`
- 打包用 JDK 17：`E:\Code\SDK\jdk\corretto-17.0.17`（由 `package.local.json` 的 `javaHome` 指定）
- Android SDK：`E:\Code\SDK\android`（由 `package.local.json` 的 `androidHome` 指定；`local.properties` 只保留 `sdk.dir`）
- 直接跑 `gradlew.bat` 时使用当前 `JAVA_HOME`（本机为 Corretto 21）也可构建；`package.ps1` 会强制使用配置里的 JDK 17

## 目录约定

- `app/src/main/java/com/liaocl/unlockphone/core/`：模型、广播载荷、时间段引擎、设置持久化；纯 Kotlin，可 JVM 单测
- `.../service/`：BLE 广播器、前台服务、闹钟调度、接收器、权限工具、`BroadcastCoordinator`
- `.../ui/`：Compose 主题、主界面、时间段弹窗、格式化
- `app/src/test/java/.../core/`：JVM 单元测试
- `app/src/main/res/`：字符串、主题、图标、备份排除规则
- `package.ps1`：唯一的签名 release 打包入口
- `package.local.json.example`：打包配置模板（占位符）
- `package.local.json`：本地真实打包配置（**已在 `.gitignore` 忽略，含签名口令，禁止提交、分享或贴进日志 / 文档**）
- `docs/superpowers/`：设计、计划、ledger 等工作流产物，不属于交付物（已在 `.gitignore` 忽略，仅保留本地，不提交）
- `dist/`：APK 输出目录（忽略）
- `../UnlockServer`：电脑端配套程序，本项目的打包脚本不修改它

## 构建与测试

在项目根目录执行：

```powershell
# JVM 单元测试（35 个）
.\gradlew.bat :app:testDebugUnitTest --console=plain

# Debug APK（全部 ABI，供模拟器 / 测试）
.\gradlew.bat :app:assembleDebug --console=plain

# Lint
.\gradlew.bat :app:lintDebug --console=plain

# Release（未配置签名环境变量时为未签名；默认仅 arm64-v8a）
.\gradlew.bat :app:assembleRelease --console=plain
```

- Debug APK：`app\build\outputs\apk\debug\app-debug.apk`（历史上复制到 `dist/UnlockPhone-1.0.1-debug.apk`）
- Release APK：`app\build\outputs\apk\release\app-release.apk`（签名配置齐全时）或 `app-release-unsigned.apk`（未签名）

## 打包（签名 release，默认仅 arm64-v8a）

统一使用根目录 `package.ps1`，默认只打 `arm64-v8a` 并校验 ABI 与签名：

```powershell
.\package.ps1                 # 单测 + 签名 release（arm64-v8a）+ 验签 + 复制到 dist
.\package.ps1 -SkipTests      # 跳过单测
.\package.ps1 -Clean          # 先 clean 再打包
.\package.ps1 -Abi x86_64     # 临时打其他 ABI（仅调试用，默认 arm64-v8a）
.\package.ps1 -Abi "arm64-v8a,x86_64" -OutputDir .\dist
.\package.ps1 -ConfigFile D:\secure\unlockphone-package.json
```

- 输出：`dist\UnlockPhone-<versionName>-<abi>.apk`；默认 `dist\UnlockPhone-1.0.1-arm64-v8a.apk`
- 配置：默认读取根目录 `package.local.json`，模板见 `package.local.json.example`
  - 必填字段：`androidHome`、`javaHome`、`storeFile`、`keyAlias`、`storePassword`、`keyPassword`
  - 可选字段：`storeType`（默认 `PKCS12`；当前密钥库为 PKCS12）
  - 推荐写绝对路径；相对路径按 `package.local.json` 所在目录解析（`-ConfigFile` 的相对路径按调用时当前目录解析；`-OutputDir` 的相对路径固定按项目根目录解析，默认 `dist`）
  - 配置按 UTF-8 读取，支持中文路径（如 keystore 位于中文目录）；JSON 解析失败时只报通用错误，不回显可能包含口令的解析细节
- 脚本流程：
  1. 校验配置字段与 JDK / Android SDK / keystore / `gradlew.bat`；
  2. 设置 `JAVA_HOME`、`ANDROID_HOME`、`ANDROID_SDK_ROOT` 及签名环境变量（不打印口令；脚本退出时在 `finally` 中恢复这些环境变量，成功或失败都不残留）
  3. `-Clean` 时运行 `clean`；
  4. 默认运行 `:app:testDebugUnitTest`；
  5. 运行 `:app:assembleRelease -PabiFilter=<Abi>`（使用 JDK 17、`--no-daemon`）；
  6. 校验 APK 内 `lib/<abi>/` 集合与请求 ABI 完全一致（默认只能有 `arm64-v8a`）；
  7. 优先使用 `app/build.gradle.kts` 的 `buildToolsVersion` 对应 `apksigner.bat`（缺失时按语义版本从高到低回退），对构建产物验签（必须通过）；
  8. 验签通过后才复制（先写 `.tmp` 再替换）到 `dist/`，打印版本、ABI、大小、SHA256；验签失败或找不到 `apksigner` 时不会覆盖 `dist/` 中已有的有效 APK。
- Gradle 侧签名只从环境变量读取（由 `package.ps1` 导出）：
  - `RELEASE_STORE_FILE`、`RELEASE_STORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD`、可选 `RELEASE_STORE_TYPE`
  - 不要把口令写进 `app/build.gradle.kts`、`gradle.properties`、`local.properties` 或任何入库文件
  - 口令环境变量不做 Trim，首尾空格会原样保留
  - 四个签名变量全部未设置时，直接 `:app:assembleRelease` 允许生成未签名 APK；只要设置了任意一个但配置不完整或 keystore 不存在，Gradle 配置阶段直接失败，避免误以为已签名
- ABI 策略：
  - Release 默认且打包脚本默认只含 `arm64-v8a`；`app/build.gradle.kts` 的 release 通过 `-PabiFilter` 控制（默认 `arm64-v8a`）
  - Debug 不做 ABI 过滤（全部 ABI，便于模拟器）
  - 脚本拒绝不支持的 ABI；若 APK 内出现与请求不一致的 ABI 直接失败
- 当前本机配置已写入忽略的 `package.local.json`（真实口令只存在该文件与本机密钥库中，不写入本文件 / README / 脚本 / 示例）

## 安全与敏感数据

- `package.local.json`、keystore 文件（推荐放在项目外）、`local.properties`、`dist/`、`build/`、`*.apk`、`*.jks`、`*.keystore`、`*.p12`、`*.pfx`、`*.bks`、`*.key` 一律不提交、不分享。
- 签名口令只能通过本机忽略配置 + 进程环境变量传给 Gradle；不要作为命令行参数传入（会进 shell 历史 / 进程列表），不要打印、不要写进 `AGENTS.md`、`README.md`、`package.ps1`、模板、日志或提交信息。
- 不要在本项目文件中写真实账号、token、私钥或签名口令；示例文件只放占位符。
- 不执行 `git commit` / `push` / `merge` / `tag`，除非用户明确要求；提交前按用户规则检查敏感信息。
- 应用本身不申请 `INTERNET`、位置、存储权限；`allowBackup=false` 且备份规则排除全部数据。
- 与 `UnlockServer` 的虚拟地址广播协议是未认证的在场信号，可被重放；相关风险见 `README.md`。

## 硬约束与回归重点

- `UnlockServer` 依赖 `USP1` + 6 字节虚拟地址（Company ID `0xFFFF`、前缀 `02:55:4C`）与 `UnlockPhone-XXXX` 命名规则；改协议必须同步改 `../UnlockServer/UnlockServer.Wpf/Services/UnlockPhoneAdvertisement.cs`、回归测试与 `UnlockServer/README.md`。
- 不要缓存 `BluetoothLeAdvertiser` 实例（蓝牙关闭时为 null，重新打开后必须现取）。
- 广播档位映射必须走 `BroadcastTuning`：省电 = `INTERVAL_HIGH`(1600，约 1 秒)、均衡 = `INTERVAL_MEDIUM`(400，约 250 毫秒)、灵敏 = `INTERVAL_LOW`(160，约 100 毫秒)；三档发射功率统一 `TX_POWER_HIGH`(+1 dBm)。不要把省电改回低发射功率（-15 dBm 实测 RSSI 约 -73 ~ -80 dBm；UnlockServer 首次判定用 -70 dBm，首次判离后重新进入需约 -66 dBm，会显示“不在附近”），也不要按字面把 `INTERVAL_LOW` 当成低频。
- 未授予精确闹钟权限时的时段外待机降级不能声称可拉起被系统清理的前台服务；相关文案需与实现一致。
- 时间段引擎为纯函数（`ScheduleEngine`），修改后必须补 / 跑 JVM 单测（含夏令时 / 回拨）。
- 修改 UI、Service、通知、权限、签名、ABI 后至少运行：`:app:testDebugUnitTest`、`:app:assembleDebug`、`:app:lintDebug`；签名 / ABI 改动必须运行 `.\package.ps1 -Clean` 并记录输出。
- 不引入 Room、Navigation-Compose、WorkManager 等与当前功能无关的依赖。
- 收尾必须自审或独立审查，结论带 `文件:行` 依据；改完打包脚本后重新运行脚本并核对输出 APK 的 ABI、签名与 SHA256。

## 已知限制

- Release 仅 `arm64-v8a`；32 位设备与 x86 模拟器请用 Debug 或临时 `-Abi` 构建。
- `app/build.gradle.kts` 未启用代码混淆（`isMinifyEnabled = false`）。
- 真机 BLE 广播与 Windows `UnlockServer` 的端到端联调、各厂商后台保活 / Doze / 开机恢复仍需实机验证，详见 `README.md`。
- 项目已初始化为 git 仓库（`main` 分支，无远端）；提交前确认 `.gitignore` 已覆盖 `.worktree/`、`package.local.json`、`local.properties`、`dist/`、`docs/superpowers/`、`*.apk`、`*.jks`、`*.keystore`、`*.p12`、`*.pfx`、`*.bks`、`*.key`、`build/`。
