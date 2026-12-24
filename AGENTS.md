# AGENTS.md

本文件是 `UnlockPhone` 的项目约定。修改打包、签名、ABI 或版本策略时，同步更新本文件与 `README.md`。

## 项目概况

- 应用名：**解锁广播**；包名：`com.liaocl.unlockphone`
- 类型：原生 Android 应用（Kotlin + Jetpack Compose + Material 3）
- 作用：手机持续发送 BLE 广播（主广播 Manufacturer Data `USP2` 22 字节时间片 HMAC 认证载荷，scan response Manufacturer Data `USPN` + UTF-8 设备名称（最多 20 字节）供电脑端扫描列表显示；配对密钥由 Android Keystore 保护；旧版 `USP1` + 虚拟地址仅历史兼容且不再广播），配合 `../UnlockServer` 的 v2 支持版本做 Windows 在场检测与自动解锁
- 版本号来源：`app/build.gradle.kts` 顶部的 `appVersionCode` 与 `appVersionNameValue`（当前 `5` / `1.2.1`）；打包脚本从该文件解析，不写死版本号
- 产物目录：`dist/`（已在 `.gitignore` 忽略）

## 技术栈与工具链

- AGP `9.4.1`、Gradle `9.7.1` wrapper、Kotlin `2.4.20`（AGP 内置 Kotlin，不要再应用 `org.jetbrains.kotlin.android`）
- Jetpack Compose `1.12.1` / Material 3 `1.4.0` / material-icons-extended `1.7.8`
- compileSdk `37` / targetSdk `36` / minSdk `26` / build-tools `36.1.0`
- 打包用 JDK 17：`E:\Code\SDK\jdk\corretto-17.0.17`（由 `package.local.json` 的 `javaHome` 指定）
- Android SDK：`E:\Code\SDK\android`（由 `package.local.json` 的 `androidHome` 指定；`local.properties` 只保留 `sdk.dir`）
- 直接跑 `gradlew.bat` 时使用当前 `JAVA_HOME`（本机为 Corretto 21）也可构建；`package.ps1` 会强制使用配置里的 JDK 17

## 目录约定

- `app/src/main/java/com/liaocl/unlockphone/core/`：模型、`USP2`/`USPN` 协议（`PhoneBeaconProtocol`）、配对密钥库（`BeaconKeyStore`，Android Keystore AES-GCM）、同步策略（`BroadcastSyncPolicy`）、广播 WakeLock 生命周期协调（`BroadcastWakeLockCoordinator`）、旧版 v1 载荷兼容定义（`AdvertisingPayload`，不用于生产广播）、时间段引擎、设置持久化（含 `deviceName`）；纯 Kotlin/JVM 可单测部分放 JVM 单测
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
# JVM 单元测试（当前 73 个）
.\gradlew.bat :app:testDebugUnitTest --console=plain

# Debug APK（全部 ABI，供模拟器 / 测试）
.\gradlew.bat :app:assembleDebug --console=plain

# Lint
.\gradlew.bat :app:lintDebug --console=plain

# Release（未配置签名环境变量时为未签名；默认仅 arm64-v8a）
.\gradlew.bat :app:assembleRelease --console=plain
```

- Debug APK：`app\build\outputs\apk\debug\app-debug.apk`（可复制到 `dist\UnlockPhone-1.2.1-debug.apk`）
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

- 输出：`dist\UnlockPhone-<versionName>-<abi>.apk`；默认 `dist\UnlockPhone-1.2.1-arm64-v8a.apk`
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
- 应用本身不申请 `INTERNET`、位置、相机、存储权限，也不申请 WiFi/局域网/网络权限；`allowBackup=false` 且备份规则排除全部数据。`USP2` 配对认证改动不新增任何 Android 权限、依赖或备份配置。仅申请 `WAKE_LOCK` 并在广播期间持有 `PARTIAL_WAKE_LOCK`（见 `BroadcastWakeLockCoordinator`），不得在时段外待机、未配对、蓝牙关闭或服务销毁后残留唤醒锁。
- 与 `UnlockServer` 的 `USP2` 广播是配对密钥的时间片 HMAC 认证在场信号：密钥/配对码不得出现在日志、通知、崩溃信息、广播明文、`devices.json` 或任何入库文件；配对码默认遮罩、按需显示、显示后 30 秒自动隐藏、离开前台立即隐藏，仅在用户主动点击「复制配对码」时经 `ClipboardHelper.copySensitiveText` 写入系统剪贴板（API 33+ `EXTRA_IS_SENSITIVE`），并提示及时清空剪贴板。设备名称（默认「解锁广播」，最多 20 字节 UTF-8）由手机端设置并通过 scan response 的 `USPN` Manufacturer Data 广播，不参与认证。单向广播仍不能防实时中继/物理距离欺骗，残余风险见 `README.md`。
- Android 密钥（16 字节）只能经 Android Keystore AES-GCM 加密后保存在私有 SharedPreferences；`ensureKey` 解密失败回退生成新密钥会让旧配对失效，属预期 fail-closed 行为。旧版 `virtualMac` 字段仅保留兼容解码，不得重新用于显示、复制或广播。

## 硬约束与回归重点

- `UnlockServer` 依赖 `USP2`（Company ID `0xFFFF`、22 字节主载荷 = `USP2` + 4B 大端 slot + 4B rotatingId + 10B tag，slot = floor(unixMs/5000) mod 2^32，5 秒时间片，验证当前槽位 `[-1,+1]`，HMAC 域字符串 `UnlockPhone-v2-id` / `UnlockPhone-v2-tag`）、配对码（16 字节密钥的 32 位 hex，可带 `-`/空白手输）与逻辑地址 `phone:<KeyId>`（`KeyId = lowercase_hex(SHA-256("UnlockPhone-v2-key" || key)[0..7])`，不出现在广播）；设备名由手机端设置（默认「解锁广播」，最多 20 字节 UTF-8）并经 scan response 的 Manufacturer Data `USPN`（`55 53 50 4E` + UTF-8 名称）广播，仅用于显示与保存名称，不参与认证；Windows 将形状合法但未配对/未知密钥的 `USP2` 仅作为扫描列表待配对候选（不参与在场/解锁），点击后用该设备最近广播载荷验证配对码。旧 `USP1` + 6 字节虚拟地址（`02:55:4C`）默认拒绝，不得因 v2 验证失败或缺少密钥回退 v1。改协议必须同步改 `../UnlockServer/UnlockServer.Wpf/Services/UnlockPhoneBeacon.cs`、`PhoneBeaconVerifier.cs`、`PhoneKeyStore.cs`、回归测试与两端 README，并保持固定测试向量两端一致（key `000102030405060708090A0B0C0D0E0F`、KeyId `918ef2367d1ea6d9`、slot 1000 `55535032000003e85261261cac553d50a9771a91bdeb`、slot 1001 `55535032000003e9be9ba1233f24d244f1c734f6c718`）。
- `PhoneAdvertiser` 主广播只发送 `USP2` 载荷（22 字节）作为 Manufacturer Data，scan response 只发送 `USPN` 设备名 Manufacturer Data（Company ID `0xFFFF`，含 AD 结构不超过 28 字节）；legacy 参数保持 `connectable=false`、`scannable=true`。载荷/设备名/时间片变化优先在现有 `AdvertisingSet` 上调用 `setAdvertisingData` / `setScanResponseData` 就地更新，保持 BLE 广播地址稳定；仅在首次启动、档位变化或就地更新抛异常时 stop/start 回退（Android 这两个方法返回 void，没有失败返回值）。广播期间 `BleBroadcastService` 必须持有 `PARTIAL_WAKE_LOCK`，防止息屏/后台 CPU 休眠挂起 5 秒时间片刷新与看门狗；释放路径覆盖 `stopAdvertising`、错误回调、意外停止回调与 `onDestroy`。不得使用 `settings.virtualMac`、`AdvertisingPayload.manufacturerData` 或任何 v1 生产广播/回退；缺少配对密钥时服务必须停止广播并显示未配对错误，Coordinator/同步策略不得启动服务。`PhoneBeaconProtocol.kt` 与 Windows `UnlockPhoneBeacon.cs` 必须共用同一算法、字节序、域字符串、验证窗口和名称编解码规则（UTF-8 最多 20 字节、默认「解锁广播」）。
- 不要缓存 `BluetoothLeAdvertiser` 实例（蓝牙关闭时为 null，重新打开后必须现取）。
- 广播档位映射必须走 `BroadcastTuning`：省电 = `INTERVAL_HIGH`(1600，约 1 秒)、均衡 = `INTERVAL_MEDIUM`(400，约 250 毫秒)、灵敏 = `INTERVAL_LOW`(160，约 100 毫秒)；三档发射功率统一 `TX_POWER_HIGH`(+1 dBm)。不要把省电改回低发射功率（-15 dBm 实测 RSSI 约 -73 ~ -80 dBm；UnlockServer 首次判定用 -70 dBm，首次判离后重新进入需约 -66 dBm，会显示“不在附近”），也不要按字面把 `INTERVAL_LOW` 当成低频。
- 未授予精确闹钟权限时的时段外待机降级不能声称可拉起被系统清理的前台服务；相关文案需与实现一致。
- `BootReceiver` 必须保持 `android:exported="false"` 并保留既有受保护广播 action 与 `AppReceivers.ALLOWED_ACTIONS` 白名单；不得导出 Receiver 或新增未受保护入口（真机开机/应用更新/时间时区/精确闹钟权限变化广播送达未验证）。
- 通知必须使用私有通道 `broadcast_status_v2`（`lockscreenVisibility = Notification.VISIBILITY_PRIVATE` + Builder `setVisibility(NotificationCompat.VISIBILITY_PRIVATE)`）并删除旧公开通道 `broadcast_status`；通知标题/正文不得包含配对码、KeyId、逻辑地址或设备名。敏感剪贴板写入统一经 `ClipboardHelper.copySensitiveText`（API 33+ 设置 `EXTRA_IS_SENSITIVE`）；配对码仅在用户主动点击「复制配对码」时通过该 helper 写入剪贴板，不得自行或后台写入剪贴板、日志或通知。
- 时间段规则上限 `MAX_SCHEDULE_RULES = 64`（`SettingsCodec` 编解码与 UI 入口一致，不静默丢弃用户新增）；修改 `ScheduleEngine.nextBoundaryMillis` 必须保持左闭右开、并集、跨午夜/全天/DST 语义并跑 `ScheduleEngineTest`。
- 时间段引擎为纯函数（`ScheduleEngine`），修改后必须补 / 跑 JVM 单测（含夏令时 / 回拨）。
- 修改 UI、Service、通知、权限、签名、ABI 后至少运行：`:app:testDebugUnitTest`、`:app:assembleDebug`、`:app:lintDebug`；签名 / ABI 改动必须运行 `.\package.ps1 -Clean` 并记录输出。协议/密钥/配对改动还必须运行 `PhoneBeaconProtocolTest` 等固定向量测试与 `../UnlockServer` 回归；未实际执行的打包/真机步骤必须明确标注未验证，不能把旧 v1 验证结果当作 v2 通过。
- 不引入 Room、Navigation-Compose、WorkManager 等与当前功能无关的依赖。
- 收尾必须自审或独立审查，结论带 `文件:行` 依据；改完打包脚本后重新运行脚本并核对输出 APK 的 ABI、签名与 SHA256。

## 已知限制

- Release 仅 `arm64-v8a`；32 位设备与 x86 模拟器请用 Debug 或临时 `-Abi` 构建。
- `app/build.gradle.kts` 未启用代码混淆（`isMinifyEnabled = false`）：低风险，暂不启用（当前无硬编码秘密；后续启用需补 Compose/Keep 规则并回归）。
- 当前 `USP2` + `USPN` 构建的 Android 真机 Keystore/配对码 UI（含复制按钮与敏感剪贴板标记）/设备名称编辑态保存与退出/设备名称通过 `setAdvertisingData`/`setScanResponseData` 就地刷新保持广播地址稳定/息屏 Doze 下 `PARTIAL_WAKE_LOCK` 保活与非导出 `BootReceiver` 开机/更新/时间时区/精确闹钟权限广播送达、锁屏通知私有通道显示与旧通道删除、64 条规则上限 UI，以及 Windows 真机扫描列表 USPN 名称/未配对候选同名去重与短超时/点击配对码对话框与载荷验证/改名同步绑定设备名称/`USP2` 验证/重放窗口/旧 v1 默认拒绝/显式 legacy 开关、各厂商后台保活 / 开机恢复均未验证；详见 `README.md` 的「已执行验证 / 未验证」清单。
- 2026-12-24 已执行 `package.ps1 -Clean` 重新打包并验签：当前 `versionCode 5` / `1.2.1` 产物为 `dist\UnlockPhone-1.2.1-arm64-v8a.apk`（12,612,054 字节，SHA256 `05040C736B8B7308B1D608EF4757BEF4C5F7F7C510ED8BCD1488F9CAB8D4D3A1`，仅 `arm64-v8a`，v2 签名通过）；旧 `dist\UnlockPhone-1.2.0-arm64-v8a.apk` 为上一轮产物。尚未发布 Release。
- **签名密钥与打包脚本暂缓项**：release 签名密钥强度、keystore 放置/云同步位置、跨项目复用证书暂缓提升（正式分发前必须更换高强度随机口令、独立密钥库并移出云同步）；`package.ps1` 输出本机 keystore 路径/别名与 `.gitignore` 无扩展名密钥库模式随签名密钥决定暂缓，无扩展名密钥库不得放入仓库。远程协议 v2 服务端升级为外部依赖，客户端默认 `legacy` 兼容模式（残余重放/伪造限制见 `UnlockServer` 文档与 `README.md`）。
- 项目已初始化为 git 仓库（`main` 分支，无远端）；提交前确认 `.gitignore` 已覆盖 `.worktree/`、`package.local.json`、`local.properties`、`dist/`、`docs/superpowers/`、`*.apk`、`*.jks`、`*.keystore`、`*.p12`、`*.pfx`、`*.bks`、`*.key`、`build/`。
