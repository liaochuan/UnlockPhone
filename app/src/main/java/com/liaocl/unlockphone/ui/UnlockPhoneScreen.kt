@file:OptIn(ExperimentalMaterial3Api::class)

package com.liaocl.unlockphone.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.liaocl.unlockphone.R
import com.liaocl.unlockphone.core.AppSettings
import com.liaocl.unlockphone.core.BeaconKeyStore
import com.liaocl.unlockphone.core.BroadcastMode
import com.liaocl.unlockphone.core.MAX_SCHEDULE_RULES
import com.liaocl.unlockphone.core.PhoneBeaconProtocol
import com.liaocl.unlockphone.core.PowerMode
import com.liaocl.unlockphone.core.ScheduleEngine
import com.liaocl.unlockphone.core.ScheduleRule
import com.liaocl.unlockphone.core.SettingsStore
import com.liaocl.unlockphone.service.AlarmScheduler
import com.liaocl.unlockphone.service.AppPermissions
import com.liaocl.unlockphone.service.BroadcastCoordinator
import com.liaocl.unlockphone.service.BroadcastRuntime
import com.liaocl.unlockphone.service.RuntimeStatus
import kotlinx.coroutines.delay

private const val PAIRING_CODE_VISIBLE_MILLIS = 30_000L

private enum class StatusTone { ACTIVE, IDLE, WAITING, ERROR }

private data class UiStatus(
    val title: String,
    val detail: String,
    val tone: StatusTone,
)

@Composable
fun UnlockPhoneScreen() {
    val context = LocalContext.current
    val settings by SettingsStore.settings.collectAsStateWithLifecycle()
    val runtime by BroadcastRuntime.status.collectAsStateWithLifecycle()
    val pairingCodeClipLabel = stringResource(R.string.pairing_code_title)

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(5_000)
        }
    }

    var refreshKey by remember { mutableIntStateOf(0) }
    var pendingEnable by remember { mutableStateOf(false) }
    var permissionMessage by remember { mutableStateOf<String?>(null) }
    var showPairingCode by remember { mutableStateOf(false) }
    var confirmRegeneratePairing by remember { mutableStateOf(false) }
    var pairingKey by remember { mutableStateOf<ByteArray?>(null) }
    var pairingKeyFailed by remember { mutableStateOf(false) }
    var pairingLoadAttempt by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current

    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        refreshKey++
        val granted = AppPermissions.hasBluetoothPermissions(context)
        if (granted) {
            permissionMessage = null
            if (pendingEnable || SettingsStore.current().enabled) {
                BroadcastCoordinator.updateSettings(context) { it.copy(enabled = true) }
            }
        } else if (pendingEnable) {
            permissionMessage = "未授予蓝牙权限，无法开启广播"
        }
        pendingEnable = false
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        refreshKey++
    }

    val requestBluetoothPermissions: (Boolean) -> Unit = { enableAfterGrant ->
        pendingEnable = enableAfterGrant
        permissionMessage = null
        btPermissionLauncher.launch(AppPermissions.runtimeRequestPermissions())
    }
    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(pairingLoadAttempt) {
        try {
            pairingKey = BeaconKeyStore.ensureKey(context)
            pairingKeyFailed = false
        } catch (e: Exception) {
            pairingKey = null
            pairingKeyFailed = true
        }
        // 首次启动/重试时确保密钥后立即同步：即使 ON_RESUME 的 sync 早于 ensureKey 完成，
        // 也能让已启用但缺 key 的旧版升级/恢复场景自动启动广播。
        BroadcastCoordinator.sync(context)
    }
    LaunchedEffect(showPairingCode) {
        if (showPairingCode) {
            delay(PAIRING_CODE_VISIBLE_MILLIS)
            showPairingCode = false
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshKey++
                // 从设置页返回或进程被回收后回到前台时，按当前设置恢复运行状态。
                BroadcastCoordinator.sync(context)
            }
            if (event == Lifecycle.Event.ON_STOP) {
                // 离开前台时立即隐藏配对码，避免出现在最近任务预览中。
                showPairingCode = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 应用在前台时用快捷设置开关蓝牙，立即刷新状态（onResume 不会触发）。
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == BluetoothAdapter.ACTION_STATE_CHANGED) refreshKey++
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    val btGranted = remember(refreshKey) { AppPermissions.hasBluetoothPermissions(context) }
    val btEnabled = btGranted && AppPermissions.isBluetoothEnabled(context)
    val exactAlarmGranted = remember(refreshKey) { AlarmScheduler.canScheduleExact(context) }
    val batteryUnrestricted = remember(refreshKey) { AppPermissions.isIgnoringBatteryOptimizations(context) }
    val notificationsGranted = remember(refreshKey) { AppPermissions.hasNotificationPermission(context) }

    val activeNow = ScheduleEngine.isActiveNow(settings, now)
    val nextBoundary = if (settings.enabled) ScheduleEngine.nextBoundaryMillis(settings, now) else null
    val status = buildUiStatus(settings, runtime, btGranted, btEnabled, activeNow, nextBoundary, now)

    var showRuleDialog by remember { mutableStateOf(false) }
    var dialogRule by remember { mutableStateOf<ScheduleRule?>(null) }
    var deleteCandidate by remember { mutableStateOf<ScheduleRule?>(null) }

    val retryLoadPairingKey: () -> Unit = {
        showPairingCode = false
        pairingLoadAttempt++
    }
    val regeneratePairingKey: () -> Unit = {
        confirmRegeneratePairing = false
        showPairingCode = false
        try {
            BeaconKeyStore.clear(context)
            pairingKey = BeaconKeyStore.ensureKey(context)
            pairingKeyFailed = false
            Toast.makeText(context, R.string.pairing_code_regenerated, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            pairingKey = null
            pairingKeyFailed = true
            Toast.makeText(context, R.string.pairing_code_regenerate_failed, Toast.LENGTH_SHORT).show()
        }
        // 密钥已更换（或已清除但新密钥生成失败）：立即同步服务，用新密钥重启广播或进入未配对状态。
        BroadcastCoordinator.sync(context)
    }
    val onEnabledChange: (Boolean) -> Unit = { enable ->
        when {
            !enable -> {
                pendingEnable = false
                permissionMessage = null
                BroadcastCoordinator.updateSettings(context) { it.copy(enabled = false) }
            }
            !AppPermissions.hasBluetoothPermissions(context) -> requestBluetoothPermissions(true)
            else -> {
                permissionMessage = null
                BroadcastCoordinator.updateSettings(context) { it.copy(enabled = true) }
                if (!AppPermissions.hasNotificationPermission(context)) requestNotificationPermission()
            }
        }
    }
    val openExactAlarmSettings: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val packageUri = "package:${context.packageName}".toUri()
            runCatching {
                context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri))
            }.onFailure { openAppDetails(context, packageUri) }
        }
    }
    val openAppDetailsSettings: () -> Unit = {
        openAppDetails(context, "package:${context.packageName}".toUri())
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "解锁广播",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "UnlockPhone · BLE 在场信号",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                StatusCard(status = status)
            }

            item {
                PairingCodeCard(
                    pairingKey = pairingKey,
                    loadFailed = pairingKeyFailed,
                    showCode = showPairingCode,
                    deviceName = settings.deviceName,
                    onToggleShow = { showPairingCode = !showPairingCode },
                    onCopyCode = {
                        val key = pairingKey
                        if (key != null) {
                            copySensitiveText(
                                context,
                                pairingCodeClipLabel,
                                PhoneBeaconProtocol.formatPairingCode(key),
                            )
                            Toast.makeText(context, R.string.pairing_code_copied, Toast.LENGTH_SHORT).show()
                        }
                    },
                    onDeviceNameSave = { rawName ->
                        BroadcastCoordinator.updateSettings(context) { current ->
                            current.copy(deviceName = PhoneBeaconProtocol.normalizeDeviceName(rawName))
                        }
                        Toast.makeText(context, R.string.device_name_saved, Toast.LENGTH_SHORT).show()
                    },
                    onRetry = retryLoadPairingKey,
                    onRegenerate = {
                        showPairingCode = false
                        confirmRegeneratePairing = true
                    },
                )
            }

            if (!btGranted || permissionMessage != null) {
                item {
                    AdviceCard(
                        title = "需要蓝牙权限",
                        text = permissionMessage
                            ?: "Android 12 及以上需要「附近设备」权限才能发送 BLE 广播。",
                        actionLabel = "授予权限",
                        onAction = { requestBluetoothPermissions(settings.enabled) },
                        error = permissionMessage != null,
                    )
                }
            }

            item {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "启用解锁广播",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                if (settings.enabled) "已启用：按下方模式和时段运行" else "关闭时不广播，也不保留前台服务",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = settings.enabled, onCheckedChange = onEnabledChange)
                    }
                }
            }

            item {
                ModeCard(
                    settings = settings,
                    onModeChange = { mode ->
                        BroadcastCoordinator.updateSettings(context) { it.copy(mode = mode) }
                    },
                )
            }

            if (settings.mode == BroadcastMode.SCHEDULED) {
                item {
                    ScheduleSection(
                        settings = settings,
                        nextBoundary = nextBoundary,
                        now = now,
                        onAdd = {
                            if (settings.rules.size >= MAX_SCHEDULE_RULES) {
                                Toast.makeText(context, R.string.schedule_rule_limit, Toast.LENGTH_SHORT).show()
                            } else {
                                dialogRule = null
                                showRuleDialog = true
                            }
                        },
                        onEdit = { rule ->
                            dialogRule = rule
                            showRuleDialog = true
                        },
                        onDelete = { rule -> deleteCandidate = rule },
                        onToggle = { rule, enabled ->
                            BroadcastCoordinator.updateSettings(context) { current ->
                                current.copy(
                                    rules = current.rules.map {
                                        if (it.id == rule.id) it.copy(enabled = enabled) else it
                                    },
                                )
                            }
                        },
                    )
                }
            }

            item {
                PowerCard(
                    settings = settings,
                    onPowerChange = { mode ->
                        BroadcastCoordinator.updateSettings(context) { it.copy(powerMode = mode) }
                    },
                )
            }

            if (settings.enabled && settings.mode == BroadcastMode.SCHEDULED && !exactAlarmGranted) {
                item {
                    AdviceCard(
                        title = "时间段切换可能不准时",
                        text = "系统未授予「闹钟和提醒」权限。时段外会保持前台服务待机（不广播）并由看门狗切换；若服务被系统清理，可能无法在后台重新启动，直到再次打开应用。建议授予权限。",
                        actionLabel = "授予「闹钟和提醒」权限",
                        onAction = openExactAlarmSettings,
                    )
                }
            }

            if (settings.enabled && !batteryUnrestricted) {
                item {
                    AdviceCard(
                        title = "建议关闭电池优化",
                        text = "部分手机会在后台清理前台服务。请在应用详情 → 电池中选择「不受限制」，并在多任务中锁定本应用。",
                        actionLabel = "打开应用详情",
                        onAction = openAppDetailsSettings,
                    )
                }
            }

            if (settings.enabled && !notificationsGranted) {
                item {
                    AdviceCard(
                        title = "未授予通知权限",
                        text = "广播仍会运行，但状态栏不会显示常驻通知，也不容易发现服务被系统停止。",
                        actionLabel = "授权通知",
                        onAction = requestNotificationPermission,
                    )
                }
            }

            item { UsageGuideCard() }

            item {
                Text(
                    "所有设置只保存在本机；应用不联网、不扫描其他蓝牙设备。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
        }
    }

    if (showRuleDialog) {
        val editing = dialogRule
        ScheduleRuleDialog(
            rule = editing,
            onDismiss = { showRuleDialog = false },
            onSave = { saved ->
                val editingId = editing?.id
                if (editingId == null && SettingsStore.current().rules.size >= MAX_SCHEDULE_RULES) {
                    // 不静默丢弃用户新建：保留弹窗并提示已达到上限。
                    Toast.makeText(context, R.string.schedule_rule_limit, Toast.LENGTH_SHORT).show()
                } else {
                    BroadcastCoordinator.updateSettings(context) { current ->
                        if (editingId == null) {
                            val newId = (current.rules.maxOfOrNull { it.id } ?: 0L) + 1L
                            current.copy(rules = current.rules + saved.copy(id = newId))
                        } else {
                            current.copy(
                                rules = current.rules.map {
                                    if (it.id == editingId) saved.copy(id = editingId) else it
                                },
                            )
                        }
                    }
                    showRuleDialog = false
                }
            },
        )
    }

    val deleting = deleteCandidate
    if (deleting != null) {
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("删除时间段") },
            text = {
                Text("确定删除「${formatRuleDays(deleting)} ${formatRuleTime(deleting)}」吗？")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        BroadcastCoordinator.updateSettings(context) { current ->
                            current.copy(rules = current.rules.filterNot { it.id == deleting.id })
                        }
                        deleteCandidate = null
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text("取消") }
            },
        )
    }

    if (confirmRegeneratePairing) {
        AlertDialog(
            onDismissRequest = { confirmRegeneratePairing = false },
            title = { Text(stringResource(R.string.pairing_code_regenerate_title)) },
            text = { Text(stringResource(R.string.pairing_code_regenerate_message)) },
            confirmButton = {
                TextButton(onClick = regeneratePairingKey) {
                    Text(
                        stringResource(R.string.pairing_code_regenerate_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRegeneratePairing = false }) {
                    Text(stringResource(R.string.pairing_code_regenerate_cancel))
                }
            },
        )
    }
}

private fun buildUiStatus(
    settings: AppSettings,
    runtime: RuntimeStatus,
    btGranted: Boolean,
    btEnabled: Boolean,
    activeNow: Boolean,
    nextBoundary: Long?,
    now: Long,
): UiStatus {
    if (!settings.enabled) {
        return UiStatus("广播已关闭", "打开总开关后开始广播；期间不保留前台服务。", StatusTone.IDLE)
    }
    if (!btGranted) {
        return UiStatus("缺少蓝牙权限", "需要「附近设备」权限才能发送 BLE 广播。", StatusTone.ERROR)
    }
    if (!btEnabled) {
        return UiStatus("蓝牙未开启", "打开手机蓝牙后会自动开始 / 恢复广播。", StatusTone.WAITING)
    }
    if (settings.mode == BroadcastMode.SCHEDULED) {
        if (!ScheduleEngine.hasEnabledRule(settings.rules)) {
            return UiStatus("未配置广播时段", "添加并启用至少一个时间段后才会广播。", StatusTone.WAITING)
        }
        if (!activeNow) {
            val detail = nextBoundary?.let { "下次 ${formatBoundary(it, now)} 开始广播" } ?: "当前没有可用的广播时段"
            return UiStatus("当前不在广播时段", detail, StatusTone.WAITING)
        }
    }
    if (runtime.advertising) {
        val detail = when (settings.mode) {
            BroadcastMode.ALWAYS -> "全天广播 · ${powerModeTitle(settings.powerMode)}"
            BroadcastMode.SCHEDULED -> nextBoundary?.let {
                "当前时间段内 · 下次 ${formatBoundary(it, now)} 切换"
            } ?: "当前时间段内"
        }
        return UiStatus("正在广播", detail, StatusTone.ACTIVE)
    }
    runtime.lastError?.let { error ->
        return UiStatus("广播未启动", error, StatusTone.ERROR)
    }
    return UiStatus("正在启动广播…", "前台服务正在准备广播。", StatusTone.WAITING)
}

@Composable
private fun StatusCard(status: UiStatus) {
    val toneColor = when (status.tone) {
        StatusTone.ACTIVE -> if (isSystemInDarkTheme()) Color(0xFF22C55E) else Color(0xFF15803D)
        StatusTone.WAITING -> if (isSystemInDarkTheme()) Color(0xFFFBBF24) else Color(0xFFB45309)
        StatusTone.ERROR -> MaterialTheme.colorScheme.error
        StatusTone.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val contentColor = MaterialTheme.colorScheme.onPrimaryContainer

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(11.dp).clip(CircleShape).background(toneColor))
                Spacer(Modifier.width(9.dp))
                Text(
                    status.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                status.detail,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor.copy(alpha = 0.82f),
            )
        }
    }
}

@Composable
private fun SectionCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            content = content,
        )
    }
}

@Composable
private fun PairingCodeCard(
    pairingKey: ByteArray?,
    loadFailed: Boolean,
    showCode: Boolean,
    deviceName: String,
    onToggleShow: () -> Unit,
    onCopyCode: () -> Unit,
    onDeviceNameSave: (String) -> Unit,
    onRetry: () -> Unit,
    onRegenerate: () -> Unit,
) {
    SectionCard {
        Text(
            stringResource(R.string.pairing_code_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            stringResource(R.string.pairing_code_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        var editingName by remember { mutableStateOf(false) }
        var nameInput by remember { mutableStateOf(deviceName) }
        LaunchedEffect(deviceName) {
            if (!editingName) nameInput = deviceName
        }
        if (!editingName) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.device_name_title),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        deviceName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                TextButton(
                    onClick = {
                        nameInput = deviceName
                        editingName = true
                    },
                ) {
                    Text(stringResource(R.string.device_name_edit))
                }
            }
            Spacer(Modifier.height(10.dp))
        } else {
            val nameValid = PhoneBeaconProtocol.isValidDeviceName(nameInput)
            val normalizedInput = PhoneBeaconProtocol.normalizeDeviceName(nameInput)
            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                focusRequester.requestFocus()
            }
            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                label = { Text(stringResource(R.string.device_name_title)) },
                supportingText = {
                    Text(
                        if (nameValid) {
                            stringResource(
                                R.string.device_name_hint,
                            ) + " · " + PhoneBeaconProtocol.deviceNameByteCount(nameInput) + "/" +
                                PhoneBeaconProtocol.DEVICE_NAME_MAX_BYTES
                        } else {
                            stringResource(R.string.device_name_invalid)
                        },
                    )
                },
                isError = !nameValid,
                singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    onClick = {
                        val normalized = PhoneBeaconProtocol.normalizeDeviceName(nameInput)
                        onDeviceNameSave(normalized)
                        nameInput = normalized
                        editingName = false
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    },
                    enabled = nameValid && normalizedInput != deviceName,
                ) {
                    Text(stringResource(R.string.device_name_save))
                }
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = {
                        nameInput = deviceName
                        editingName = false
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    },
                ) {
                    Text(stringResource(R.string.device_name_cancel))
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        when {
            pairingKey == null && loadFailed -> {
                Text(
                    stringResource(R.string.pairing_code_load_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(onClick = onRetry) {
                    Text(stringResource(R.string.pairing_code_retry))
                }
            }
            pairingKey == null -> {
                Text(
                    stringResource(R.string.pairing_code_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> {
                val display = if (showCode) {
                    PhoneBeaconProtocol.formatPairingCode(pairingKey)
                } else {
                    stringResource(R.string.pairing_code_masked)
                }
                Text(
                    display,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.pairing_code_secret_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(onClick = onToggleShow) {
                        Text(
                            stringResource(
                                if (showCode) R.string.pairing_code_hide else R.string.pairing_code_show,
                            ),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(onClick = onCopyCode) {
                        Text(stringResource(R.string.pairing_code_copy))
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = onRegenerate) {
                        Text(
                            stringResource(R.string.pairing_code_regenerate),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeCard(
    settings: AppSettings,
    onModeChange: (BroadcastMode) -> Unit,
) {
    SectionCard {
        Text(
            "广播模式",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        val modes = BroadcastMode.entries
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            modes.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = settings.mode == mode,
                    onClick = { onModeChange(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                ) {
                    Text(if (mode == BroadcastMode.ALWAYS) "全天广播" else "按时间段")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (settings.mode == BroadcastMode.ALWAYS) {
                "只要总开关打开就持续广播，适合桌面常驻或随时需要解锁的场景。"
            } else {
                "仅在下方启用的时间段内广播。其余时间停止 BLE 广播；授予「闹钟和提醒」权限后还会退出前台服务，只保留切换闹钟。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ScheduleSection(
    settings: AppSettings,
    nextBoundary: Long?,
    now: Long,
    onAdd: () -> Unit,
    onEdit: (ScheduleRule) -> Unit,
    onDelete: (ScheduleRule) -> Unit,
    onToggle: (ScheduleRule, Boolean) -> Unit,
) {
    val enabledCount = settings.rules.count { it.enabled }
    val atRuleLimit = settings.rules.size >= MAX_SCHEDULE_RULES
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "广播时间段",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (settings.rules.isEmpty()) "还没有时间段" else "共 ${settings.rules.size} 条，启用 $enabledCount 条",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalButton(onClick = onAdd, enabled = !atRuleLimit) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(2.dp))
                Text("添加")
            }
        }

        if (atRuleLimit) {
            Text(
                stringResource(R.string.schedule_rule_limit),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        if (settings.rules.isEmpty()) {
            Text(
                "点击「添加」创建时间段。例如工作日 08:00–18:00，或周五 22:00–次日 07:00。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        } else {
            Spacer(Modifier.height(6.dp))
            settings.rules.forEachIndexed { index, rule ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
                RuleRow(
                    rule = rule,
                    onToggle = { enabled -> onToggle(rule, enabled) },
                    onEdit = { onEdit(rule) },
                    onDelete = { onDelete(rule) },
                )
            }
        }

        if (settings.enabled && enabledCount == 0) {
            Text(
                "没有任何启用的时间段，因此当前不会广播。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 10.dp),
            )
        } else if (nextBoundary != null) {
            val active = ScheduleEngine.isActiveNow(settings, now)
            Text(
                "下一次切换：${formatBoundary(nextBoundary, now)}（${if (active) "停止广播" else "开始广播"}）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun RuleRow(
    rule: ScheduleRule,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Switch(checked = rule.enabled, onCheckedChange = onToggle)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                formatRuleDays(rule),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                formatRuleTime(rule),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onEdit) {
            Icon(Icons.Filled.Edit, contentDescription = "编辑时间段", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Filled.Delete, contentDescription = "删除时间段", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PowerCard(
    settings: AppSettings,
    onPowerChange: (PowerMode) -> Unit,
) {
    SectionCard {
        Text(
            "广播功耗",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            "广播越频繁，解锁响应越灵敏，耗电也越多；三档发射功率相同，仅广播频率不同。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        PowerMode.entries.forEach { mode ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .selectable(
                        selected = settings.powerMode == mode,
                        role = Role.RadioButton,
                        onClick = { onPowerChange(mode) },
                    )
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = settings.powerMode == mode,
                    onClick = null,
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        powerModeTitle(mode),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        powerModeSummary(mode),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "三档发射功率保持最高，尽量提高通过电脑端 RSSI 阈值的稳定性；省电档约 1 秒一次，最省电，觉得解锁反应偏慢时再切到均衡。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AdviceCard(
    title: String,
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    error: Boolean = false,
) {
    val dark = isSystemInDarkTheme()
    val containerColor = when {
        error -> MaterialTheme.colorScheme.errorContainer
        dark -> Color(0xFF33270F)
        else -> Color(0xFFFFF8E8)
    }
    val contentColor = when {
        error -> MaterialTheme.colorScheme.onErrorContainer
        dark -> Color(0xFFFDE68A)
        else -> Color(0xFF713F12)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (error) Icons.Filled.Warning else Icons.Filled.Info,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = contentColor)
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)) {
                    Text(actionLabel, color = contentColor, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun UsageGuideCard() {
    SectionCard {
        Text(
            "配合 UnlockServer 使用",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        GuideStep(
            number = "1",
            text = "电脑端运行包含 UnlockPhone 支持的 UnlockServer，在「设备」页选择「配对解锁广播」，输入本机显示的配对码（只需一次）。",
        )
        GuideStep(
            number = "2",
            text = "配对成功后绑定该手机设备；不要勾选「保持连接」。",
        )
        GuideStep(
            number = "3",
            text = "保持手机蓝牙开启，并允许本应用后台运行。离开广播范围超过 UnlockServer 的在场窗口后，电脑会自动锁定。",
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "安全提示：配对码就是密钥，不要拍照、复制或发给他人；重新生成配对码后，旧配对码立即失效，需要在电脑端重新配对。请保留 Windows 登录密码，不要把自动解锁当作唯一安全防线。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GuideStep(number: String, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                number,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun openAppDetails(context: Context, packageUri: Uri) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
    }.onFailure {
        Toast.makeText(context, "无法打开系统设置", Toast.LENGTH_SHORT).show()
    }
}
