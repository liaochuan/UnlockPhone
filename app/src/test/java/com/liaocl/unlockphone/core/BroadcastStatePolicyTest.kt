package com.liaocl.unlockphone.core

import com.liaocl.unlockphone.service.BroadcastRuntime
import com.liaocl.unlockphone.service.RuntimeStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BroadcastStatePolicyTest {

    @Test
    fun `sync starts service only when enabled paired permitted and in window`() {
        assertEquals(
            BroadcastSyncAction.START_SERVICE,
            BroadcastSyncPolicy.decide(
                enabled = true,
                hasPermissions = true,
                hasKey = true,
                activeNow = true,
                waitInForeground = false,
            ),
        )
        assertEquals(
            BroadcastSyncAction.START_SERVICE,
            BroadcastSyncPolicy.decide(
                enabled = true,
                hasPermissions = true,
                hasKey = true,
                activeNow = false,
                waitInForeground = true,
            ),
        )
        assertEquals(
            BroadcastSyncAction.STOP_OUTSIDE_WINDOW,
            BroadcastSyncPolicy.decide(
                enabled = true,
                hasPermissions = true,
                hasKey = true,
                activeNow = false,
                waitInForeground = false,
            ),
        )
    }

    @Test
    fun `sync never starts service without key (fail closed)`() {
        for (activeNow in listOf(true, false)) {
            for (waitInForeground in listOf(true, false)) {
                assertEquals(
                    BroadcastSyncAction.STOP_UNPAIRED,
                    BroadcastSyncPolicy.decide(
                        enabled = true,
                        hasPermissions = true,
                        hasKey = false,
                        activeNow = activeNow,
                        waitInForeground = waitInForeground,
                    ),
                )
            }
        }
    }

    @Test
    fun `sync stop reasons keep priority order`() {
        assertEquals(
            BroadcastSyncAction.STOP_DISABLED,
            BroadcastSyncPolicy.decide(
                enabled = false,
                hasPermissions = true,
                hasKey = true,
                activeNow = true,
                waitInForeground = false,
            ),
        )
        assertEquals(
            BroadcastSyncAction.STOP_DISABLED,
            BroadcastSyncPolicy.decide(
                enabled = false,
                hasPermissions = false,
                hasKey = false,
                activeNow = false,
                waitInForeground = false,
            ),
        )
        assertEquals(
            BroadcastSyncAction.STOP_MISSING_PERMISSION,
            BroadcastSyncPolicy.decide(
                enabled = true,
                hasPermissions = false,
                hasKey = true,
                activeNow = true,
                waitInForeground = false,
            ),
        )
        assertEquals(
            BroadcastSyncAction.STOP_MISSING_PERMISSION,
            BroadcastSyncPolicy.decide(
                enabled = true,
                hasPermissions = false,
                hasKey = false,
                activeNow = true,
                waitInForeground = false,
            ),
        )
    }

    @Test
    fun `coordinator unpaired terminal state survives delayed service destroy`() {
        val unpaired = RuntimeStatus(
            serviceRunning = false,
            advertising = false,
            message = "未配对",
            lastError = "未配对或缺少配对密钥，请打开应用查看配对码",
        )
        assertEquals(unpaired, BroadcastRuntime.resolveOnDestroy(unpaired, null))
        // 即使服务侧还留有旧错误，也不覆盖 Coordinator 已写入的终态。
        assertEquals(
            unpaired,
            BroadcastRuntime.resolveOnDestroy(unpaired, "旧的服务错误"),
        )
    }

    @Test
    fun `other coordinator terminal states survive delayed service destroy`() {
        val disabled = RuntimeStatus(serviceRunning = false, message = "广播已关闭")
        val outsideWindow = RuntimeStatus(serviceRunning = false, message = "当前不在广播时段")
        val missingPermission = RuntimeStatus(serviceRunning = false, message = "缺少蓝牙权限")
        assertEquals(disabled, BroadcastRuntime.resolveOnDestroy(disabled, null))
        assertEquals(outsideWindow, BroadcastRuntime.resolveOnDestroy(outsideWindow, null))
        assertEquals(missingPermission, BroadcastRuntime.resolveOnDestroy(missingPermission, null))
    }

    @Test
    fun `destroy of running service marks stopped and clears advertising`() {
        val running = RuntimeStatus(
            serviceRunning = true,
            advertising = true,
            message = "正在广播",
        )
        assertEquals(
            RuntimeStatus(
                serviceRunning = false,
                advertising = false,
                message = "广播已停止",
                lastError = null,
            ),
            BroadcastRuntime.resolveOnDestroy(running, null),
        )
    }

    @Test
    fun `destroy with service error records failure and keeps error`() {
        val running = RuntimeStatus(
            serviceRunning = true,
            advertising = true,
            message = "正在广播",
        )
        val result = BroadcastRuntime.resolveOnDestroy(running, "无法启动前台服务：SecurityException")
        assertFalse(result.serviceRunning)
        assertFalse(result.advertising)
        assertEquals("启动失败", result.message)
        assertEquals("无法启动前台服务：SecurityException", result.lastError)
    }
}
