package com.liaocl.unlockphone.core

import java.time.DayOfWeek
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsCodecTest {

    @Test
    fun `rules round trip preserves every field in order`() {
        val rules = listOf(
            ScheduleRule(1L, ScheduleEngine.WEEKDAYS, 8 * 60, 18 * 60, enabled = true),
            ScheduleRule(2L, ScheduleEngine.dayBit(DayOfWeek.FRIDAY), 22 * 60, 7 * 60, enabled = false),
            ScheduleRule(3L, ScheduleEngine.ALL_DAYS, 0, 0, enabled = true),
            ScheduleRule(4L, ScheduleEngine.WEEKEND, 9 * 60 + 15, 23 * 60 + 45, enabled = true),
        )

        assertEquals(rules, SettingsCodec.decodeRules(SettingsCodec.encodeRules(rules)))
    }

    @Test
    fun `empty null blank and malformed input decode to an empty list`() {
        assertEquals(emptyList<ScheduleRule>(), SettingsCodec.decodeRules(null))
        assertEquals(emptyList<ScheduleRule>(), SettingsCodec.decodeRules(""))
        assertEquals(emptyList<ScheduleRule>(), SettingsCodec.decodeRules("   "))
        assertEquals(emptyList<ScheduleRule>(), SettingsCodec.decodeRules("not json"))
        assertEquals(emptyList<ScheduleRule>(), SettingsCodec.decodeRules("{\"id\":1}"))
        assertEquals(emptyList<ScheduleRule>(), SettingsCodec.decodeRules("[1, null, \"x\", [], true]"))
        assertEquals("[]", SettingsCodec.encodeRules(emptyList()))
    }

    @Test
    fun `invalid rules are skipped while valid rules survive`() {
        val json = """
            [
              {"id":1,"days":31,"start":480,"end":1080,"enabled":true},
              {"id":0,"days":31,"start":480,"end":1080,"enabled":true},
              {"id":-5,"days":31,"start":480,"end":1080,"enabled":true},
              {"id":2,"days":0,"start":480,"end":1080,"enabled":true},
              {"id":3,"days":31,"start":-1,"end":1080,"enabled":true},
              {"id":4,"days":31,"start":480,"end":1440,"enabled":true},
              {"id":5,"days":31,"start":480,"end":99999,"enabled":true},
              {"id":6,"days":127,"start":1320,"end":420,"enabled":false},
              "garbage",
              {"id":7,"days":128,"start":480,"end":1080,"enabled":true},
              {"id":8,"days":31,"start":480,"end":1080},
              {"id":9,"days":31,"start":480},
              {"id":10,"days":31,"start":0,"end":1439,"enabled":false,"extra":"ignored"}
            ]
        """.trimIndent()

        val decoded = SettingsCodec.decodeRules(json)

        assertEquals(
            listOf(
                ScheduleRule(1L, 31, 480, 1080, true),
                ScheduleRule(6L, 127, 1320, 420, false),
                ScheduleRule(8L, 31, 480, 1080, true), // enabled 缺省为 true
                ScheduleRule(10L, 31, 0, 1439, false),
            ),
            decoded,
        )
    }

    @Test
    fun `unknown day bits are masked off and cannot create a rule`() {
        val valid = SettingsCodec.decodeRules("[{\"id\":1,\"days\":95,\"start\":0,\"end\":60}]")
        assertEquals(listOf(ScheduleRule(1L, 95, 0, 60, true)), valid) // 95 = 64+16+8+4+2+1，去掉 bit7 后仍有效

        val onlyUnknownBit = SettingsCodec.decodeRules("[{\"id\":1,\"days\":128,\"start\":0,\"end\":60}]")
        assertEquals(emptyList<ScheduleRule>(), onlyUnknownBit)
    }
}
