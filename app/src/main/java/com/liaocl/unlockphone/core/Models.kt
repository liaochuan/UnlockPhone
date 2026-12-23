package com.liaocl.unlockphone.core

/** 单个设置中允许保存的时间段规则上限；编解码与 UI 入口共用。 */
const val MAX_SCHEDULE_RULES = 64

/** 广播模式：全天，或按下方的时间段规则。 */
enum class BroadcastMode {
    ALWAYS,
    SCHEDULED,
}

/** 广播功耗档位，映射到 Android AdvertiseSettings 的广播间隔与发射功率。 */
enum class PowerMode {
    LOW_POWER,
    BALANCED,
    LOW_LATENCY,
}

/**
 * 一条按星期重复的广播时间段。
 *
 * [daysMask] 的 bit0..bit6 分别表示周一..周日，指的是时间段“开始”的星期。
 * 结束时间早于开始时间时跨到次日；开始与结束相同表示开始日全天。
 */
data class ScheduleRule(
    val id: Long,
    val daysMask: Int,
    val startMinute: Int,
    val endMinute: Int,
    val enabled: Boolean = true,
) {
    val isOvernight: Boolean get() = endMinute < startMinute
    val isFullDay: Boolean get() = endMinute == startMinute
}

data class AppSettings(
    val enabled: Boolean = false,
    val mode: BroadcastMode = BroadcastMode.ALWAYS,
    val powerMode: PowerMode = PowerMode.LOW_POWER,
    val rules: List<ScheduleRule> = emptyList(),
    /** 手机端设置的设备名称，在 Windows 扫描列表中显示（UTF-8 最多 20 字节）。 */
    val deviceName: String = PhoneBeaconProtocol.DEFAULT_DEVICE_NAME,
    /**
     * 已弃用：仅保留用于兼容解码旧版 SharedPreferences 中的虚拟地址（legacy USP1）。
     * 新功能不要读取或展示该字段；配对认证使用 [BeaconKeyStore] 的密钥，不再使用虚拟地址。
     */
    @Deprecated("仅兼容旧版 SharedPreferences 解码；广播 v2 不再使用虚拟地址")
    val virtualMac: String = "",
)
