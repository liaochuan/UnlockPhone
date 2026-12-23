package com.liaocl.unlockphone.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 前台服务与 BLE 广播的实时状态，由 BleBroadcastService 写入、UI 订阅。 */
data class RuntimeStatus(
    val serviceRunning: Boolean = false,
    val advertising: Boolean = false,
    val message: String = "未启动",
    val lastError: String? = null,
)

object BroadcastRuntime {
    private val _status = MutableStateFlow(RuntimeStatus())
    val status: StateFlow<RuntimeStatus> = _status.asStateFlow()

    fun update(transform: (RuntimeStatus) -> RuntimeStatus) {
        _status.update(transform)
    }

    fun markStopped(message: String) {
        _status.value = RuntimeStatus(serviceRunning = false, advertising = false, message = message, lastError = null)
    }

    fun setStatus(status: RuntimeStatus) {
        _status.value = status
    }

    /**
     * 服务销毁时最终状态的优先级决策（纯函数）：
     * - 已有 terminal 状态（`serviceRunning == false`，例如 Coordinator 写入的“未配对/已关闭/不在时段”）
     *   优先保留，避免异步 onDestroy 用“广播已停止”覆盖刚写入的错误；
     * - 否则按服务自身错误或正常停止写入最终状态。
     */
    fun resolveOnDestroy(current: RuntimeStatus, serviceError: String?): RuntimeStatus = when {
        !current.serviceRunning -> current.copy(advertising = false)
        serviceError != null -> current.copy(
            serviceRunning = false,
            advertising = false,
            message = "启动失败",
            lastError = serviceError,
        )
        else -> RuntimeStatus(
            serviceRunning = false,
            advertising = false,
            message = "广播已停止",
            lastError = null,
        )
    }
}
