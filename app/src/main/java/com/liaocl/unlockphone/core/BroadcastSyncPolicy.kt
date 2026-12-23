package com.liaocl.unlockphone.core

/** Coordinator 同步前台服务时的决策（纯函数，便于 JVM 单测）。 */
enum class BroadcastSyncAction {
    START_SERVICE,
    STOP_UNPAIRED,
    STOP_DISABLED,
    STOP_MISSING_PERMISSION,
    STOP_OUTSIDE_WINDOW,
}

object BroadcastSyncPolicy {
    /**
     * 无密钥（未配对）时绝不启动服务；停止类原因的优先级与原先文案保持一致：
     * 关闭 > 缺权限/未配对 > 不在时段。
     */
    fun decide(
        enabled: Boolean,
        hasPermissions: Boolean,
        hasKey: Boolean,
        activeNow: Boolean,
        waitInForeground: Boolean,
    ): BroadcastSyncAction = when {
        enabled && hasPermissions && hasKey && (activeNow || waitInForeground) ->
            BroadcastSyncAction.START_SERVICE
        enabled && hasPermissions && !hasKey -> BroadcastSyncAction.STOP_UNPAIRED
        !enabled -> BroadcastSyncAction.STOP_DISABLED
        !hasPermissions -> BroadcastSyncAction.STOP_MISSING_PERMISSION
        else -> BroadcastSyncAction.STOP_OUTSIDE_WINDOW
    }
}
