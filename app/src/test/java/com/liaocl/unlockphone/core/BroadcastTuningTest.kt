package com.liaocl.unlockphone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BroadcastTuningTest {

    @Test
    fun `power modes map to the intended Android advertising intervals`() {
        // AdvertisingSetParameters: INTERVAL_HIGH=1600 (约 1s，最低频)，MEDIUM=400 (250ms)，LOW=160 (100ms，最高频)
        assertEquals(1600, BroadcastTuning.intervalUnits(PowerMode.LOW_POWER))
        assertEquals(400, BroadcastTuning.intervalUnits(PowerMode.BALANCED))
        assertEquals(160, BroadcastTuning.intervalUnits(PowerMode.LOW_LATENCY))
    }

    @Test
    fun `low power is the slowest mode and low latency is the fastest`() {
        val low = BroadcastTuning.intervalMillis(PowerMode.LOW_POWER)
        val balanced = BroadcastTuning.intervalMillis(PowerMode.BALANCED)
        val latency = BroadcastTuning.intervalMillis(PowerMode.LOW_LATENCY)

        assertEquals(1000, low)
        assertEquals(250, balanced)
        assertEquals(100, latency)
        assertTrue("省电档必须比均衡档间隔更长", low > balanced)
        assertTrue("均衡档必须比灵敏档间隔更长", balanced > latency)
    }

    @Test
    fun `all power modes use the high transmit power so RSSI stays above UnlockServer thresholds`() {
        // AdvertisingSetParameters.TX_POWER_HIGH = +1 dBm；不能用 -15 dBm 的 TX_POWER_LOW。
        PowerMode.entries.forEach { mode ->
            assertEquals("${mode.name} 必须使用高发射功率 +1 dBm", 1, BroadcastTuning.txPowerLevel(mode))
        }
    }

    @Test
    fun `low power mode must not use the high frequency interval constant`() {
        // Android INTERVAL_LOW=160 是 100ms 高频，曾被误用于省电档。
        assertNotEquals(160, BroadcastTuning.intervalUnits(PowerMode.LOW_POWER))
        assertEquals(160, BroadcastTuning.intervalUnits(PowerMode.LOW_LATENCY))
    }
}
