package com.liaocl.unlockphone.core

/**
 * 广播期间持有 PARTIAL_WAKE_LOCK 的幂等协调器：
 * 只有需要持续广播（5 秒时间片刷新 + 看门狗）时才获取；停止广播、等待时段、蓝牙关闭或服务销毁时释放，
 * 避免重复获取或残留唤醒锁。平台无关，便于 JVM 单测。
 */
class BroadcastWakeLockCoordinator(
    private val acquire: () -> Unit,
    private val release: () -> Unit,
) {
    var isHeld: Boolean = false
        private set

    fun sync(shouldHold: Boolean) {
        if (shouldHold == isHeld) return
        if (shouldHold) {
            acquire()
            isHeld = true
        } else {
            release()
            isHeld = false
        }
    }
}
