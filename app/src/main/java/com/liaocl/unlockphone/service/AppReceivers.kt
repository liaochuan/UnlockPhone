package com.liaocl.unlockphone.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.liaocl.unlockphone.core.SettingsStore

/** 时间段边界闹钟到点：重排下一个边界，并按当前时刻启动或停止服务。 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        SettingsStore.init(app)
        BroadcastCoordinator.sync(app)
    }
}

/** 开机、应用更新、系统时间 / 时区变化后恢复闹钟；若当前在广播时段且已启用则启动服务。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in ALLOWED_ACTIONS) return
        val app = context.applicationContext
        SettingsStore.init(app)
        BroadcastCoordinator.sync(app)
    }

    private companion object {
        val ALLOWED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            // Android 12+：用户授予精确闹钟权限时由系统发送；字面量避免旧系统上解析新 API 常量。
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
    }
}
