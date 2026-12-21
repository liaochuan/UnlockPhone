package com.liaocl.unlockphone.core

/**
 * BLE 广播功耗档位对应的底层参数（与 Android AdvertisingSetParameters 常量一致）。
 *
 * 三档只改变广播间隔，发射功率统一使用 TX_POWER_HIGH（+1 dBm）：
 * - 省电档若使用 TX_POWER_LOW（-15 dBm），实测 RSSI 仅约 -73 ~ -80 dBm，
 *   低于 UnlockServer 默认阈值 -70 dBm（含 8 dB 滞后时进入范围实际需约 -66 dBm），
 *   会被直接判为“不在附近”，因此不能用低发射功率。
 * - AdvertisingSetParameters.INTERVAL_HIGH = 1600（约 1000ms，最低频）才是省电；
 *   INTERVAL_LOW = 160（约 100ms，最高频）是灵敏。两者名称容易按字面理解反。
 */
object BroadcastTuning {
    const val INTERVAL_UNIT_MILLIS = 0.625
    const val LOW_POWER_INTERVAL_UNITS = 1600   // AdvertisingSetParameters.INTERVAL_HIGH, ~1000 ms
    const val BALANCED_INTERVAL_UNITS = 400     // AdvertisingSetParameters.INTERVAL_MEDIUM, ~250 ms
    const val LOW_LATENCY_INTERVAL_UNITS = 160  // AdvertisingSetParameters.INTERVAL_LOW, ~100 ms
    const val HIGH_TX_POWER_LEVEL = 1           // AdvertisingSetParameters.TX_POWER_HIGH, +1 dBm

    fun intervalUnits(mode: PowerMode): Int = when (mode) {
        PowerMode.LOW_POWER -> LOW_POWER_INTERVAL_UNITS
        PowerMode.BALANCED -> BALANCED_INTERVAL_UNITS
        PowerMode.LOW_LATENCY -> LOW_LATENCY_INTERVAL_UNITS
    }

    fun intervalMillis(mode: PowerMode): Int = (intervalUnits(mode) * INTERVAL_UNIT_MILLIS).toInt()

    /** 三档统一使用高发射功率，保证 RSSI 能通过 UnlockServer 的阈值判定。 */
    fun txPowerLevel(mode: PowerMode): Int = when (mode) {
        PowerMode.LOW_POWER,
        PowerMode.BALANCED,
        PowerMode.LOW_LATENCY,
        -> HIGH_TX_POWER_LEVEL
    }
}
