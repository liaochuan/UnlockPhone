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
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.liaocl.unlockphone.MainActivity
import com.liaocl.unlockphone.R
import com.liaocl.unlockphone.core.AdvertisingPayload
import com.liaocl.unlockphone.core.AppSettings
import com.liaocl.unlockphone.core.BroadcastMode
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
 * - 只在“已启用 + 有权限 + 当前处于广播时段”时保持运行；
 * - 时段外、用户关闭或权限被撤销时停止广播并 stopSelf，由闹钟在下一个边界唤醒；
 * - 每 10 秒看门狗校准一次：蓝牙打开后自动开始，广播意外停止后自动重启。
 */
class BleBroadcastService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var advertiser: PhoneAdvertiser
    private var tickerJob: Job? = null
    private var bluetoothReceiver: BroadcastReceiver? = null
    private var lastError: String? = null
    private var lastStartAttemptElapsed = 0L
    private var lastNotificationText: String? = null
    private var destroyed = false

    override fun onCreate() {
        super.onCreate()
        SettingsStore.init(this)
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
        runCatching { advertiser.stop() }
        tickerJob?.cancel()
        bluetoothReceiver?.let { receiver -> runCatching { unregisterReceiver(receiver) } }
        bluetoothReceiver = null
        scope.cancel()
        val error = lastError
        if (error == null) {
            BroadcastRuntime.markStopped("广播已停止")
        } else {
            // 保留启动失败原因（例如前台服务被系统拒绝），避免被 onDestroy 的“已停止”覆盖。
            BroadcastRuntime.update {
                it.copy(serviceRunning = false, advertising = false, message = "启动失败", lastError = error)
            }
        }
        super.onDestroy()
    }

    /** 所有调用都在主线程（ticker、广播回调、蓝牙状态广播）顺序执行。 */
    private fun reconcile() {
        if (destroyed) return
        val settings = SettingsStore.current()

        if (!settings.enabled || !AppPermissions.hasBluetoothPermissions(this)) {
            advertiser.stop()
            stopSelf()
            return
        }
        if (!ScheduleEngine.isActiveNow(settings)) {
            advertiser.stop()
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
            advertiser.stop()
            lastError = null
            updateNotification("蓝牙未开启，等待蓝牙打开")
            BroadcastRuntime.update {
                it.copy(serviceRunning = true, advertising = false, message = "等待蓝牙打开", lastError = null)
            }
            return
        }

        if (advertiser.isAdvertisingFor(settings)) {
            lastError = null
            updateNotification("正在广播 · ${AdvertisingPayload.displayName(settings.virtualMac)}")
            BroadcastRuntime.update {
                it.copy(serviceRunning = true, advertising = true, message = "正在广播", lastError = null)
            }
            return
        }

        val elapsed = SystemClock.elapsedRealtime()
        if (advertiser.isAdvertising) {
            // 广播地址或功耗档位变化：不受重试间隔限制，立即用新配置重启。
            lastStartAttemptElapsed = elapsed
            lastError = null
            updateNotification("正在应用新的广播设置…")
            BroadcastRuntime.update {
                it.copy(serviceRunning = true, advertising = false, message = "正在应用新的广播设置", lastError = null)
            }
            advertiser.start(settings)
            return
        }
        if (lastStartAttemptElapsed != 0L && elapsed - lastStartAttemptElapsed < START_RETRY_INTERVAL_MS) return
        lastStartAttemptElapsed = elapsed
        updateNotification("正在启动广播…")
        BroadcastRuntime.update {
            it.copy(serviceRunning = true, advertising = false, message = "正在启动广播", lastError = lastError)
        }
        advertiser.start(settings)
    }

    private fun shouldWaitOutsideWindow(settings: AppSettings): Boolean =
        settings.mode == BroadcastMode.SCHEDULED &&
            ScheduleEngine.hasEnabledRule(settings.rules) &&
            !AlarmScheduler.canScheduleExact(this)

    private fun handleAdvertiserError(message: String) {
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
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "broadcast_status"
        private const val NOTIFICATION_ID = 2001
        private const val TICK_INTERVAL_MS = 10_000L
        private const val START_RETRY_INTERVAL_MS = 15_000L
    }
}
