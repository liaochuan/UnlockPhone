package com.liaocl.unlockphone.service

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.liaocl.unlockphone.core.AppSettings
import com.liaocl.unlockphone.core.BroadcastMode
import com.liaocl.unlockphone.core.ScheduleEngine
import com.liaocl.unlockphone.core.SettingsStore

/**
 * 按当前设置同步运行状态：
 * 1. 重排下一个时间段边界的闹钟；
 * 2. 到了需要广播的时刻且权限齐全 -> 启动前台服务；
 * 3. 否则停止前台服务（并让运行时状态回到已停止）。
 */
object BroadcastCoordinator {

    fun updateSettings(context: Context, transform: (AppSettings) -> AppSettings) {
        val app = context.applicationContext
        SettingsStore.init(app)
        SettingsStore.update(transform)
        sync(app)
    }

    fun sync(context: Context) {
        val app = context.applicationContext
        SettingsStore.init(app)
        val settings = SettingsStore.current()
        AlarmScheduler.reschedule(app, settings)

        val hasPermissions = AppPermissions.hasBluetoothPermissions(app)
        val activeNow = ScheduleEngine.isActiveNow(settings)
        // 未授予精确闹钟权限时，后台无法可靠地“从零启动”前台服务。
        // 退而求其次：在时段外保持前台服务待机（不广播），由服务内看门狗按时切换。
        val waitInForeground = settings.mode == BroadcastMode.SCHEDULED &&
            ScheduleEngine.hasEnabledRule(settings.rules) &&
            !AlarmScheduler.canScheduleExact(app)
        val shouldRunService = settings.enabled && hasPermissions && (activeNow || waitInForeground)
        val serviceIntent = Intent(app, BleBroadcastService::class.java)

        if (shouldRunService) {
            try {
                ContextCompat.startForegroundService(app, serviceIntent)
            } catch (e: Exception) {
                // 后台启动前台服务受限（例如未授予精确闹钟权限时由非精确闹钟触发）。
                BroadcastRuntime.update {
                    it.copy(lastError = "无法启动广播服务：${e.javaClass.simpleName}")
                }
            }
            return
        }

        app.stopService(serviceIntent)
        BroadcastRuntime.markStopped(
            when {
                !settings.enabled -> "广播已关闭"
                !hasPermissions -> "缺少蓝牙权限"
                else -> "当前不在广播时段"
            },
        )
    }
}
