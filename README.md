# UnlockPhone

配套 [UnlockServer](https://github.com/liaochuan/UnlockServer) 使用的 Android BLE 广播应用：手机按设定时段持续发送 BLE 广播，电脑端 `UnlockServer` 据此判断手机在附近，从而自动解锁 / 锁定 Windows。

- 应用名：**解锁广播**
- 包名：`com.liaocl.unlockphone`
- 版本：`1.0.1`（versionCode 2）
- 支持系统：Android 8.0（API 26）及以上
- 签名发布 APK：`dist/UnlockPhone-1.0.1-arm64-v8a.apk`（仅 `arm64-v8a`，`package.ps1` 构建）
- 调试 APK（全部 ABI，供模拟器 / 测试）：`dist/UnlockPhone-1.0.1-debug.apk`

> 本仓库：https://github.com/liaochuan/UnlockPhone（`main` 分支）；配套电脑端：[UnlockServer](https://github.com/liaochuan/UnlockServer)（`liaocl` 分支，含 `UnlockPhone` 兼容改动）。`dist/` 已在 `.gitignore` 忽略、不随仓库发布，APK 需在本地构建生成，详见下文「安装与使用」。

## 功能

- **持续 BLE 广播**：前台服务 + 看门狗维持不可连接的 legacy BLE 广播；不扫描、不连接、不联网。
- **固定虚拟地址**：首次启动生成 `02:55:4C:XX:XX:XX` 并持久化，手机在电脑端显示为 `UnlockPhone-XXXX`，不受 Android 随机广播地址轮换影响。
- **广播时间段**：
  - 全天广播 / 按时间段；
  - 多条时间段，可单独启停、增删改；
  - 按星期重复，左闭右开；
  - 支持跨午夜（如周五 22:00–次日 07:00）；
  - 开始与结束相同表示所选日期全天（00:00–24:00）。
- **电量考虑**：
  - 三档仅广播频率不同：省电（约 1 秒/次，默认，最省电）/ 均衡（约 250 毫秒/次）/ 灵敏（约 100 毫秒/次，最耗电）；三档发射功率统一为高（+1 dBm），避免低功率导致 RSSI 低于 UnlockServer 阈值而被判为“不在附近”；
  - 广播不连接、不带设备名、不带 TX Power，降低空中包长度；
  - 时间段外不广播；授予精确闹钟权限后还会停止前台服务，只保留切换闹钟。
- **中文界面**：状态卡、虚拟地址复制、权限申请与提示、精确闹钟 / 电池优化 / 通知提示、使用说明。

## 安装与使用

### 1. 电脑端

`UnlockServer.Wpf` 需要包含本次 `UnlockPhone` 兼容改动（已在 [liaochuan/UnlockServer](https://github.com/liaochuan/UnlockServer) 的 `liaocl` 分支提供）：

- 新增 [`UnlockServer.Wpf/Services/UnlockPhoneAdvertisement.cs`](https://github.com/liaochuan/UnlockServer/blob/liaocl/UnlockServer.Wpf/Services/UnlockPhoneAdvertisement.cs)；
- [`UnlockServer.Wpf/Services/BluetoothService.cs`](https://github.com/liaochuan/UnlockServer/blob/liaocl/UnlockServer.Wpf/Services/BluetoothService.cs) 的 `AdvWatcher_Received` 识别载荷并改用虚拟地址 / `UnlockPhone-XXXX` 名称；
- 回归测试与 `README.md` 修改点清单同步更新。

以下命令在 `UnlockServer` 仓库根目录执行（未克隆时先 `git clone https://github.com/liaochuan/UnlockServer.git` 并 `cd UnlockServer`）：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\build-wpf.ps1 -Configuration Release
```

产物：`UnlockServer.Wpf\bin\Release\UnlockServer.exe`。  
若要重新生成便携 zip，使用 `scripts\package-portable.ps1`；本地 `dist\UnlockServer-2.4.1.0-portable.zip`（`dist/` 不入库）是改动前的旧包，**不包含**本次兼容代码。

### 2. 手机端

1. 安装 `dist/UnlockPhone-1.0.1-arm64-v8a.apk`（arm64 真机，签名 release；`adb install -r dist\UnlockPhone-1.0.1-arm64-v8a.apk`，或传到手机手动安装并允许安装未知来源应用）。模拟器或非 arm64 设备请用 `dist/UnlockPhone-1.0.1-debug.apk`。
2. 打开「解锁广播」，按提示授予「附近设备」（Android 12+）与通知权限。
3. 按需选择「全天广播」或「按时间段」，配置时间段与功耗档位。
4. 打开「启用解锁广播」。状态卡显示「正在广播」，并给出：
   - 设备名：`UnlockPhone-XXXX`
   - 虚拟地址：`02:55:4C:XX:XX:XX`（可点「复制」）
5. 建议在「按时间段」模式下点击提示，授予「闹钟和提醒」权限，并在应用详情 → 电池中选择「不受限制」。

### 3. 在 UnlockServer 中绑定

1. 打开电脑端 `UnlockServer`，进入「设备」页搜索。
2. 选择 **`UnlockPhone-XXXX`**，地址必须是 **`02:55:4C:XX:XX:XX`**，绑定并保存。
   - 手机上看到的设备名和虚拟地址必须与电脑端列表一致。
   - 不要勾选「保持连接」：虚拟地址只用于广播识别，不能建立连接。
3. 按 UnlockServer 原有方式开启监控并配置自动锁定 / 自动解锁、RSSI 阈值、延迟等。
4. 关闭手机蓝牙、手机关机、超出范围或手机端停止广播超过 UnlockServer 的在场窗口（默认 30 秒）后，电脑会按原逻辑判定离开。

## 广播协议 v1

Android 端通过 `BluetoothLeAdvertiser.startAdvertisingSet` 发送传统（legacy）不可连接、不可扫描 BLE 广播，仅包含一条 Manufacturer Specific Data：

- Company ID：`0xFFFF`
- 载荷（10 字节）：

| 偏移 | 长度 | 内容 |
|---|---|---|
| 0 | 4 | ASCII `USP1`（`55 53 50 31`） |
| 4 | 6 | 虚拟地址：`02 55 4C` + 3 字节 `SecureRandom` |

`UnlockServer` 解析成功后使用虚拟地址替换真实广播地址，并生成名称 `UnlockPhone-` + 虚拟地址后 4 位十六进制（如 `02:55:4C:AB:CD:EF` → `UnlockPhone-CDEF`）。解析器严格校验 Company ID、长度、`USP1` 与 `02 55 4C` 前缀，其余任何数据走原逻辑。

## 时间段语义

- 重复日期按**时间段开始**的星期计算。例如「周五 22:00–07:00」覆盖周五 22:00 到周六 07:00。
- 区间左闭右开：`08:00–18:00` 在 08:00:00 开始生效，在 18:00:00 停止。
- 多条规则取并集；没有启用规则时不会广播。
- 开始 == 结束：所选日期 00:00–24:00 全天广播。
- 下一次切换时间显示在时间段卡片底部与状态卡中。

## 电量与后台策略

| 档位 | 广播间隔（约） | 发射功率 | 适用 |
|---|---|---|---|
| 省电（默认） | 1 秒 | 高（固定 +1 dBm） | 日常使用，最省电；UnlockServer 默认 8 秒信号窗口足够 |
| 均衡 | 250 毫秒 | 高（固定 +1 dBm） | 觉得解锁反应偏慢 |
| 灵敏 | 100 毫秒 | 高（固定 +1 dBm） | 需要最快解锁响应，耗电最高 |

> 三档只改变广播频率，发射功率统一使用 Android `TX_POWER_HIGH`（+1 dBm）。不要改回低发射功率：实测 -15 dBm 时 RSSI 只有约 -73 ~ -80 dBm，而 UnlockServer 默认阈值 -70 dBm，首次判为不在范围后重新进入需约 -66 dBm（-70 + 4 dB 滞后），会被判“不在附近”。

调度与前台服务：

- 全天模式或处于广播时段内：前台服务运行并广播。
- 按时间段、**已授予**精确闹钟权限：时段外停止广播并停止前台服务，只保留 `AlarmManager` 精确闹钟；到边界再启动。
- 按时间段、**未授予**精确闹钟权限：退化为时段外保持前台服务待机（**不广播**，通知显示等待广播时段），由服务内 10 秒看门狗按时切换。服务存活时切换可用；但 Android 12+ 的非精确闹钟**不能**在后台把已被系统清理的前台服务重新拉起，此时需要重新打开应用或授予精确闹钟权限。手机深度休眠时切换也可能延迟。界面会明确提示并引导授权。
- 授予「闹钟和提醒」权限后，系统会在权限变为可用时发送 `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`，应用收到后自动重排闹钟 / 同步服务。若之后**撤销**该权限，Android 会强制停止应用并取消精确闹钟，需要重新打开应用（或等待开机 / 系统时间变化）才会恢复。
- 每 10 秒看门狗：蓝牙重新打开后自动恢复；广播被系统停止后自动重启（启动失败至少间隔 15 秒重试）。
- 开机、应用更新、系统时间 / 时区变化后自动重排闹钟。
- 不申请 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`，仅提示用户手动将应用设为「不受限制」。部分厂商系统（MIUI / HyperOS、ColorOS、OriginOS 等）还需要在系统管家中允许自启动 / 后台运行 / 锁定最近任务。

## 权限

| 权限 | 用途 |
|---|---|
| `BLUETOOTH_ADVERTISE`、`BLUETOOTH_CONNECT`（Android 12+ 运行时） | 发送 BLE 广播、读取蓝牙开关状态 |
| `BLUETOOTH`、`BLUETOOTH_ADMIN`（≤ Android 11，安装时） | 旧系统广播 |
| `POST_NOTIFICATIONS`（Android 13+ 运行时，可选） | 显示前台服务常驻通知；拒绝不影响广播 |
| `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_CONNECTED_DEVICE` | `connectedDevice` 类型前台服务 |
| `RECEIVE_BOOT_COMPLETED` | 开机后恢复时段调度 |
| `SCHEDULE_EXACT_ALARM`（特殊权限，用户手动授予） | 时段边界准时切换；未授予时走待机降级（服务被清理后需重开应用） |

应用声明了 `android.hardware.bluetooth_le` 必需特性；不申请网络、位置、存储权限。

## 构建与测试

环境：JDK 17+（打包脚本使用 `package.local.json` 中 `javaHome` 指定的 JDK，本机为 `E:\Code\SDK\jdk\corretto-17.0.17`；直接跑 `gradlew.bat` 时使用当前 `JAVA_HOME`，本机为 Corretto 21）、Android SDK（`package.local.json` 的 `androidHome`，本机为 `E:\Code\SDK\android`；`local.properties` 只记录 `sdk.dir`）、Gradle 9.7.1 wrapper、AGP 9.4.1、Kotlin 2.4.20（AGP 内置）、compileSdk 37 / targetSdk 36 / minSdk 26。

在 `UnlockPhone` 仓库根目录执行：

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug lintDebug --console=plain
```

- 单元测试报告：`app\build\reports\tests\testDebugUnitTest\index.html`
- Lint 报告：`app\build\reports\lint-results-debug.html`
- 调试 APK：`app\build\outputs\apk\debug\app-debug.apk`（全部 ABI；复制到 `dist/UnlockPhone-1.0.1-debug.apk`）

### 签名打包（release，默认仅 arm64-v8a）

统一使用仓库根目录 `package.ps1`（完整约定见 `AGENTS.md`），在 `UnlockPhone` 仓库根目录执行：

```powershell
.\package.ps1                 # 单测 + 签名 release（arm64-v8a）+ 验签 + 复制到 dist
.\package.ps1 -SkipTests      # 跳过单测
.\package.ps1 -Clean          # 先 clean 再打包
.\package.ps1 -Abi x86_64     # 临时打其他 ABI（默认 arm64-v8a）
.\package.ps1 -ConfigFile <path> -OutputDir <dir>
```

- 配置：根目录 `package.local.json`（已被 `.gitignore` 忽略，**含签名口令，禁止提交 / 分享**）；模板为 `package.local.json.example`。
- 字段：`androidHome`、`javaHome`、`storeFile`、`keyAlias`、`storePassword`、`keyPassword`；可选 `storeType`（默认 `PKCS12`，当前密钥库为 PKCS12）。
- 脚本设置 `JAVA_HOME` / `ANDROID_HOME` 和 Gradle 签名环境变量（`RELEASE_STORE_FILE`、`RELEASE_STORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD`、`RELEASE_STORE_TYPE`），口令不会打印或出现在命令行参数中。
- ABI 策略：release 默认只含 `arm64-v8a`（`app/build.gradle.kts` 的 `ndk.abiFilters` + `-PabiFilter`）；debug 保留全部 ABI。脚本会检查 APK 内 `lib/` 的 ABI 集合必须与请求完全一致，否则失败。
- 签名与产物：使用 build-tools 的 `apksigner verify` 验签；产物为 `dist\UnlockPhone-<versionName>-<abi>.apk`，默认 `dist\UnlockPhone-1.0.1-arm64-v8a.apk`。脚本输出 APK 路径、版本、ABI、大小、SHA256。
- 直接执行 `.\gradlew.bat :app:assembleRelease` 且未设置 `RELEASE_*` 环境变量时，会生成未签名的 `app-release-unsigned.apk`；正式打包请用 `package.ps1`。

`UnlockServer` 侧验证（在 `UnlockServer` 仓库根目录执行）：

```powershell
dotnet run --project tests\UnlockServer.RegressionTests -c Debug
powershell -ExecutionPolicy Bypass -File scripts\build-wpf.ps1 -Configuration Release
```

## 已执行验证（2026-12-21）

- `UnlockPhone`：`testDebugUnitTest assembleDebug lintDebug` 通过；35 个 JVM 单元测试全部通过（`AdvertisingPayloadTest` 6 个、`BroadcastTuningTest` 4 个锁定三档间隔与统一高发射功率、`ScheduleEngineTest` 21 个含夏令时跳变 / 回拨、`SettingsCodecTest` 4 个）；Lint 0 error（仅剩 targetSdk 非最新 / 有更新版 Gradle、Kotlin / Lint 建议把 adaptive icon 从 `mipmap-anydpi-v26` 移到 `mipmap-anydpi` 等非阻塞 warning；实测移动后 AAPT 报 `mipmap/ic_launcher not found`，因此保留 `-v26`）。
- `UnlockServer`：回归测试全部通过（36 个 `PASS`，含 UnlockPhone 解析与设备列表置顶 / 搜索用例）；`scripts\build-wpf.ps1 -Configuration Release` 构建成功。
- 省电档 RSSI 修复真机验证（Android 12 真机，同时连接手环与蓝牙耳机）：修复前省电档实测 RSSI -73 ~ -80 dBm；安装 1.0.1 后同一位置省电档首次 15 秒收到 9 个广播，RSSI -60 ~ -65 dBm；最终发布包复测 12 秒收到 8 个广播，RSSI -63 ~ -70 dBm（多数 -63 ~ -68 dBm）。UnlockServer 首次判定用 -70 dBm，判离后重新进入需约 -66 dBm（-70 + 4 dB 滞后）；实测多数样本高于该线，但个别样本仍可能接近 / 低于 -66 dBm，受距离、遮挡与机型天线影响。
- Android 模拟器冒烟验证（AVD `Medium_Phone`，Android 17 / API 37.1，x86_64，`-wipe-data` 冷启动；仅验证应用运行时，不代表真机 BLE 行为）：
  - APK 安装与冷启动成功，Compose 首页、按时间段页、添加时间段弹窗渲染正常（浅色、1080×2400，截图见本地 `build/emulator-*.png`）；
  - 打开总开关后 `BleBroadcastService` 以 `connectedDevice` 前台服务运行（`isForeground=true types=0x10`），界面显示「正在广播」；
  - 切到「按时间段」且无规则时前台服务停止；通过界面添加「工作日 08:00–18:00」后显示「当前不在广播时段 / 下次今天 08:00 开始广播」；
  - 未授予精确闹钟权限时，待机前台服务保持运行，`AlarmManager` 记录为非精确（`window=+1h`）；通过 `cmd appops` 授予 `SCHEDULE_EXACT_ALARM` 并返回应用后，闹钟变为 `window=0 exactAllowReason=permission`，待机服务停止；
  - 通过调试版 `run-as` 写入 SharedPreferences 构造当前时段（周一 00:00–04:07）后，服务自动开始广播；04:07 精确闹钟触发后服务自动停止、广播结束并重排下一次闹钟到 12-28 00:00，界面同步显示「当前不在广播时段」；
  - 通过 `run-as` 构造时段（周一 04:09–04:11）后按 Home 并用 `am kill` 杀掉后台进程，04:09 精确闹钟成功从后台拉起前台服务并开始广播（系统日志 `Background started FGS: Allowed ... code=ALARM_MANAGER_WHILE_IDLE`）；
  - 前台广播时关闭再打开蓝牙：界面先变为「蓝牙未开启」，重新打开后自动重新获取广播器并恢复「正在广播」（日志出现新的 `StartAdvertisingSet`）。
- **签名打包**：`.\package.ps1 -Clean` 成功：35 个单测通过、`:app:assembleRelease` 成功、`apksigner verify` 通过（v2 签名 `true`，1 个签名者，证书 DN `CN=mozhu`，证书 SHA-256 `e3e6bc94868efa3536241df6f0b27f9bca956455ef571d4ab82e87ec53851a7d`）；产物 `dist\UnlockPhone-1.0.1-arm64-v8a.apk`，12,584,358 字节，SHA256 `13611E795FD0749ECDFDAA3816A0AA364317DE7F14C3E5DD42A6DB7D2544E081`；`aapt2` 与 zip 列表确认 `native-code: 'arm64-v8a'` 且 `lib/` 仅 `arm64-v8a/libandroidx.graphics.path.so`。调试包 `dist\UnlockPhone-1.0.1-debug.apk`，18,746,189 字节，SHA256 `69381434B8F29931A4FD6428DCD6A1FF3082182535279BC8650607D334D1CDD0`，含 4 个 ABI。
- **打包脚本回归**：从项目外目录调用、`-SkipTests` 重跑、缺失配置 / 非法 ABI / 错误 JSON 均退出码 1（错误 JSON 不回显配置内容）；脚本结束后环境变量恢复（原先存在则还原，原先不存在则清除）；`-Abi "arm64-v8a,x86_64"` 可构建并校验双 ABI；仅设置部分 `RELEASE_*` 环境变量时 Gradle 直接报签名配置不完整；未设置任何签名变量时 `:app:assembleRelease` 仍生成未签名 `arm64-v8a` APK；打包改动后重新运行 `testDebugUnitTest assembleDebug lintDebug` 通过（35 tests，lint 0 error），`dist\UnlockPhone-1.0.1-debug.apk` 已更新为全 ABI（4 个）debug APK。
- **未验证**：
  - 其他厂商机型 / 不同距离与角度下的 RSSI 曲线，以及 UnlockServer 自动锁定与解锁的完整联动（已实测当前 Android 12 真机省电档 RSSI -63 ~ -70 dBm，多数 -63 ~ -68 dBm，多数高于判离后重新进入阈值 -66 dBm）；
  - 不同厂商手机的后台保活（MIUI / HyperOS、ColorOS、OriginOS 等）、Doze 下的时间段切换、开机恢复、系统精确闹钟授权页与电池优化流程；
  - 不同屏幕尺寸、系统字体与深色模式的实际观感。

## 已知限制与安全提示

- **未认证的 BLE 在场信号可被重放**：虚拟地址固定且明文广播，附近攻击者记录载荷后可用任意 BLE 外设重放，使电脑误判手机在附近；固定虚拟地址也可被用于追踪手机。原 UnlockServer 的 MAC 绑定方案同样可被伪造，本方案未从密码学上解决。请保留 Windows 登录密码，不要把自动解锁当作唯一安全防线。
- 虚拟地址不是手机真实蓝牙 MAC，不能连接，也不要勾选「保持连接」。
- Windows 的 DeviceWatcher 可能把同一台手机另列为一条随机地址的未命名 / 真实名称设备；绑定和日常判断请认准 `UnlockPhone-XXXX` 与 `02:55:4C:` 前缀。
- 虚拟地址只有 24 位随机熵（约 1677 万分之一碰撞概率），个人使用足够；不是安全令牌。
- `dist\UnlockPhone-1.0.1-arm64-v8a.apk` 为签名 release（仅 arm64-v8a，密钥库使用本地 `package.local.json` 配置）；`dist\UnlockPhone-1.0.1-debug.apk` 为 debug 签名、含全部 ABI，仅适合模拟器 / 测试。`package.local.json` 含签名口令，已忽略，切勿提交或分享；一旦泄露，他人可用同一证书签名，需要更换密钥并重新签名发布。
- 未启用代码混淆（`isMinifyEnabled = false`）；release 签名使用 v2 方案（minSdk 26，无需 v1）。
- 系统在深度休眠（Doze）下对 `setExactAndAllowWhileIdle` 有频率配额；若配置了间隔只有几分钟的密集时间段，连续切换可能被系统延后。
- 选中「未授予精确闹钟权限」的待机降级时，通知会常驻且耗电略高于退出服务（蓝牙广播仍然按时段关闭）；服务被系统清理后，非精确闹钟无法从后台重新拉起广播，需重新打开应用。

## 目录结构

```
UnlockPhone/
├─ app/src/main/java/com/liaocl/unlockphone/
│  ├─ core/       模型、广播载荷、时间段引擎、设置持久化
│  ├─ service/    广播器、前台服务、闹钟、接收器、权限工具、协调器
│  ├─ ui/         Compose 主题、界面、时间段弹窗、格式化
│  ├─ MainActivity.kt / UnlockPhoneApp.kt
│  └─ ...
├─ app/src/test/  JVM 单元测试（35 个）
├─ docs/superpowers/  设计、计划、ledger（本地工作流产物，已忽略，不提交）
├─ dist/          签名 release APK（arm64-v8a）与调试 APK（全部 ABI）
├─ package.ps1    签名 release 打包脚本（默认 arm64-v8a）
├─ package.local.json.example  打包配置模板（占位符）
├─ package.local.json          本地真实打包配置（忽略，不入库）
├─ AGENTS.md      项目约定、打包 / 签名 / 测试规则
└─ README.md
```

## 安全风险记录

| 项 | 内容 |
|---|---|
| 等级 | 中 |
| 风险点 | 虚拟地址在 BLE 广播中明文且固定；`BluetoothService.AdvWatcher_Received` 解析外部广播载荷；`UnlockPhoneAdvertisement` 处理外部输入 |
| 攻击路径 | 附近攻击者接收一次广播后用 BLE 外设重放；或向扫描器发送畸形 Manufacturer Data |
| 影响 | 重放可触发自动解锁 / 阻止锁屏；固定 ID 可被追踪；解析越界可导致扫描异常 |
| 缓解 | 解析器严格校验 Company ID、长度、magic 与虚拟前缀，失败即忽略；载荷不含账号 / 真实 MAC / 其他隐私；应用无网络权限、不落盘广播数据；README 与界面提示保留 Windows 密码；仍无法防止重放 / 中继 |
| 结论 | 残余风险由用户知悉后自用；如需抗重放，应改用配对 + 挑战应答的 GATT 方案（未包含在本次范围） |
