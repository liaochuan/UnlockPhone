package com.liaocl.unlockphone.core

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 应用设置的内存状态 + SharedPreferences 持久化。
 *
 * 只负责保存和广播变更；同步前台服务 / 闹钟由 BroadcastCoordinator 负责。
 */
object SettingsStore {
    private const val PREFS_NAME = "unlock_phone_settings"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_MODE = "mode"
    private const val KEY_POWER_MODE = "power_mode"
    private const val KEY_RULES = "rules"
    private const val KEY_DEVICE_NAME = "device_name"
    private const val KEY_VIRTUAL_MAC = "virtual_mac"

    @Volatile
    private var initialized = false
    private lateinit var prefs: SharedPreferences

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        val storedMac = prefs.getString(KEY_VIRTUAL_MAC, null)
        val mac = AdvertisingPayload.normalizeVirtualMac(storedMac) ?: AdvertisingPayload.newVirtualMac()
        if (storedMac != mac) {
            // 虚拟地址必须同步落盘：异步 apply 期间进程被杀会导致下次启动换地址，电脑端绑定失效。
            prefs.edit(commit = true) { putString(KEY_VIRTUAL_MAC, mac) }
        }

        _settings.value = AppSettings(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            mode = prefs.getString(KEY_MODE, null).toBroadcastMode(),
            powerMode = prefs.getString(KEY_POWER_MODE, null).toPowerMode(),
            rules = SettingsCodec.decodeRules(prefs.getString(KEY_RULES, null)),
            deviceName = PhoneBeaconProtocol.normalizeDeviceName(prefs.getString(KEY_DEVICE_NAME, null)),
            virtualMac = mac,
        )
        initialized = true
    }

    fun current(): AppSettings {
        check(initialized) { "SettingsStore is not initialized" }
        return _settings.value
    }

    /** 保存设置；虚拟地址创建后不可修改。调用方随后需要触发同步。 */
    @Synchronized
    fun update(transform: (AppSettings) -> AppSettings): AppSettings {
        check(initialized) { "SettingsStore is not initialized" }
        val current = _settings.value
        val next = transform(current).copy(virtualMac = current.virtualMac)
        _settings.value = next
        prefs.edit {
            putBoolean(KEY_ENABLED, next.enabled)
            putString(KEY_MODE, next.mode.name)
            putString(KEY_POWER_MODE, next.powerMode.name)
            putString(KEY_RULES, SettingsCodec.encodeRules(next.rules))
            putString(KEY_DEVICE_NAME, PhoneBeaconProtocol.normalizeDeviceName(next.deviceName))
        }
        return next
    }

    private fun String?.toBroadcastMode(): BroadcastMode =
        runCatching { BroadcastMode.valueOf(this ?: "") }.getOrDefault(BroadcastMode.ALWAYS)

    private fun String?.toPowerMode(): PowerMode =
        runCatching { PowerMode.valueOf(this ?: "") }.getOrDefault(PowerMode.LOW_POWER)
}
