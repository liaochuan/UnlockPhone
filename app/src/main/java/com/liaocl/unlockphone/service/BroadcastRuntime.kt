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
}
