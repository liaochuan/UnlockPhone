package com.liaocl.unlockphone.core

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
    /** 稳定的虚拟 BLE 地址，格式 02:55:4C:XX:XX:XX；首次启动生成后不再变化。 */
    val virtualMac: String = "",
)
