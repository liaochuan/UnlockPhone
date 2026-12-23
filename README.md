# UnlockPhone

配套 [UnlockServer](https://github.com/liaochuan/UnlockServer) 使用的 Android BLE 广播应用：手机按设定时段持续发送 BLE 广播，电脑端 `UnlockServer` 据此判断手机在附近，从而自动解锁 / 锁定 Windows。

- 应用名：**解锁广播**
- 包名：`com.liaocl.unlockphone`
- 版本：`1.2.0`（versionCode 4）
- 支持系统：Android 8.0（API 26）及以上
- 签名发布 APK（需本地执行 `package.ps1` 构建）：`dist/UnlockPhone-1.2.0-arm64-v8a.apk`（仅 `arm64-v8a`）
- 调试 APK（全部 ABI，供模拟器 / 测试）：`dist/UnlockPhone-1.2.0-debug.apk`（由 `app/build/outputs/apk/debug/app-debug.apk` 复制）

> 本仓库：https://github.com/liaochuan/UnlockPhone（`main` 分支）；配套电脑端：[UnlockServer](https://github.com/liaochuan/UnlockServer)（`liaocl` 分支，含 `UnlockPhone` 认证广播 v2 支持）。`dist/` 已在 `.gitignore` 忽略、不随仓库发布，APK 需在本地构建生成，详见下文「安装与使用」。
>
> **2026-12-23 版本 1.2.0（versionCode 4）**：配对码卡新增复制按钮（经 `copySensitiveText`，API 33+ 设置 `EXTRA_IS_SENSITIVE`），设备名称由手机端设置（默认「解锁广播」，UTF-8 最多 20 字节），并在 scan response 中以 Manufacturer Data `USPN` 广播；主广播仍为 22 字节 `USP2`，不降级 v1。2026-12-23 已在 worktree 以本地忽略的 `package.local.json` 执行 `.\package.ps1 -Clean` 重建签名 release APK（版本 `1.2.0`，versionCode 4）：`dist\UnlockPhone-1.2.0-arm64-v8a.apk`，12,612,018 字节，SHA256 `BF1F0465D3821A4D4BD175FDDBD1D08B6E0714267C96BE84780D4F8F5B9FCB7F`，仅 `arm64-v8a`，v2 签名通过（`CN=mozhu`）；重新打包包含“保存设备名称后退出编辑态/收起键盘”与“广播载荷/名称就地更新保持地址稳定”修复。尚未发布 Release。

## 功能

- **持续 BLE 广播**：前台服务 + 看门狗维持不可连接的 legacy BLE 广播；不扫描、不连接、不联网。
- **配对认证广播（USP2）**：首次启动生成 16 字节随机密钥，使用 Android Keystore AES-256-GCM 加密后保存在应用私有 SharedPreferences；配对码是密钥的 32 位大写十六进制（每 4 位以 `-` 分组显示），默认遮罩，点击「显示配对码」后显示，30 秒自动隐藏，离开前台立即隐藏；可通过「复制配对码」主动复制（Android 13+ 标记为敏感剪贴板内容），复制后请及时清空系统剪贴板。主广播载荷按 5 秒时间片用 HMAC-SHA256 认证更新，不包含固定虚拟地址；设备名称由手机端设置（默认「解锁广播」，最多 20 字节 UTF-8），随 scan response 的 `USPN` Manufacturer Data 广播。
- **广播时间段**：
  - 全天广播 / 按时间段；
  - 多条时间段，可单独启停、增删改；
  - 按星期重复，左闭右开；
  - 支持跨午夜（如周五 22:00–次日 07:00）；
  - 开始与结束相同表示所选日期全天（00:00–24:00）。
- **电量考虑**：
  - 三档仅广播频率不同：省电（约 1 秒/次，默认，最省电）/ 均衡（约 250 毫秒/次）/ 灵敏（约 100 毫秒/次，最耗电）；三档发射功率统一为高（+1 dBm），避免低功率导致 RSSI 低于 UnlockServer 阈值而被判为“不在附近”；
  - 主广播不连接（legacy `scannable=true`），不携带设备名；设备名仅由 scan response 的 `USPN` Manufacturer Data 携带，降低主广播包长度；
  - 时间段外不广播；授予精确闹钟权限后还会停止前台服务，只保留切换闹钟。
- **中文界面**：状态卡、设备名称设置与保存（电脑端扫描列表显示）、配对码显示 / 隐藏 / 复制 / 重新生成（二次确认）、权限申请与提示、精确闹钟 / 电池优化 / 通知提示、使用说明。

## 安装与使用

### 1. 电脑端

`UnlockServer.Wpf` 需要包含 `USP2` 配对认证广播支持（已在 [liaochuan/UnlockServer](https://github.com/liaochuan/UnlockServer) 的 `liaocl` 分支提供）：

- 新增 [`UnlockServer.Wpf/Services/UnlockPhoneBeacon.cs`](https://github.com/liaochuan/UnlockServer/blob/liaocl/UnlockServer.Wpf/Services/UnlockPhoneBeacon.cs)（`USP2` 协议/固定向量、`USPN` 设备名解析）、`PhoneBeaconVerifier.cs`（按已配对密钥验证并映射 `phone:<KeyId>`/手机设置名称，未配对/未知密钥的合法 `USP2` 标记为待配对候选）、`PhoneKeyStore.cs`（管理员独占 DPAPI 密钥库）；
- [`UnlockServer.Wpf/Services/BluetoothService.cs`](https://github.com/liaochuan/UnlockServer/blob/liaocl/UnlockServer.Wpf/Services/BluetoothService.cs) 的 `AdvWatcher_Received` 按原始 BLE 地址缓存主广播 `USP2` 与 `USPN` scan response：已验证设备映射到逻辑地址 `phone:<KeyId>` 并使用手机设置的名称；未配对/未知密钥但格式合法的 `USP2` 只在扫描列表置顶展示为待配对设备（不参与在场/解锁），点击后输入配对码验证；旧 `USP1` 广播默认拒绝；
- 设备列表新增「解锁广播」筛选类型；配对入口位于扫描列表中点击未配对解锁广播设备弹出的配对码对话框，设备名称由手机端设置；回归测试与 `README.md` 修改点清单同步更新。

**升级顺序**：先更新电脑端（包含 v2 支持），再更新 / 安装手机端并配对；旧电脑端无法验证 `USP2`。临时兼容旧版手机端 APK 时可在 `unlockserver.ini` 的 `[setting]` 下设置 `allowlegacyphonebeacon=1`（不推荐，旧协议未认证、可被伪造/重放；配对完成后应改回 `0` 并重启）。

以下命令在 `UnlockServer` 仓库根目录执行（未克隆时先 `git clone https://github.com/liaochuan/UnlockServer.git` 并 `cd UnlockServer`）：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\build-wpf.ps1 -Configuration Release
```

产物：`UnlockServer.Wpf\bin\Release\UnlockServer.exe`。  
若要重新生成便携 zip，使用 `scripts\package-portable.ps1`。本地 `dist\` 中旧构建的便携包不包含本次 `USP2` 改动，请以实际构建结果为准。

### 2. 手机端

1. 安装手机端 APK：正式使用请使用已打包的签名 release 包 `dist\UnlockPhone-1.2.0-arm64-v8a.apk`（仅 `arm64-v8a`），或使用 Debug 包 `app\build\outputs\apk\debug\app-debug.apk`（全部 ABI，适合验证）。`adb install -r <apk>` 或传到手机手动安装并允许安装未知来源应用。
2. 打开「解锁广播」，按提示授予「附近设备」（Android 12+）与通知权限。
3. 按需选择「全天广播」或「按时间段」，配置时间段与功耗档位。
4. 打开「启用解锁广播」。状态卡显示「正在广播」；在「配对码」卡片可按需设置「设备名称（电脑端显示）」（默认「解锁广播」，最多 20 字节 UTF-8）并点击「显示配对码」，把显示的 32 位大写十六进制配对码（形如 `XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX`）在电脑端配对对话框中输入或粘贴。
   - 配对码默认显示为 `••••••••`，点击后 30 秒自动隐藏，离开前台（如切到最近任务/锁屏）立即隐藏；可点击「复制配对码」主动复制（Android 13+ 标记为敏感剪贴板内容），复制后请及时清空系统剪贴板。
   - 设备名称在本页设置并保存：默认以只读方式显示当前名称，点击「修改名称」才进入输入编辑态；保存或取消后退出编辑态、清空焦点并收起键盘，不再停留为正在编辑。名称通过 scan response 的 `USPN` Manufacturer Data 广播，电脑端扫描列表直接显示，不再在电脑端输入名称；名称超过 20 字节 UTF-8 时界面提示无效，需缩短后保存。
   - 手机不再显示旧版 `UnlockPhone-XXXX` 设备名或 `02:55:4C:XX:XX:XX` 虚拟地址，也不需要复制虚拟地址。
   - 若「不可读取或生成配对密钥」，点「重试」或检查系统密钥库；「重新生成」需二次确认，确认后旧配对码立即失效，所有已配对电脑都要重新输入新码。
5. 建议在「按时间段」模式下点击提示，授予「闹钟和提醒」权限，并在应用详情 → 电池中选择「不受限制」。

### 3. 在 UnlockServer 中配对绑定

**先电脑端、后手机端**：电脑端需已更新到包含 `USP2` 支持的版本，再更新 / 安装上面的手机端并配对。

1. 手机打开「解锁广播」，在「配对码」卡片确认/设置设备名称，并点击「显示配对码」（或「复制配对码」）。
2. 电脑打开 `UnlockServer`，进入「设备」页并保持搜索；扫描列表会置顶显示手机的解锁广播（带「解锁广播」与「待配对」标记，名称来自手机 `USPN`；旧版手机没有 `USPN` 时显示默认「解锁广播」）。**点击该解锁广播设备**弹出配对码对话框，输入手机显示的 32 位配对码（可含 `-` 或空格，输入框不显示明文）并确认配对；也可用列表上方「解锁广播」筛选快速定位。
   - 配对成功：电脑端用该设备最近一次广播载荷验证配对码后保存配对密钥，按手机设置的名称添加 BLE 设备，地址为逻辑地址 `phone:<16 位 KeyId>`（仅本地识别，不是真实蓝牙 MAC，也不是广播内容）；设备列表显示手机设置的名称并带「解锁广播」徽标，扫描后 RSSI 正常刷新；界面同时提示配对成功及设备名。
   - 配对失败会提示原因（配对码格式错误、与当前广播不匹配/广播已过期、重复配对码等）：格式错误提示「配对码格式不正确：请输入手机显示的 32 位十六进制配对码（可含 - 或空格）」；密钥不匹配或广播过期请靠近手机并确认显示的是最新配对码后重试；重复配对码提示该配对码已存在（KeyId 已配对）且不覆盖原有密钥。
   - 点击未配对设备不会再把它当作普通蓝牙设备直接绑定；需通过上述配对码对话框完成配对。配对码就是密钥，不要拍照或发给他人；复制后请及时清空系统剪贴板，完成后可点「隐藏配对码」。
3. 不要勾选「保持连接」：`phone:<KeyId>` 逻辑地址只用于匹配认证广播，不能建立 GATT 连接。
4. 按 UnlockServer 原有方式开启监控并配置自动锁定 / 自动解锁、RSSI 阈值、延迟等。移除该设备时电脑端会二次确认并同步删除配对密钥；之后该手机（或旧配对码）不再能通过认证广播解锁。
5. 关闭手机蓝牙、手机关机、超出范围或手机端停止广播超过 UnlockServer 的在场窗口（默认 30 秒）后，电脑会按原逻辑判定离开。
6. 旧版 APK（v1 `USP1` 固定虚拟地址广播）默认被拒绝，不参与在场判定/解锁；仅临时兼容时可由管理员在电脑端 `unlockserver.ini` 的 `[setting]` 下设置 `allowlegacyphonebeacon=1` 并重启（不推荐，完成配对后应改回 `0`）。

## 广播协议 v2（USP2）

Android 端通过 `BluetoothLeAdvertiser.startAdvertisingSet` 发送传统（legacy）不可连接、可扫描（`scannable=true`）BLE 广播：

- 主广播 Advertising Data：Company ID `0xFFFF`，Manufacturer Data 载荷（22 字节）：

| 偏移 | 长度 | 内容 |
|---|---|---|
| 0 | 4 | ASCII `USP2`（`55 53 50 32`） |
| 4 | 4 | `slot`，无符号 32 位大端：`floor(unixMs / 5000) mod 2^32` |
| 8 | 4 | `rotatingId = HMAC-SHA256(key, ASCII("UnlockPhone-v2-id") || slotBE)[0..3]` |
| 12 | 10 | `tag = HMAC-SHA256(key, ASCII("UnlockPhone-v2-tag") || payload[0..11])[0..9]` |

- scan response（`USPN` 设备名）：Company ID 同为 `0xFFFF`，Manufacturer Data 为 ASCII `USPN`（`55 53 50 4E`）+ UTF-8 编码的设备名称；名称去除首尾空白后为 1..20 字节，默认「解锁广播」，超出 20 字节按 Unicode 码点截断，总 Manufacturer Data 不超过 24 字节（含 Company ID 的 AD 结构不超过 28 字节，适配 scan response 31 字节负载限制）。手机端界面在保存前按 20 字节 UTF-8 校验并提示无效；主 `USP2` 载荷与安全验证不依赖 `USPN`。旧版 Windows 忽略未知 Manufacturer Data，仍可验证 `USP2`；旧版手机/未收到 `USPN` 时 Windows 回退显示默认「解锁广播」。

- **密钥与配对码**：`key` 为 16 字节随机共享密钥；配对码是密钥的 32 位大写十六进制（UI 每 4 位以 `-` 分组，电脑端输入忽略 `-` 与空白且不区分大小写），由用户从手机屏幕带外手输/粘贴到电脑端，不经网络传输。
- **逻辑地址与 KeyId**：`KeyId = lowercase_hex(SHA-256(ASCII("UnlockPhone-v2-key") || key)[0..7])`（16 位 hex）；Windows 本地使用 `phone:<KeyId>` 作为稳定逻辑地址并显示 `USPN` 中的手机设置名称（无 `USPN` 时回退默认「解锁广播」）。`KeyId` 和密钥都不出现在广播中，Android 端也不显示 KeyId。
- **时间片与刷新**：`SLOT_SECONDS = 5`；Android 在下一个整 5 秒边界后 50ms 通过 `AdvertisingSet.setAdvertisingData` / `setScanResponseData` 就地刷新 `USP2` 载荷与 `USPN` 名称（仅在首次启动、档位变化或就地更新失败时停止并重新开始广播），保持 BLE 广播地址稳定，避免电脑端未配对候选因地址轮换累积重复条目；同一时间片内按功耗档位重复发送同一令牌（省电约 1 秒、均衡约 250 毫秒、灵敏约 100 毫秒一次）；Windows 处理一次广播时重新计算当前时间片。
- **验证窗口**：Windows 仅使用已绑定密钥验证当前时间片 `[-1, 0, +1]`（前后各 1 个 5 秒时间片），重新计算 `rotatingId` 与 `tag` 并做常量时间比较；错误密钥、未知密钥、篡改 `tag`、长度/魔数/Company ID 不符或时间片超出 `±1`（如 `slot±2`）均不会通过认证，不当作任何在场/解锁信号，**不会**回退到 `USP1` 或真实随机地址。形状合法的未配对/未通过验证 `USP2` 只在 Windows 扫描列表中作为「待配对」候选置顶展示（用于点击配对验证输入配对码），不参与在场判定/自动解锁，配对成功后转为逻辑地址 `phone:<KeyId>`；畸形 `USP2` 整包忽略。
- **时钟同步容差与重放窗口**：两端时钟需大致同步，时间偏差超过约 1 个时间片（约 5 秒，边界处略有差异）会导致验证失败；同一载荷被捕获后在仍落入 `±1` 窗口期间最多约 10 秒内可能重复通过验证，过期后自动失效。被动嗅探得到的过期载荷无法长期重放。
- **旧协议 v1（仅历史兼容）**：旧版载荷为 10 字节 ASCII `USP1` + 6 字节虚拟地址（`02:55:4C` 前缀）。当前 Android 应用不再发送 `USP1`，缺少密钥时停止广播而不回退 v1；Windows 默认拒绝 `USP1`（`AllowLegacyPhoneBeacon=false`），仅管理员在 `unlockserver.ini` 的 `[setting]` 下设置 `allowlegacyphonebeacon=1` 时才临时识别并记录警告日志（不安全：未认证，可被伪造/重放，且无物理距离保证），配对完成后应恢复默认。即使开启 legacy，验证失败的 `USP2` 仍整体忽略，不降级。
- **残余风险**：时间片 HMAC 能抵抗被动嗅探后的长期重放、任意伪造和固定虚拟地址长期追踪，但主动中继（实时转发手机广播）和物理距离欺骗无法由单向广播消除，RSSI 也可能被攻击者控制；请保留 Windows 登录密码，不要把自动解锁当作唯一安全防线。

### 固定测试向量（两端一致）

两端单元测试/回归测试共用以下合成向量，任何一端修改协议必须同步另一端：

- `key = 000102030405060708090A0B0C0D0E0F`（配对码 `0001-0203-0405-0607-0809-0a0b-0c0d-0e0f`，输入时大小写不敏感）
- `KeyId = 918ef2367d1ea6d9`
- `slot 1000 = 55535032000003e85261261cac553d50a9771a91bdeb`
- `slot 1001 = 55535032000003e9be9ba1233f24d244f1c734f6c718`

## 低风险加固（D3，2026-12-22）

- **非导出 Receiver**：`AndroidManifest.xml` 中 `BootReceiver` 设为 `android:exported="false"`，保留原有 5 个受保护广播 action 的 intent-filter 与 `AppReceivers.ALLOWED_ACTIONS` 白名单；系统开机/应用更新/时间时区变化/精确闹钟权限变化广播仍由系统发送（真机送达未验证）。
- **通知隐藏**：前台服务改用新通道 `broadcast_status_v2`（`lockscreenVisibility = VISIBILITY_PRIVATE`），Builder 增加 `setVisibility(VISIBILITY_PRIVATE)`，并在创建后删除旧公开通道 `broadcast_status`；通知标题/正文仍只包含固定状态或蓝牙错误文案，不包含配对码、KeyId、逻辑地址或设备名。
- **敏感剪贴板 helper**：新增 `ui/ClipboardHelper.kt` 的 `copySensitiveText(context, label, text)`，API 33+ 在 `ClipDescription.extras` 设置 `EXTRA_IS_SENSITIVE=true`，低版本保持普通 `setPrimaryClip`；配对码卡片的「复制配对码」按钮仅在用户主动点击时调用该 helper 并 Toast 提示，不写日志/通知；复制后请及时清空系统剪贴板。
- **时间段上限与性能**：规则上限 `MAX_SCHEDULE_RULES = 64`，`SettingsCodec` 编解码截断且非法项不占配额，界面达到上限时禁用「添加」并提示「最多 64 个时间段」且不静默丢弃用户新增；`ScheduleEngine.nextBoundaryMillis` 由逐分钟扫描改为候选边界算法，保持左闭右开、规则并集、跨午夜、全天与 DST 回拨/跳过语义。
- **权限不变**：D3 未新增任何 Android 权限、依赖或备份配置（仅调整 Receiver 导出属性、通知通道和纯逻辑/UI）。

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

应用声明了 `android.hardware.bluetooth_le` 必需特性；不申请网络、位置、相机、存储权限，也没有 `INTERNET` 权限。使用 `USP2` 认证广播不需要 WiFi / 局域网 / 云端账号，手机与电脑不需要处于同一网络；配对码只通过屏幕手动输入/粘贴或用户主动点击复制到电脑端，密钥仅加密保存在本机 Android Keystore + 私有 SharedPreferences，不写入日志、通知或广播明文（除用户主动点击「复制配对码」写入系统剪贴板外不写入剪贴板）；`allowBackup=false` 且备份规则排除全部数据。本次 1.2.0 改动未新增任何 Android 权限、依赖或备份配置。

## 构建与测试

环境：JDK 17+（打包脚本使用 `package.local.json` 中 `javaHome` 指定的 JDK，本机为 `E:\Code\SDK\jdk\corretto-17.0.17`；直接跑 `gradlew.bat` 时使用当前 `JAVA_HOME`，本机为 Corretto 21；本次验证统一设置 `JAVA_HOME` 为 Corretto 17）、Android SDK（`package.local.json` 的 `androidHome`，本机为 `E:\Code\SDK\android`；`local.properties` 只记录 `sdk.dir`）、Gradle 9.7.1 wrapper、AGP 9.4.1、Kotlin 2.4.20（AGP 内置）、compileSdk 37 / targetSdk 36 / minSdk 26。

在 `UnlockPhone` 仓库根目录执行：

```powershell
$env:JAVA_HOME='E:\Code\SDK\jdk\corretto-17.0.17'
$env:ANDROID_HOME='E:\Code\SDK\android'
$env:ANDROID_SDK_ROOT='E:\Code\SDK\android'
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --console=plain
```

- 当前单元测试共 71 个：`AdvertisingPayloadTest` 6、`BroadcastTuningTest` 4、`ScheduleEngineTest` 26（含多规则/跨午夜/全天/DST 下一边界与 64 条规则性能守卫）、`SettingsCodecTest` 6（含 64 条上限截断/非法项不占配额）；`PhoneBeaconProtocolTest` 17（v2 固定向量/验证窗口/配对码解析/时间片刷新/`USPN` 设备名称编解码与 20 字节截断）、`PairingCodeDisplayTest` 5、`BroadcastStatePolicyTest` 7（无密钥不启动、销毁状态优先级等）。
- 单元测试报告：`app\build\reports\tests\testDebugUnitTest\index.html`
- Lint 报告：`app\build\reports\lint-results-debug.html`
- 调试 APK：`app\build\outputs\apk\debug\app-debug.apk`（全部 ABI；如需发布调试包可复制到 `dist/UnlockPhone-1.2.0-debug.apk`）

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
- 签名与产物：使用 build-tools 的 `apksigner verify` 验签；产物为 `dist\UnlockPhone-<versionName>-<abi>.apk`，默认 `dist\UnlockPhone-1.2.0-arm64-v8a.apk`。脚本输出 APK 路径、版本、ABI、大小、SHA256。
- 直接执行 `.\gradlew.bat :app:assembleRelease` 且未设置 `RELEASE_*` 环境变量时，会生成未签名的 `app-release-unsigned.apk`；正式打包请用 `package.ps1`。

`UnlockServer` 侧验证（在 `UnlockServer` 仓库根目录执行）：

```powershell
dotnet run --project tests\UnlockServer.RegressionTests -c Debug
powershell -ExecutionPolicy Bypass -File scripts\build-wpf.ps1 -Configuration Release -WithProvider
powershell -ExecutionPolicy Bypass -File scripts\test-provider-protocol.ps1  # 需管理员权限
```

## 已执行验证（2026-12-23，1.2.0 源码：配对码复制/设备名）

- 1.2.0 源码在 worktree 执行 `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --console=plain --rerun-tasks` 全部成功（exit 0）；7 个测试类共 71 个 JVM 单测全部通过（`PhoneBeaconProtocolTest` 17，新增 `USPN` 设备名长度/编解码/截断断言），`assembleDebug` 成功，`lintDebug` 0 error / 4 条既有 warning。
- 1.2.0 打包：在 worktree 以本地忽略的 `package.local.json` 配置执行 `.\package.ps1 -Clean` 成功，`:app:assembleRelease`、ABI 校验与 `apksigner verify` 通过（v2 签名 true，1 个 signer，`CN=mozhu`）；产物 `dist\UnlockPhone-1.2.0-arm64-v8a.apk`，12,612,018 字节，SHA256 `BF1F0465D3821A4D4BD175FDDBD1D08B6E0714267C96BE84780D4F8F5B9FCB7F`（仅 `arm64-v8a`，包含配对码复制/设备名改动）；真机配对码复制、设备名广播/Windows 列表显示、旧版兼容未验证。

## 已执行验证（2026-12-22，USP2 + D3 改动，历史 1.1.0）

- `UnlockPhone`：在 worktree 根目录以 `JAVA_HOME=E:\Code\SDK\jdk\corretto-17.0.17`、`ANDROID_HOME=E:\Code\SDK\android`、`ANDROID_SDK_ROOT=E:\Code\SDK\android` 执行 `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --console=plain`，`BUILD SUCCESSFUL`（exit 0）；`testDebugUnitTest` 与 `assembleDebug` 命中当前源码缓存（UP-TO-DATE）。另执行 `.\gradlew.bat :app:testDebugUnitTest --rerun-tasks --console=plain`，`BUILD SUCCESSFUL`（26 tasks executed，exit 0），7 个测试类共 70 个 JVM 单元测试全部通过：`AdvertisingPayloadTest` 6、`BroadcastTuningTest` 4、`ScheduleEngineTest` 26、`SettingsCodecTest` 6、`PhoneBeaconProtocolTest` 16、`PairingCodeDisplayTest` 5、`BroadcastStatePolicyTest` 7。
  - `:app:assembleDebug` 成功，调试 APK `app/build/outputs/apk/debug/app-debug.apk` 为 19,252,892 字节，SHA256 `6ABD58EF202A3DBF872F784B82F1D68BC6AAEF23C350F6B16B526DC0553CC36D`（全部 ABI，含当前 USP2 + D3 代码）。
  - `:app:lintDebug` 成功，0 error；4 条既有非阻塞 warning：`OldTargetApi`、2×`NewerVersionAvailable`、`ObsoleteSdkInt`（`mipmap-anydpi-v26` 的 adaptive icon 保留，移动后 AAPT 报 `mipmap/ic_launcher not found`）。
- `package.ps1 -Clean`（2026-12-23 执行，版本 `1.1.0` / versionCode 3）：`:app:testDebugUnitTest`、`:app:assembleRelease`、ABI 校验与 `apksigner verify` 全部成功（v2 签名 true，1 个 signer，`CN=mozhu`）；产物 `dist\UnlockPhone-1.1.0-arm64-v8a.apk`，12,591,802 字节，SHA256 `32849AF7C486C33FBB5942A2990DE53C3E5F1041692A750B5E33BCDE42CACE2E`（仅 `arm64-v8a`，包含 `USP2` + D3 代码）。
- `UnlockServer` 侧（D4 在服务器 worktree 最终验证，非管理员 Medium 会话）：`dotnet run --project tests\UnlockServer.RegressionTests -c Debug` 127/127 `PASS`；`scripts\build-wpf.ps1 -Configuration Release -WithProvider` 构建成功（exit 0，仅既有 `taskschd.dll` MSB3305 警告）；`scripts\package-portable.ps1 -Configuration Release -SkipBuild` 与 `scripts\verify-artifacts.ps1 -Zip dist\UnlockServer-2.4.1.0-portable.zip` 通过（9 项：7 个白名单运行文件 + `使用说明.txt` + `SHA256SUMS.txt`）；`tests\package-artifacts.test.ps1` 12/12、`tests\install-acl.test.ps1` 71/71、`scripts\test-ipc-acl.ps1` 12/12 负向夹具通过（exit 0）；`scripts\verify-install-acl.ps1`、`scripts\verify-ipc-acl.ps1`、`scripts\test-provider-protocol.ps1`、`scripts\collect-unlock-diagnostics.ps1` 在非管理员会话按预期被拒（exit 2/2/1/2）；`scripts\test-windows-service.ps1 -Configuration Release` 因基线已有的 `WindowsServiceSmoke` 反射 `Upsert` 参数个数不匹配而失败（非本次修改引入，smoke 其余场景未验证）。管理员正向 ACL/安装/Provider 运行时、真实远程服务端与 WPF 手工 UI 未验证。

### 历史验证（2026-12-21，仅针对 v1 构建）

以下结果来自旧的 v1（`USP1` 固定虚拟地址）构建，**不能作为当前 `USP2` 构建的验证依据**，仅保留作为历史记录：

- v1 构建曾通过 35 个 JVM 单测（`testDebugUnitTest assembleDebug lintDebug`）、旧版 `package.ps1 -Clean` 签名打包与 36 个 UnlockServer 回归；旧 release 包 `dist\UnlockPhone-1.0.1-arm64-v8a.apk` 为 12,584,358 字节，SHA256 `13611E795FD0749ECDFDAA3816A0AA364317DE7F14C3E5DD42A6DB7D2544E081`，旧调试包 18,746,189 字节，SHA256 `69381434B8F29931A4FD6428DCD6A1FF3082182535279BC8650607D334D1CDD0`。
- v1 构建曾在 Android 12 真机复测省电档 RSSI（-63 ~ -70 dBm，多数 -63 ~ -68 dBm）并在 Android 17 模拟器冒烟验证前台服务、时间段待机、精确闹钟与蓝牙重开；这些结果不覆盖当前 `USP2` 代码路径。

### 未验证（当前 USP2 + D3 构建）

- **配对码 UI / Android Keystore 真机**：Android 真机上的配对码遮罩、点击显示/隐藏、30 秒自动隐藏、离开前台隐藏、「复制配对码」敏感剪贴板标记与 Toast、重新生成二次确认；设备名称「修改名称」进入编辑态、保存/取消退出编辑态且不残留光标/键盘、输入校验与 Toast；`AdvertisingSet.setAdvertisingData/setScanResponseData` 就地刷新时是否保持广播地址稳定及改名后电脑端不累积重复设备；Android Keystore AES-256-GCM 密钥生成/加解密/损坏恢复；界面不显示旧虚拟地址（仅通过单测、编译和 lint，硬件 Keystore 与界面未真机点测）。
- **Windows 真机配对**：扫描列表显示未配对解锁广播设备（USPN 名称、待配对标记，旧版回退默认「解锁广播」）、点击弹出配对码对话框、输入正确配对码验证最近广播载荷成功并提示、错误格式/错误配对码/广播过期/重复配对码提示、设备列表显示手机设置的名称（不是固定 `UnlockPhone-XXXX` 或虚拟地址）、「解锁广播」筛选、移除设备二次确认并删除密钥、密钥库损坏时提示重新配对（仅回归/构建覆盖，WPF 手工操作未执行）。
- **真机 BLE 端到端**：确认 Manufacturer Data 以 `55535032` 开头、22 字节、每 5 秒时间片改变载荷、无 `02:55:4C`；Windows RSSI 更新与自动锁定/解锁与之前功能一致（省电/均衡/灵敏三档待机恢复、蓝牙重开、时间段外停广播、锁屏/息屏/Doze/后台保活/开机恢复）。
- **重放与篡改真机验证**：抓取当前时间片载荷后在 `slot±2` 之后用 BLE 外设/脚本重放，Windows 应忽略；错误密钥或篡改 `tag` 广播应忽略（仅固定向量/单测覆盖，未做真机 BLE 注入）。
- **旧版 v1 APK 兼容验证**：旧版 APK（v1 广播）在默认配置下不触发现场判定/解锁；显式设置 `allowlegacyphonebeacon=1` 时可被识别并产生日志警告，测试后恢复默认（仅解析器回归覆盖，未真机验证）。
- **D3 真机项**：非导出 `BootReceiver` 在真机开机/应用更新/系统时间时区变化/精确闹钟权限变化时是否仍收到广播；锁屏通知使用 `broadcast_status_v2` 私有通道且不公开内容、升级后旧 `broadcast_status` 通道被删除；Android 13+ 剪贴板敏感标记隐藏预览（配对码「复制配对码」入口）；时间段达到 64 条上限时禁用「添加」与提示文案的交互及可访问性（仅 Manifest 合并/编译/单测/lint 覆盖）。
- **主动中继与物理距离**：无法通过功能测试证明安全；单向广播不能防实时中继/RSSI 伪造，文档保留残余风险提示。
- **管理员/其他环境**：真实管理员下 `scripts\verify-ipc-acl.ps1` 正向路径与 `phone-keys.dat` / `phone-keys.entropy` DPAPI/ACL、`scripts\test-provider-protocol.ps1` 运行时协议测试、WPF Release + Provider 实机运行与锁屏 Provider 验证；不同厂商后台保活（MIUI / HyperOS、ColorOS、OriginOS 等）、Doze 下时间段切换、开机恢复、精确闹钟授权页/电池优化，及不同屏幕尺寸/字体/深色模式观感均未验证。

## 已知限制与安全提示

- **残余中继风险**：`USP2` 时间片 HMAC 使被动嗅探得到的载荷只能在约 10 秒窗口内重放，过期后失效，也避免固定虚拟地址长期追踪；但单向 BLE 广播无法防止主动实时中继（攻击者在手机附近接收并立即转发）或物理距离欺骗，RSSI 也可能被攻击者控制。请保留 Windows 登录密码，不要把自动解锁当作唯一安全防线。
- **配对码即密钥**：配对码是 16 字节密钥的 32 位十六进制表示；默认遮罩，显示后 30 秒自动隐藏，离开前台立即隐藏；仅在用户主动点击「复制配对码」时经敏感剪贴板 helper 写入系统剪贴板（Android 13+ 设置 `EXTRA_IS_SENSITIVE`），不写入日志、通知、备份或广播明文。不要拍照或发给他人；确需复制时使用复制按钮并随后及时清空系统剪贴板，在电脑端输入时也不要在截图/聊天中传播。泄露或手机丢失时，可在电脑端移除该设备（同步删除密钥）或在手机端「重新生成」配对码（旧码立即失效，需在所有电脑重新配对）。
- **密钥存储与损坏回退**：Android 端使用 Android Keystore AES-256-GCM 包装密钥，密文存于应用私有 SharedPreferences；Keystore 密钥被清除或数据损坏时无法解密，`ensureKey` 会生成新密钥，旧配对立即失效，需要重新配对（界面提供重试，但不会恢复旧密钥）。Windows 端密钥保存在仅管理员可访问的 DPAPI 文件 `C:\ProgramData\UnlockServer\phone-keys.dat` / `phone-keys.entropy`，文件损坏/不可信时拒绝使用并在界面提示管理员修复后重新配对。
- **时钟同步与重放窗口**：两个 5 秒时间片相邻校验，手机与电脑时钟偏差超过约 5 秒（1 个时间片，边界处略有差异）会导致 Windows 忽略广播；两端请开启自动时间同步。时间片边界后 50ms 再刷新载荷以避免竞争；较短的重放窗口（最多约 10 秒）不等同于防中继。
- **多设备/多电脑**：同一台手机可对多台电脑复用同一配对码（同一密钥），每台电脑各自保存配对密钥；同一台电脑对同一配对码重复配对会提示已存在，不会覆盖原密钥。电脑端可配对多台手机，每台手机使用独立密钥/配对码。
- **逻辑地址不是蓝牙 MAC**：配对后 Windows 使用 `phone:<KeyId>` 逻辑地址和手机设置的设备名称（旧版手机无 `USPN` 时回退默认「解锁广播」）；该地址不能建立连接，不要勾选「保持连接」。手机端不再显示/复制虚拟地址；旧版 `02:55:4C` 虚拟地址及 `UnlockPhone-XXXX` 名称仅在显式开启 legacy 兼容时由 Windows 临时识别，默认禁用。Windows 的 DeviceWatcher 可能把同一台手机另列为一条随机地址的未命名/真实名称设备；未配对/未知密钥的合法 `USP2` 会以手机名称和「待配对」标记置顶显示供点击配对（不参与在场判定），Windows 端对同名未配对候选只保留最新一条并让旧地址/旧名称在短超时（约 10 秒）后自动消失；已配对手机改名会通过 `PhoneNameChanged` 同步更新电脑端绑定设备名称。日常判断请认准配对后的名称与「解锁广播」徽标。
- **旧版 v1 与打包**：旧版 `USP1` 广播默认被拒绝；仅管理员可在电脑端 `unlockserver.ini` 的 `[setting]` 下设置 `allowlegacyphonebeacon=1` 临时兼容（不推荐，未认证可被伪造/重放，完成后应改回 `0`）。1.2.0（versionCode 4）已执行 `.\package.ps1 -Clean` 重新打包并验签，产物 `dist\UnlockPhone-1.2.0-arm64-v8a.apk`，12,612,018 字节，SHA256 `BF1F0465D3821A4D4BD175FDDBD1D08B6E0714267C96BE84780D4F8F5B9FCB7F`（仅 `arm64-v8a`，包含本次配对码复制/设备名改动）；旧 `dist\UnlockPhone-1.1.0-arm64-v8a.apk` 为上一轮产物。`package.local.json` 含签名口令，已忽略，切勿提交或分享；一旦泄露，他人可用同一证书签名，需要更换密钥并重新签名发布。
- 未启用代码混淆（`isMinifyEnabled = false`）：低风险，暂不启用（当前无硬编码秘密；后续启用需补 Compose/Keep 规则并回归）。release 签名使用 v2 方案（minSdk 26，无需 v1）。debug APK 为 debug 签名、含全部 ABI，仅适合模拟器/测试；正式分发请使用重新打包并验签的 release APK。
- **签名密钥与打包脚本暂缓项（个人使用阶段接受）**：当前 release 签名密钥强度、keystore 放置/云同步位置与跨项目复用证书暂缓提升；正式分发前必须更换高强度随机口令、使用独立密钥库并移出云同步。`package.ps1` 输出本机 keystore 路径/别名与 `.gitignore` 的无扩展名密钥库模式随签名密钥决定一起暂缓；无扩展名密钥库在决定前不得放入仓库。
- **远程解锁 v2 服务端依赖**：客户端已支持并文档化协议 v2，但 `UnlockServer` 默认 `protocolmode=legacy` 兼容未升级的外部远程服务端；服务端升级与联调不在本仓库范围、未验证，`legacy` 模式存在响应重放/伪造残余限制，详见 `UnlockServer` 仓库的 `UnlockServer/docs/remote-unlock-protocol-v2.md`。
- 应用不申请网络/WiFi/位置/相机/存储权限，不需要与电脑同一局域网；配对码只通过屏幕带外输入。`allowBackup=false` 且备份规则排除全部数据。
- 系统在深度休眠（Doze）下对 `setExactAndAllowWhileIdle` 有频率配额；若配置了间隔只有几分钟的密集时间段，连续切换可能被系统延后。
- 选中「未授予精确闹钟权限」的待机降级时，通知会常驻且耗电略高于退出服务（蓝牙广播仍然按时段关闭）；服务被系统清理后，非精确闹钟无法从后台重新拉起广播，需重新打开应用。

## 目录结构

```
UnlockPhone/
├─ app/src/main/java/com/liaocl/unlockphone/
│  ├─ core/       模型、USP2 协议/配对密钥库、旧版 v1 载荷兼容定义、时间段引擎、设置持久化、同步策略
│  ├─ service/    广播器、前台服务、闹钟、接收器、权限工具、协调器
│  ├─ ui/         Compose 主题、界面（含配对码卡片）、时间段弹窗、格式化
│  ├─ MainActivity.kt / UnlockPhoneApp.kt
│  └─ ...
├─ app/src/test/  JVM 单元测试（71 个）
├─ docs/superpowers/  设计、计划、ledger（本地工作流产物，已忽略，不提交）
├─ dist/          本地发布/调试 APK 输出（已忽略；本次 v2/D3 改动未重新生成 release 包）
├─ package.ps1    签名 release 打包脚本（默认 arm64-v8a）
├─ package.local.json.example  打包配置模板（占位符）
├─ package.local.json          本地真实打包配置（忽略，不入库）
├─ AGENTS.md      项目约定、打包 / 签名 / 测试规则
└─ README.md
```

## 安全风险记录

| 项 | 内容 |
|---|---|
| 等级 | 中（残余：主动中继/物理距离） |
| 风险点 | BLE 广播为单向在场信号；`USP2` 时间片 HMAC 可抗被动嗅探后的长期重放/伪造/固定 ID 追踪，但无法防实时中继；`BluetoothService.AdvWatcher_Received` 与 `PhoneBeaconAdvertisementResolver` 解析外部 Manufacturer Data |
| 攻击路径 | 附近攻击者在有效时间片内实时转发手机广播（或抓取后在约 10 秒窗口内重放）；向扫描器发送畸形 Manufacturer Data 尝试解析异常；旧版 v1 未认证广播被伪造 |
| 影响 | 成功中继/窗口内重放可使电脑误判手机在附近并触发自动解锁/阻止锁屏；RSSI 可被攻击者控制；解析异常可能影响扫描 |
| 缓解 | `USP2` 使用已配对 16 字节密钥的 HMAC-SHA256 时间片认证，只接受当前 `[-1,+1]` 时间片；未知密钥/错误 tag/篡改/超窗/畸形载荷一律忽略且不降级 v1；旧 `USP1` 默认拒绝（`AllowLegacyPhoneBeacon=false`）；解析器严格校验 Company ID/长度/魔数；密钥分别保存在 Android Keystore（AES-GCM）与 Windows 管理员独占 DPAPI 密钥库；配对码仅在手机界面按需短暂显示、不落盘明文、无网络权限；README 与界面提示保留 Windows 密码 |
| 结论 | 残余的实时中继/物理距离风险由用户知悉后自用，不能把自动解锁当作唯一安全防线；如需证明物理距离需额外距离界定/双向挑战方案（未包含在本次范围） |
