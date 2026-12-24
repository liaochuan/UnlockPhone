# UnlockPhone（解锁广播）

Android BLE 广播应用：手机按设定时段发送广播，电脑端 [UnlockServer](https://github.com/liaochuan/UnlockServer) 据此判断手机是否在附近，从而自动解锁 / 锁定 Windows。电脑端与手机端独立发布，请从 [UnlockServer Releases](https://github.com/liaochuan/UnlockServer/releases) 单独下载与更新。

- 应用名：**解锁广播**
- 包名：`com.liaocl.unlockphone`
- 当前版本：`1.2.1`（`versionCode 5`）
- 支持系统：Android 8.0（API 26）及以上

## 功能

- **持续 BLE 广播**：前台服务 + 看门狗维持不可连接的 legacy BLE 广播；应用本身不扫描、不连接、不联网。
- **配对认证广播（`USP2`）**：首次启动生成 16 字节随机密钥，使用 Android Keystore AES-256-GCM 加密后保存在应用私有 SharedPreferences。配对码为密钥的 32 位大写十六进制（每 4 位以 `-` 分组显示）：
  - 默认遮罩，点击「显示配对码」后显示，30 秒自动隐藏，离开前台立即隐藏；
  - 可点击「复制配对码」经 `copySensitiveText` 写入剪贴板（Android 13+ 标记为敏感内容），复制后请及时清空系统剪贴板；
  - 主广播按 5 秒时间片使用 HMAC-SHA256 更新载荷，不包含固定虚拟地址。
- **设备名称**：由手机端设置（默认「解锁广播」，最多 20 字节 UTF-8），经 scan response 的 `USPN` Manufacturer Data 广播，电脑端扫描列表直接显示。
- **广播时间段**：全天广播 / 按时间段；多条规则可单独启停、增删改；按星期重复（左闭右开）；支持跨午夜；开始与结束相同表示所选日期全天。
- **三档功耗**：仅广播频率不同，发射功率统一为高（`TX_POWER_HIGH`，+1 dBm），详见[电量与后台策略](#电量后台与权限)。
- **中文界面**：状态卡、设备名称修改、配对码显示 / 隐藏 / 复制 / 重新生成（二次确认）、权限申请与提示、精确闹钟 / 电池优化 / 通知提示。

## 安装与使用

### 1. 安装 APK

- 正式使用：从 [UnlockPhone Releases](https://github.com/liaochuan/UnlockPhone/releases) 下载签名 Release APK（仅 `arm64-v8a`），或本地执行 `package.ps1` 构建。
- 开发调试：执行 `.\gradlew.bat :app:assembleDebug`，使用 `app\build\outputs\apk\debug\app-debug.apk`（全部 ABI）。
- 安装：`adb install -r <apk>`，或传到手机后允许安装未知来源应用。

### 2. 手机端设置

1. 打开「解锁广播」，按提示授予「附近设备」（Android 12+）与通知权限。
2. 选择「全天广播」或「按时间段」，配置时间段与功耗档位。
3. 在「配对码」卡片按需设置设备名称（默认「解锁广播」，最多 20 字节 UTF-8）：
   - 当前名称默认以只读方式显示，点击「修改名称」才进入编辑态；
   - 保存或取消后退出编辑态、清空焦点并收起键盘；超过 20 字节 UTF-8 时会提示无效，需缩短后保存。
4. 打开「启用解锁广播」。状态卡显示「正在广播」。
5. 需要配对时点击「显示配对码」（或「复制配对码」），在电脑端输入或粘贴 32 位配对码（形如 `XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX`）。
   - 若提示无法读取或生成配对密钥，点「重试」或检查系统密钥库；缺少密钥时停止广播，不回退旧协议。
   - 「重新生成」需二次确认；确认后旧配对码立即失效，所有已配对电脑都要用新码重新配对。
6. 使用「按时间段」模式时，建议授予「闹钟和提醒」权限，并在应用详情 → 电池中将本应用设为「不受限制」。

> 手机不再显示或复制旧版 `UnlockPhone-XXXX` 设备名和 `02:55:4C:XX:XX:XX` 虚拟地址。

### 3. 电脑端配对绑定

**升级顺序**：先更新电脑端 `UnlockServer`（需支持 `USP2`/`USPN`），再更新/安装手机端 APK 并配对；旧版电脑端无法验证 `USP2`。

1. 手机打开「解锁广播」，确认/设置设备名称，并点击「显示配对码」。
2. 电脑打开 `UnlockServer`，进入「设备」页并保持搜索。扫描列表会置顶显示带「解锁广播」与「待配对」标记的设备，名称来自手机 `USPN`（未收到 `USPN` 时回退显示默认「解锁广播」）；也可用列表上方的「解锁广播」筛选快速定位。
3. 点击该解锁广播设备，在弹出的配对码对话框中输入手机显示的 32 位配对码（可含 `-` 或空格，输入框不显示明文）并确认：
   - 配对成功：电脑端用该设备最近一次广播载荷验证配对码后保存配对密钥，按手机设置的名称添加 BLE 设备，逻辑地址为 `phone:<16 位 KeyId>`（仅本地识别，不是真实蓝牙 MAC，也不出现在广播中）；列表显示手机设置的名称并带「解锁广播」徽标，同时提示成功。
   - 配对失败：会提示配对码格式错误、与当前广播不匹配/广播已过期、配对码已存在（`KeyId` 已配对）等原因，并清空密码框；靠近手机并确认显示的是最新配对码后重试。
4. 不要勾选「保持连接」：`phone:<KeyId>` 逻辑地址只用于匹配认证广播，不能建立 GATT 连接。
5. 按 UnlockServer 原有方式开启监控并配置自动锁定 / 自动解锁、RSSI 阈值、延迟等。

### 4. 改名、移除与离开判定

- **手机改名**：保存新名称后通过 `USPN` 广播；已配对手机改名会同步更新电脑端绑定设备名称并保存。未配对候选按名称去重，仅保留最新一条，约 10 秒未收到广播后旧名称/旧地址自动隐藏清理。
- **移除设备**：电脑端移除设备需二次确认，并同步删除该手机配对密钥；之后该手机（或旧配对码）不再能通过认证广播解锁。
- **重新生成配对码**：旧码立即失效，所有已配对电脑需重新配对。
- **离开判定**：关闭手机蓝牙、手机关机、超出范围或手机停止广播超过 UnlockServer 的在场窗口（默认 30 秒）后，电脑端按原逻辑判定离开。
- **旧版 v1**：`USP1` 固定虚拟地址广播默认被拒绝，不参与在场判定/解锁；仅临时兼容时可由管理员在电脑端 `unlockserver.ini` 的 `[setting]` 下设置 `allowlegacyphonebeacon=1` 并重启（不推荐，旧协议未认证，可被伪造/重放；配对完成后应改回 `0`）。

## 广播协议 v2（USP2）

Android 端通过 `BluetoothLeAdvertiser.startAdvertisingSet` 发送传统（legacy）不可连接、可扫描（`scannable=true`）的 BLE 广播：

### 主广播 Advertising Data

Company ID：`0xFFFF`，Manufacturer Data 载荷 22 字节：

| 偏移 | 长度 | 内容 |
|---|---|---|
| 0 | 4 | ASCII `USP2`（`55 53 50 32`） |
| 4 | 4 | `slot`，无符号 32 位大端：`floor(unixMs / 5000) mod 2^32` |
| 8 | 4 | `rotatingId = HMAC-SHA256(key, ASCII("UnlockPhone-v2-id") \|\| slotBE)[0..3]` |
| 12 | 10 | `tag = HMAC-SHA256(key, ASCII("UnlockPhone-v2-tag") \|\| payload[0..11])[0..9]` |

### scan response（`USPN` 设备名）

- Company ID 同为 `0xFFFF`，Manufacturer Data 为 ASCII `USPN`（`55 53 50 4E`）+ UTF-8 设备名称。
- 名称去除首尾空白后为 1..20 字节，默认「解锁广播」；底层名称规范化超出 20 字节时按 Unicode 码点截断，不切坏 UTF-8；界面保存前会先校验并提示无效。
- 含 Company ID 的 AD 结构不超过 28 字节，适配 scan response 31 字节负载限制。
- 主 `USP2` 载荷与安全验证不依赖 `USPN`。旧版 Windows 忽略未知 Manufacturer Data，仍可验证 `USP2`；旧版手机/未收到 `USPN` 时 Windows 回退显示默认「解锁广播」。

### 密钥、验证与刷新

- **密钥与配对码**：`key` 为 16 字节随机共享密钥；配对码是密钥的 32 位大写十六进制，输入时忽略 `-`、空白且不区分大小写，通过手机屏幕带外输入/复制到电脑端，不经网络传输。
- **逻辑地址与 KeyId**：`KeyId = lowercase_hex(SHA-256(ASCII("UnlockPhone-v2-key") || key)[0..7])`（16 位十六进制）；Windows 本地使用 `phone:<KeyId>` 作为稳定逻辑地址，并显示手机设置的名称。`KeyId` 与密钥均不出现在广播中，Android 端也不显示 `KeyId`。
- **时间片与刷新**：`SLOT_SECONDS = 5`；Android 在下一个整 5 秒边界后 50ms 通过 `AdvertisingSet.setAdvertisingData` / `setScanResponseData` 就地刷新载荷与名称（仅在首次启动、档位变化或就地更新失败时重启广播），保持 BLE 广播地址稳定；同一时间片内按功耗档位重复发送同一令牌。
- **验证窗口**：Windows 仅使用已绑定密钥验证当前时间片 `[-1, 0, +1]`（前后各 1 个 5 秒时间片），重新计算 `rotatingId` 与 `tag` 并做常量时间比较；错误密钥、未知密钥、篡改 `tag`、长度/魔数/Company ID 不符或时间片超出 `±1`（如 `slot±2`）均不会通过认证，不当作在场/解锁信号，也不会回退到 `USP1` 或真实随机地址。
- **未配对候选**：形状合法但未配对/未通过验证的 `USP2` 仅在 Windows 扫描列表中作为「待配对」候选置顶展示，用于点击配对验证；不参与在场判定/自动解锁。畸形 `USP2` 整包忽略。
- **时钟同步与重放窗口**：两端时钟需大致同步，偏差超过约 1 个时间片（约 5 秒，边界处略有差异）会验证失败；同一载荷被捕获后在 `±1` 窗口内最多约 10 秒可能重复通过验证，过期后失效。
- **旧协议 v1（仅历史兼容）**：旧版载荷为 10 字节 ASCII `USP1` + 6 字节虚拟地址（`02:55:4C` 前缀）。当前应用不再发送 `USP1`；Windows 默认拒绝 `USP1`，仅管理员在 `unlockserver.ini` 的 `[setting]` 设置 `allowlegacyphonebeacon=1` 时临时识别并记录警告日志。即使开启 legacy，验证失败的 `USP2` 也不会通过认证，不降级。

### 固定测试向量（两端一致）

两端单元测试/回归测试共用以下合成向量；任何一端修改协议必须同步另一端：

- `key = 000102030405060708090A0B0C0D0E0F`（配对码 `0001-0203-0405-0607-0809-0a0b-0c0d-0e0f`）
- `KeyId = 918ef2367d1ea6d9`
- `slot 1000 = 55535032000003e85261261cac553d50a9771a91bdeb`
- `slot 1001 = 55535032000003e9be9ba1233f24d244f1c734f6c718`

## 电量、后台与权限

| 档位 | 广播间隔（约） | 发射功率 | 适用 |
|---|---|---|---|
| 省电（默认） | 1 秒 | 高（固定 +1 dBm） | 日常使用，最省电；UnlockServer 默认 8 秒信号窗口足够 |
| 均衡 | 250 毫秒 | 高（固定 +1 dBm） | 觉得解锁反应偏慢 |
| 灵敏 | 100 毫秒 | 高（固定 +1 dBm） | 需要最快解锁响应，耗电最高 |

> 三档只改变广播频率，发射功率统一使用 `TX_POWER_HIGH`（+1 dBm）。不要改回低发射功率：低功率下 RSSI 可能低于 UnlockServer 默认阈值，导致被判定为“不在附近”。

调度与后台：

- 全天模式或处于广播时段内：前台服务运行并广播，广播期间持有 `PARTIAL_WAKE_LOCK` 保证息屏/后台休眠时 5 秒时间片刷新与看门狗照常执行，停止广播或服务销毁时释放；时间段外不广播，授予精确闹钟权限后停止前台服务，仅保留切换闹钟。
- 按时间段、**未授予**精确闹钟权限：退化为时段外保持前台服务待机（不广播），由服务内 10 秒看门狗按时切换；但 Android 12+ 的非精确闹钟不能在后台拉起已被系统清理的前台服务，此时需重新打开应用或授予精确闹钟权限。手机深度休眠时切换也可能延迟。
- 授予「闹钟和提醒」权限后，系统在权限可用状态变化时会通知应用重排闹钟 / 同步服务；若之后撤销权限，系统可能强制停止应用并取消闹钟，需要重新打开应用（或等待开机 / 系统时间变化）恢复。
- 每 10 秒看门狗：蓝牙重新打开后自动恢复；广播被系统停止后自动重启（启动失败至少间隔 15 秒重试）。
- 开机、应用更新、系统时间 / 时区变化后自动重排闹钟。
- 不申请 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`，仅提示用户手动将应用设为「不受限制」。部分厂商系统（MIUI / HyperOS、ColorOS、OriginOS 等）还需在系统管家中允许自启动 / 后台运行 / 锁定最近任务。

时间段语义：重复日期按时间段开始日计算（如周五 22:00–07:00 覆盖周五 22:00 至周六 07:00）；区间左闭右开；多条规则取并集，没有启用规则时不广播；开始 == 结束表示所选日期 00:00–24:00。

| 权限 | 用途 |
|---|---|
| `BLUETOOTH_ADVERTISE`、`BLUETOOTH_CONNECT`（Android 12+ 运行时） | 发送 BLE 广播、读取蓝牙开关状态 |
| `BLUETOOTH`、`BLUETOOTH_ADMIN`（≤ Android 11，安装时） | 旧系统蓝牙广播 |
| `POST_NOTIFICATIONS`（Android 13+ 运行时，可选） | 显示前台服务常驻通知；拒绝不影响广播 |
| `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_CONNECTED_DEVICE` | `connectedDevice` 类型前台服务 |
| `WAKE_LOCK` | 仅广播期间持有 `PARTIAL_WAKE_LOCK`，防止 CPU 休眠挂起 5 秒时间片刷新；停止广播/服务销毁即释放 |
| `RECEIVE_BOOT_COMPLETED` | 开机后恢复时段调度 |
| `SCHEDULE_EXACT_ALARM`（特殊权限，手动授予） | 时段边界准时切换；未授予时走待机降级 |

应用声明 `android.hardware.bluetooth_le` 必需特性；不申请网络、位置、相机、存储权限，也没有 `INTERNET` 权限。使用 `USP2` 认证广播不需要 WiFi / 局域网 / 云端账号，手机与电脑不需要处于同一网络。密钥仅加密保存在本机 Android Keystore + 私有 SharedPreferences；`allowBackup=false` 且备份规则排除全部数据。配对码不写入日志、通知或广播明文，仅在用户主动点击「复制配对码」时写入系统剪贴板。

## 构建与测试

环境要求：JDK 17+、Android SDK；工具链为 Gradle 9.7.1 wrapper、AGP 9.4.1、Kotlin 2.4.20、compileSdk 37 / targetSdk 36 / minSdk 26、build-tools 36.1.0。打包脚本通过本地忽略的 `package.local.json` 指定 JDK、Android SDK 与签名配置。

```powershell
# JVM 单元测试（当前 73 个）
.\gradlew.bat :app:testDebugUnitTest --console=plain

# Debug APK（全部 ABI，供模拟器 / 测试）
.\gradlew.bat :app:assembleDebug --console=plain

# Lint
.\gradlew.bat :app:lintDebug --console=plain
```

- 测试报告：`app\build\reports\tests\testDebugUnitTest\index.html`
- Lint 报告：`app\build\reports\lint-results-debug.html`
- Debug APK：`app\build\outputs\apk\debug\app-debug.apk`

### 签名打包（Release，默认仅 arm64-v8a）

统一使用仓库根目录的 `package.ps1`：

```powershell
.\package.ps1                 # 单测 + 签名 release（arm64-v8a）+ 验签 + 复制到 dist
.\package.ps1 -SkipTests      # 跳过单测
.\package.ps1 -Clean          # 先 clean 再打包
.\package.ps1 -Abi x86_64     # 临时打其他 ABI（仅调试用）
.\package.ps1 -ConfigFile <path> -OutputDir <dir>
```

- 配置文件默认读取根目录 `package.local.json`（模板见 `package.local.json.example`）；该文件已忽略，**含签名口令，禁止提交或分享**。
- 必填字段：`androidHome`、`javaHome`、`storeFile`、`keyAlias`、`storePassword`、`keyPassword`；可选 `storeType`（默认 `PKCS12`）。
- 脚本通过环境变量向 Gradle 传递签名信息，口令不会打印或出现在命令行参数中；退出时恢复环境变量。
- Release 默认只包含 `arm64-v8a`；脚本校验 APK 内 `lib/<abi>/` 集合与请求 ABI 完全一致，并使用 `apksigner` 验签，失败时不会覆盖已有有效产物。
- 产物：`dist\UnlockPhone-<versionName>-<abi>.apk`，默认 `dist\UnlockPhone-1.2.1-arm64-v8a.apk`，脚本输出路径、版本、ABI、大小与 SHA256。
- 直接执行 `.\gradlew.bat :app:assembleRelease` 且未设置 `RELEASE_*` 环境变量时生成未签名 APK；正式打包请使用 `package.ps1`。
- 更完整的构建、签名与安全约定见 `AGENTS.md`。

## 已知限制与安全提示

- **残余中继风险**：`USP2` 时间片 HMAC 可抵抗被动嗅探后的长期重放、伪造和固定虚拟地址追踪，但单向 BLE 广播无法防止主动实时中继或物理距离欺骗，RSSI 也可能被攻击者控制。请保留 Windows 登录密码，不要把自动解锁当作唯一安全防线。
- **配对码即密钥**：不要拍照或发给他人；确需复制时使用「复制配对码」并随后及时清空系统剪贴板，在电脑端输入时也不要在截图、聊天或日志中传播。
- **密钥存储与损坏回退**：Android 端使用 Android Keystore AES-256-GCM 包装密钥，密文存于应用私有 SharedPreferences；Keystore 密钥被清除或数据损坏时无法解密，`ensureKey` 会生成新密钥，旧配对立即失效，需要重新配对（界面提供重试，但不会恢复旧密钥）。
- **逻辑地址不是蓝牙 MAC**：配对后 Windows 使用 `phone:<KeyId>` 逻辑地址和手机设置的名称，不能建立连接，不要勾选「保持连接」。Windows 的 DeviceWatcher 可能把同一台手机另列为一条随机地址的未命名/真实名称设备，日常判断请认准配对后的名称与「解锁广播」徽标。
- **时钟同步**：两个 5 秒时间片相邻校验，手机与电脑时钟偏差超过约 5 秒会导致 Windows 验证失败；两端请开启自动时间同步。
- **旧版 v1 与打包**：旧 `USP1` 广播默认被拒绝，仅管理员可在 `unlockserver.ini` 的 `[setting]` 设置 `allowlegacyphonebeacon=1` 临时兼容，完成后应改回 `0`。当前 Release 使用 v2 签名（minSdk 26，无需 v1）；release 未启用代码混淆，仅适合个人自用，正式分发前建议更换独立高强度签名密钥并妥善保管 `package.local.json`。
- **远程协议 v2 服务端依赖**：电脑端远程解锁默认 `protocolmode=legacy` 兼容未升级的外部服务端；协议 v2 需服务端支持，需在 UnlockServer 侧单独配置与验证，详见 UnlockServer 文档。
- **Doze / 厂商后台限制**：深度休眠下精确闹钟有频率配额，密集时间段切换可能被系统延后；未授予精确闹钟权限时，服务被系统清理后无法从后台重新拉起广播，需重新打开应用。
- **验证状态**：已通过本地 JVM 单测、`assembleDebug`、`lintDebug` 与签名 Release 打包验签；真机 Keystore / 剪贴板敏感标记 / 后台保活及 Windows 真机配对与联调仍需实机验证。

## 目录结构

```text
UnlockPhone/
├─ app/src/main/java/com/liaocl/unlockphone/
│  ├─ core/       模型、USP2/USPN 协议、配对密钥库、同步策略、时间段引擎、设置持久化
│  ├─ service/    广播器、前台服务、闹钟调度、接收器、权限工具、广播协调器
│  ├─ ui/         Compose 主题、主界面、时间段弹窗、剪贴板与格式化
│  ├─ MainActivity.kt
│  └─ UnlockPhoneApp.kt
├─ app/src/main/res/         字符串、主题、图标、备份排除规则
├─ app/src/test/java/com/liaocl/unlockphone/core/   JVM 单元测试
├─ package.ps1               签名 Release 打包入口
├─ package.local.json.example 打包配置模板（占位符）
├─ AGENTS.md                 项目约定、打包 / 签名 / 测试规则
└─ README.md
```

## 相关项目

- 电脑端：[UnlockServer](https://github.com/liaochuan/UnlockServer)（[Releases](https://github.com/liaochuan/UnlockServer/releases)）
- 手机端：[UnlockPhone](https://github.com/liaochuan/UnlockPhone)（[Releases](https://github.com/liaochuan/UnlockPhone/releases)）
