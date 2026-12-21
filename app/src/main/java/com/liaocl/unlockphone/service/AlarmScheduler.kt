package com.liaocl.unlockphone.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.liaocl.unlockphone.core.AppSettings
import com.liaocl.unlockphone.core.ScheduleEngine

/** 在下一个时间段边界唤醒 AlarmReceiver；无需精确闹钟权限也可工作（可能延迟）。 */
object AlarmScheduler {
    private const val REQUEST_CODE = 4101
    private const val ACTION_BOUNDARY = "com.liaocl.unlockphone.action.SCHEDULE_BOUNDARY"

    fun reschedule(context: Context, settings: AppSettings) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = pendingIntent(context)
        val nextBoundary = if (settings.enabled) ScheduleEngine.nextBoundaryMillis(settings) else null
        if (nextBoundary == null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            return
        }

        try {
            if (canScheduleExact(context)) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextBoundary, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextBoundary, pendingIntent)
            }
        } catch (_: SecurityException) {
            // 权限在检查后被撤销时降级为非精确闹钟。
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextBoundary, pendingIntent)
        }
    }

    fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).setAction(ACTION_BOUNDARY)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
