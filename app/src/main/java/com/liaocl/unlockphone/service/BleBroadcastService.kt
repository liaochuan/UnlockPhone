package com.liaocl.unlockphone.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.liaocl.unlockphone.MainActivity
import com.liaocl.unlockphone.R
import com.liaocl.unlockphone.core.AppSettings
import com.liaocl.unlockphone.core.BeaconKeyStore
import com.liaocl.unlockphone.core.BroadcastMode
import com.liaocl.unlockphone.core.BroadcastWakeLockCoordinator
import com.liaocl.unlockphone.core.PhoneBeaconProtocol
import com.liaocl.unlockphone.core.PowerMode
import com.liaocl.unlockphone.core.ScheduleEngine
import com.liaocl.unlockphone.core.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 唯一持有 BLE 广播的前台服务（connectedDevice 类型）。
 *
 * - 只在“已启用 + 已配对（有密钥） + 有权限 + 当前处于广播时段”时保持运行；
 * - 时段外、用户关闭或权限被撤销时停止广播并 stopSelf，由闹钟在下一个边界唤醒；
 * - 每 5 秒时间片切换时刷新 USP2 载荷，每 10 秒看门狗校准一次：
 *   蓝牙打开后自动开始，广播意外停止或漏刷新后自动补启。
 */
class BleBroadcastService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var advertiser: PhoneAdvertiser
    private var tickerJob: Job? = null
    private var slotJob: Job? = null
    private var activeSlot: Long? = null
    private var activePowerMode: PowerMode? = null
    private var bluetoothReceiver: BroadcastReceiver? = null
    private var lastError: String? = null
    private var lastStartAttemptElapsed = 0L
    private var lastNotificationText: String? = null
    private var destroyed = false
    private var broadcastWakeLock: PowerManager.WakeLock? = null
    private val wakeLockCoordinator = BroadcastWakeLockCoordinator(
        acquire = ::acquireBroadcastWakeLock,
        release = ::releaseBroadcastWakeLock,
    )

    override fun onCreate() {
        super.onCreate()
        SettingsStore.init(this)
        // 密钥通常已由界面确保存在；服务创建时也尽力补建。广播前只用 loadOrNull，失败则关闭广播不回退 v1。
        runCatching { BeaconKeyStore.ensureKey(applicationContext) }
        createNotificationChannel()

        advertiser = PhoneAdvertiser(
            context = this,
            onAdvertisingChanged = ::handleAdvertisingChanged,
            onError = { message -> handleAdvertiserError(message) },
        )

        bluetoothReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
                if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_ON) {
                    lastStartAttemptElapsed = 0L
                }
                scope.launch { reconcile() }
            }
        }
        registerReceiver(
            bluetoothReceiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
        )

        tickerJob = scope.launch {
            while (isActive) {
                delay(TICK_INTERVAL_MS)
                reconcile()
            }
        }
    }

    @SuppressLint("InlinedApi") // ServiceCompat 会在旧系统忽略 API 29+ 才有的前台服务类型常量。
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification("正在准备广播…"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
            lastNotificationText = "正在准备广播…"
        } catch (e: Exception) {
            // 权限被撤销或系统拒绝前台服务时，不能继续留在后台。
            lastError = "无法启动前台服务：${e.javaClass.simpleName}"
            BroadcastRuntime.update {
                it.copy(serviceRunning = false, advertising = false, message = "启动失败", lastError = lastError)
            }
            stopSelf()
            return START_NOT_STICKY
        }

        BroadcastRuntime.update { it.copy(serviceRunning = true, lastError = null) }
        reconcile()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        destroyed = true
        cancelSlotRefresh()
        syncWakeLock(false)
        runCatching { advertiser.stop() }
        tickerJob?.cancel()
        bluetoothReceiver?.let { receiver -> runCatching { unregisterReceiver(receiver) } }
        bluetoothReceiver = null
        scope.cancel()
        // Coordinator 可能已写入“未配对/已关闭/不在时段”等终态；保留它，避免异步 onDestroy 覆盖错误状态。
        BroadcastRuntime.setStatus(
            BroadcastRuntime.resolveOnDestroy(BroadcastRuntime.status.value, lastError),
        )
        super.onDestroy()
    }

    /** 所有调用都在主线程（ticker、slot 刷新、广播回调、蓝牙状态广播）顺序执行。 */
    private fun reconcile() {
        if (destroyed) return
        val settings = SettingsStore.current()

        if (!settings.enabled || !AppPermissions.hasBluetoothPermissions(this)) {
            stopAdvertising()
            stopSelf()
            return
        }
        if (!ScheduleEngine.isActiveNow(settings)) {
            stopAdvertising()
            // 没有精确闹钟权限时，时段外保持前台服务待机（完全不广播），
            // 由服务内定时校准和（可能延迟的）非精确闹钟负责开始 / 停止。
            if (shouldWaitOutsideWindow(settings)) {
                lastError = null
                updateNotification("等待广播时段（未授予闹钟权限，前台服务待机，不广播）")
                BroadcastRuntime.update {
                    it.copy(serviceRunning = true, advertising = false, message = "等待广播时段", lastError = null)
                }
            } else {
                stopSelf()
            }
            return
        }

        if (!AppPermissions.isBluetoothEnabled(this)) {
            stopAdvertising()
            lastError = null
            updateNotification("蓝牙未开启，等待蓝牙打开")
            BroadcastRuntime.update {
                it.copy(serviceRunning = true, advertising = false, message = "等待蓝牙打开", lastError = null)
            }
            return
        }

        val key = BeaconKeyStore.loadOrNull(this)
        if (key == null) {
            // 失败关闭：没有配对密钥时绝不回退到 v1 广播。
            stopAdvertising()
            lastStartAttemptElapsed = 0L
            lastError = KEY_MISSING_ERROR
            updateNotification("广播失败：未配对或缺少配对密钥")
            BroadcastRuntime.update {
                it.copy(
                    serviceRunning = true,
                    advertising = false,
                    message = "未配对",
                    lastError = lastError,
                )
            }
            return
        }

        val now = System.currentTimeMillis()
        val slot = PhoneBeaconProtocol.slotAt(now)
        val payload = PhoneBeaconProtocol.payload(key, slot)
        val powerMode = settings.powerMode
        val deviceName = PhoneBeaconProtocol.normalizeDeviceName(settings.deviceName)

        if (advertiser.isAdvertisingFor(payload, deviceName, powerMode, slot)) {
            lastError = null
            activeSlot = slot
            activePowerMode = powerMode
            updateNotification("正在广播")
            BroadcastRuntime.update {
                it.copy(serviceRunning = true, advertising = true, message = "正在广播", lastError = null)
            }
            syncWakeLock(true)
            ensureSlotRefreshJob()
            return
        }

        val elapsed = SystemClock.elapsedRealtime()
        if (advertiser.isAdvertising) {
            // 广播档位、密钥或（看门狗补漏时）时间片变化：不受重试间隔限制，立即用新配置重启。
            lastStartAttemptElapsed = elapsed
            lastError = null
            if (activePowerMode != powerMode) {
                updateNotification("正在应用新的广播设置…")
                BroadcastRuntime.update {
                    it.copy(serviceRunning = true, advertising = false, message = "正在应用新的广播设置", lastError = null)
                }
            }
            activePowerMode = powerMode
            activeSlot = slot
            syncWakeLock(true)
            advertiser.start(payload, deviceName, powerMode, slot)
            return
        }
        if (lastStartAttemptElapsed != 0L && elapsed - lastStartAttemptElapsed < START_RETRY_INTERVAL_MS) return
        cancelSlotRefresh()
        lastStartAttemptElapsed = elapsed
        updateNotification("正在启动广播…")
        BroadcastRuntime.update {
            it.copy(serviceRunning = true, advertising = false, message = "正在启动广播", lastError = lastError)
        }
        activePowerMode = powerMode
        activeSlot = slot
        syncWakeLock(true)
        advertiser.start(payload, deviceName, powerMode, slot)
    }

    /** 在下一个时间片边界 + 50ms 刷新载荷；每次重新读取当前密钥，密钥失效或变化时交给 [reconcile]。 */
    private fun refreshSlot() {
        if (destroyed) return
        val settings = SettingsStore.current()
        if (!settings.enabled ||
            !AppPermissions.hasBluetoothPermissions(this) ||
            !ScheduleEngine.isActiveNow(settings) ||
            !AppPermissions.isBluetoothEnabled(this)
        ) {
            reconcile()
            return
        }
        val key = BeaconKeyStore.loadOrNull(this)
        if (key == null) {
            reconcile()
            return
        }
        val now = System.currentTimeMillis()
        val slot = PhoneBeaconProtocol.slotAt(now)
        val powerMode = settings.powerMode
        val deviceName = PhoneBeaconProtocol.normalizeDeviceName(settings.deviceName)
        val payload = PhoneBeaconProtocol.payload(key, slot)
        if (advertiser.isAdvertisingFor(payload, deviceName, powerMode, slot)) {
            activeSlot = slot
            activePowerMode = powerMode
            return
        }
        if (!advertiser.isAdvertising) {
            reconcile()
            return
        }
        if (slot == activeSlot && powerMode == activePowerMode) {
            // 同一时间片但载荷/密钥已变化：交给 reconcile 立即重启，避免继续广播旧密钥载荷。
            reconcile()
            return
        }
        lastStartAttemptElapsed = SystemClock.elapsedRealtime()
        activeSlot = slot
        activePowerMode = powerMode
        // 内部 stop/start；旧实例回调会被忽略，不在这里改通知或 UI 状态。
        advertiser.start(payload, deviceName, powerMode, slot)
    }

    private fun ensureSlotRefreshJob() {
        if (slotJob?.isActive == true) return
        slotJob = scope.launch {
            while (isActive) {
                val waitMillis = PhoneBeaconProtocol.nextSlotRefreshDelayMillis(System.currentTimeMillis())
                delay(waitMillis)
                refreshSlot()
            }
        }
    }

    private fun cancelSlotRefresh() {
        slotJob?.cancel()
        slotJob = null
    }

    private fun stopAdvertising() {
        cancelSlotRefresh()
        advertiser.stop()
        syncWakeLock(false)
        activeSlot = null
        activePowerMode = null
    }

    /**
     * 广播期间持有 PARTIAL_WAKE_LOCK：息屏/后台时 CPU 休眠会挂起主线程 delay，
     * 导致 USP2 时间片载荷过期而被电脑拒收。释放逻辑由 BroadcastWakeLockCoordinator 保证幂等。
     */
    private fun syncWakeLock(shouldHold: Boolean) {
        try {
            wakeLockCoordinator.sync(shouldHold)
        } catch (e: Exception) {
            // 获取失败不阻断广播；协调器保持未持有状态，下次 reconcile 会重试。
            runCatching { broadcastWakeLock?.takeIf { it.isHeld }?.release() }
            broadcastWakeLock = null
        }
    }

    @SuppressLint("WakelockTimeout") // 广播期间必须持续持有；stopAdvertising/onDestroy 会释放。
    private fun acquireBroadcastWakeLock() {
        if (broadcastWakeLock?.isHeld == true) return
        val manager = getSystemService(PowerManager::class.java)
            ?: throw IllegalStateException("PowerManager unavailable")
        val lock = manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
        lock.setReferenceCounted(false)
        lock.acquire()
        broadcastWakeLock = lock
    }

    private fun releaseBroadcastWakeLock() {
        val lock = broadcastWakeLock
        broadcastWakeLock = null
        if (lock != null) runCatching { if (lock.isHeld) lock.release() }
    }

    private fun shouldWaitOutsideWindow(settings: AppSettings): Boolean =
        settings.mode == BroadcastMode.SCHEDULED &&
            ScheduleEngine.hasEnabledRule(settings.rules) &&
            !AlarmScheduler.canScheduleExact(this)

    private fun handleAdvertiserError(message: String) {
        cancelSlotRefresh()
        syncWakeLock(false)
        activeSlot = null
        activePowerMode = null
        lastError = message
        BroadcastRuntime.update {
            it.copy(serviceRunning = true, advertising = false, message = "广播失败", lastError = message)
        }
        updateNotification("广播失败：$message")
    }

    private fun handleAdvertisingChanged(advertising: Boolean) {
        if (destroyed) return
        if (advertising) {
            lastError = null
            reconcile()
            return
        }
        cancelSlotRefresh()
        syncWakeLock(false)
        activeSlot = null
        activePowerMode = null
        BroadcastRuntime.update { it.copy(advertising = false) }
        scope.launch {
            delay(1_000)
            if (!destroyed) reconcile()
        }
    }

    private fun updateNotification(text: String) {
        if (text == lastNotificationText) return
        lastNotificationText = text
        runCatching {
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification(text))
        }
    }

    private fun buildNotification(text: String): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        manager.createNotificationChannel(channel)
        // 旧通道曾设置为公开可见；新版只在锁屏显示脱敏后的私有通知，升级后删除旧通道。
        manager.deleteNotificationChannel(LEGACY_CHANNEL_ID)
    }

    companion object {
        private const val WAKE_LOCK_TAG = "UnlockPhone:broadcast"
        private const val CHANNEL_ID = "broadcast_status_v2"
        private const val LEGACY_CHANNEL_ID = "broadcast_status"
        private const val NOTIFICATION_ID = 2001
        private const val TICK_INTERVAL_MS = 10_000L
        private const val START_RETRY_INTERVAL_MS = 15_000L
        private const val KEY_MISSING_ERROR = "未配对或缺少配对密钥，请打开应用查看配对码"
    }
}
