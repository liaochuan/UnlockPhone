package com.liaocl.unlockphone.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleEngineTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0): ZonedDateTime =
        ZonedDateTime.of(year, month, day, hour, minute, second, 0, zone)

    private fun millis(value: ZonedDateTime): Long = value.toInstant().toEpochMilli()

    private fun rule(
        id: Long = 1L,
        daysMask: Int = ScheduleEngine.WEEKDAYS,
        startMinute: Int = 8 * 60,
        endMinute: Int = 18 * 60,
        enabled: Boolean = true,
    ) = ScheduleRule(id, daysMask, startMinute, endMinute, enabled)

    private fun scheduled(vararg rules: ScheduleRule) = AppSettings(
        enabled = true,
        mode = BroadcastMode.SCHEDULED,
        rules = rules.toList(),
    )

    @Test
    fun `always mode is active at any time and has no boundary`() {
        val settings = AppSettings(enabled = true, mode = BroadcastMode.ALWAYS)
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 21, 3, 0)))
        assertNull(ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 3, 0)), zone))
        assertNull(ScheduleEngine.activeRule(settings, at(2026, 12, 21, 3, 0)))
    }

    @Test
    fun `same day window is half open on weekdays`() {
        val settings = scheduled(rule())
        assertFalse(ScheduleEngine.isActive(settings, at(2026, 12, 21, 7, 59, 59))) // Monday
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 21, 8, 0, 0)))
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 21, 17, 59, 59)))
        assertFalse(ScheduleEngine.isActive(settings, at(2026, 12, 21, 18, 0, 0)))
        assertFalse(ScheduleEngine.isActive(settings, at(2026, 12, 20, 9, 0, 0))) // Sunday
        assertFalse(ScheduleEngine.isActive(settings, at(2026, 12, 26, 9, 0, 0))) // Saturday
    }

    @Test
    fun `next boundary before start is the start minute`() {
        val settings = scheduled(rule())
        assertEquals(millis(at(2026, 12, 21, 8, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 7, 59, 30)), zone))
        assertEquals(millis(at(2026, 12, 21, 8, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 7, 59, 0)), zone))
    }

    @Test
    fun `next boundary inside window is the end minute`() {
        val settings = scheduled(rule())
        assertEquals(millis(at(2026, 12, 21, 18, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 10, 15)), zone))
        assertEquals(millis(at(2026, 12, 21, 18, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 17, 59, 59)), zone))
    }

    @Test
    fun `next boundary at the end minute moves to the next weekday start`() {
        val settings = scheduled(rule())
        assertEquals(millis(at(2026, 12, 22, 8, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 18, 0)), zone))
        assertEquals(millis(at(2026, 12, 25, 18, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 25, 8, 0)), zone)) // Friday
        assertEquals(millis(at(2026, 12, 28, 8, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 25, 18, 30)), zone)) // Friday evening -> Monday
        assertEquals(millis(at(2026, 12, 28, 8, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 27, 12, 0)), zone)) // Sunday -> Monday
    }

    @Test
    fun `overnight rule starts on its day and ends on the next morning`() {
        val settings = scheduled(
            rule(daysMask = ScheduleEngine.dayBit(DayOfWeek.FRIDAY), startMinute = 22 * 60, endMinute = 7 * 60),
        )
        assertFalse(ScheduleEngine.isActive(settings, at(2026, 12, 25, 21, 59, 59))) // Friday
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 25, 22, 0, 0)))
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 26, 0, 0, 0))) // Saturday
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 26, 6, 59, 59)))
        assertFalse(ScheduleEngine.isActive(settings, at(2026, 12, 26, 7, 0, 0)))
        assertFalse(ScheduleEngine.isActive(settings, at(2026, 12, 26, 23, 0, 0))) // Saturday night is not covered
        assertFalse(ScheduleEngine.isActive(settings, at(2026, 12, 25, 3, 0, 0))) // Friday early morning not covered
    }

    @Test
    fun `overnight rule crosses the week boundary from Sunday into Monday`() {
        val settings = scheduled(
            rule(daysMask = ScheduleEngine.dayBit(DayOfWeek.SUNDAY), startMinute = 22 * 60, endMinute = 6 * 60),
        )
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 27, 22, 0))) // Sunday
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 28, 5, 59))) // Monday
        assertFalse(ScheduleEngine.isActive(settings, at(2026, 12, 28, 6, 0)))
    }

    @Test
    fun `overnight boundaries are evening start and next morning end`() {
        val settings = scheduled(
            rule(daysMask = ScheduleEngine.dayBit(DayOfWeek.FRIDAY), startMinute = 22 * 60, endMinute = 7 * 60),
        )
        assertEquals(millis(at(2026, 12, 25, 22, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 25, 20, 0)), zone))
        assertEquals(millis(at(2026, 12, 26, 7, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 26, 6, 30)), zone))
        assertEquals(millis(at(2027, 1, 1, 22, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 26, 7, 0)), zone)) // next Friday
    }

    @Test
    fun `overnight rule ending at midnight stops exactly at midnight`() {
        val settings = scheduled(
            rule(daysMask = ScheduleEngine.dayBit(DayOfWeek.MONDAY), startMinute = 22 * 60, endMinute = 0),
        )
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 21, 22, 0)))
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 21, 23, 59, 59)))
        assertFalse(ScheduleEngine.isActive(settings, at(2026, 12, 22, 0, 0, 0)))
        assertEquals(millis(at(2026, 12, 22, 0, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 23, 0)), zone))
    }

    @Test
    fun `equal start and end means the whole calendar day on selected weekdays`() {
        val settings = scheduled(
            rule(daysMask = ScheduleEngine.dayBit(DayOfWeek.SATURDAY), startMinute = 8 * 60, endMinute = 8 * 60),
        )
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 26, 0, 0, 0))) // Saturday
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 26, 23, 59, 59)))
        assertFalse(ScheduleEngine.isActive(settings, at(2026, 12, 27, 0, 0, 0))) // Sunday
        assertFalse(ScheduleEngine.isActive(settings, at(2026, 12, 25, 23, 59, 59))) // Friday
        assertEquals(millis(at(2026, 12, 27, 0, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 26, 12, 0)), zone))
        assertEquals(millis(at(2027, 1, 2, 0, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 27, 0, 0)), zone))
    }

    @Test
    fun `disabled rules are ignored`() {
        val disabled = rule(enabled = false)
        val settings = scheduled(disabled)
        assertFalse(ScheduleEngine.isActive(settings, at(2026, 12, 21, 10, 0)))
        assertFalse(ScheduleEngine.hasEnabledRule(settings.rules))
        assertNull(ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 10, 0)), zone))
    }

    @Test
    fun `scheduled mode without enabled rules never broadcasts`() {
        assertFalse(ScheduleEngine.isActive(scheduled(), at(2026, 12, 21, 10, 0)))
        assertFalse(ScheduleEngine.isActive(scheduled(rule(daysMask = 0)), at(2026, 12, 21, 10, 0)))
        assertNull(ScheduleEngine.nextBoundaryMillis(scheduled(), millis(at(2026, 12, 21, 10, 0)), zone))
    }

    @Test
    fun `multiple rules are a union and adjacent rules stay active`() {
        val settings = scheduled(
            rule(id = 1, startMinute = 8 * 60, endMinute = 12 * 60),
            rule(id = 2, startMinute = 12 * 60, endMinute = 18 * 60),
        )
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 21, 11, 59)))
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 21, 12, 0)))
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 21, 17, 59)))
        assertFalse(ScheduleEngine.isActive(settings, at(2026, 12, 21, 18, 0)))
        assertEquals(millis(at(2026, 12, 21, 18, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 9, 0)), zone))
        assertEquals(1L, ScheduleEngine.activeRule(settings, at(2026, 12, 21, 11, 0))?.id)
        assertEquals(2L, ScheduleEngine.activeRule(settings, at(2026, 12, 21, 13, 0))?.id)
    }

    @Test
    fun `a gap between two rules produces two boundaries`() {
        val settings = scheduled(
            rule(id = 1, startMinute = 8 * 60, endMinute = 12 * 60),
            rule(id = 2, startMinute = 14 * 60, endMinute = 18 * 60),
        )
        assertFalse(ScheduleEngine.isActive(settings, at(2026, 12, 21, 12, 30)))
        assertEquals(millis(at(2026, 12, 21, 12, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 10, 0)), zone))
        assertEquals(millis(at(2026, 12, 21, 14, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 12, 0)), zone))
        assertEquals(millis(at(2026, 12, 21, 18, 0)), ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 14, 0)), zone))
    }

    @Test
    fun `daily full day rules have only midnight boundaries`() {
        val settings = scheduled(rule(daysMask = ScheduleEngine.ALL_DAYS, startMinute = 8 * 60, endMinute = 8 * 60))
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 21, 3, 0)))
        assertTrue(ScheduleEngine.isActive(settings, at(2026, 12, 21, 23, 59)))
        // Every day is selected, so the union never changes state: no boundary exists.
        assertNull(ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 10, 0)), zone))
    }

    @Test
    fun `next boundary respects the provided time zone`() {
        val settings = scheduled(rule())
        val instant = at(2026, 12, 21, 7, 30).toInstant() // 07:30 Shanghai = 23:30 previous day UTC
        val shanghaiNext = ScheduleEngine.nextBoundaryMillis(settings, instant.toEpochMilli(), zone)
        assertEquals(millis(at(2026, 12, 21, 8, 0)), shanghaiNext)

        val utcNext = ScheduleEngine.nextBoundaryMillis(settings, instant.toEpochMilli(), ZoneId.of("UTC"))
        // In UTC it is Sunday 23:30, so the next boundary is Monday 08:00 UTC.
        assertEquals(instant.atZone(ZoneId.of("UTC")).withHour(8).withMinute(0).withSecond(0).withNano(0).plusDays(1).toInstant().toEpochMilli(), utcNext)
    }

    @Test
    fun `isActiveNow converts epoch millis using the supplied zone`() {
        val settings = scheduled(rule())
        val instant = at(2026, 12, 21, 8, 30).toInstant()
        assertTrue(ScheduleEngine.isActiveNow(settings, instant.toEpochMilli(), zone))
        assertFalse(ScheduleEngine.isActiveNow(settings, instant.toEpochMilli(), ZoneId.of("UTC")))
    }

    @Test
    fun `active rule is only reported for scheduled mode`() {
        val rule = rule()
        assertSame(rule, ScheduleEngine.activeRule(scheduled(rule), at(2026, 12, 21, 9, 0)))
        assertNull(ScheduleEngine.activeRule(scheduled(rule), at(2026, 12, 21, 19, 0)))
    }

    // ---- 夏令时（America/New_York）：2026-03-08 02:00 -> 03:00，2026-11-01 02:00 -> 01:00 ----

    private val newYork: ZoneId = ZoneId.of("America/New_York")

    private fun atNy(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0): ZonedDateTime =
        ZonedDateTime.of(year, month, day, hour, minute, second, 0, newYork)

    @Test
    fun `overnight window across spring forward ends at the local end time`() {
        val settings = scheduled(
            rule(daysMask = ScheduleEngine.dayBit(DayOfWeek.SATURDAY), startMinute = 22 * 60, endMinute = 7 * 60),
        )
        assertTrue(ScheduleEngine.isActive(settings, atNy(2026, 3, 7, 22, 0))) // Saturday EST
        assertTrue(ScheduleEngine.isActive(settings, atNy(2026, 3, 8, 1, 59))) // Sunday 01:59 EST
        assertTrue(ScheduleEngine.isActive(settings, atNy(2026, 3, 8, 3, 0))) // 02:xx does not exist; 03:00 EDT
        assertTrue(ScheduleEngine.isActive(settings, atNy(2026, 3, 8, 6, 59)))
        assertFalse(ScheduleEngine.isActive(settings, atNy(2026, 3, 8, 7, 0)))
        assertEquals(
            atNy(2026, 3, 8, 7, 0).toInstant().toEpochMilli(),
            ScheduleEngine.nextBoundaryMillis(settings, atNy(2026, 3, 7, 22, 0).toInstant().toEpochMilli(), newYork),
        )
    }

    @Test
    fun `window starting in the spring forward gap starts at the first existing minute`() {
        val settings = scheduled(
            rule(daysMask = ScheduleEngine.dayBit(DayOfWeek.SUNDAY), startMinute = 2 * 60 + 30, endMinute = 3 * 60 + 30),
        )
        assertFalse(ScheduleEngine.isActive(settings, atNy(2026, 3, 8, 1, 59)))
        assertTrue(ScheduleEngine.isActive(settings, atNy(2026, 3, 8, 3, 0)))
        assertTrue(ScheduleEngine.isActive(settings, atNy(2026, 3, 8, 3, 29)))
        assertFalse(ScheduleEngine.isActive(settings, atNy(2026, 3, 8, 3, 30)))
        assertEquals(
            atNy(2026, 3, 8, 3, 0).toInstant().toEpochMilli(),
            ScheduleEngine.nextBoundaryMillis(settings, atNy(2026, 3, 8, 1, 0).toInstant().toEpochMilli(), newYork),
        )
        assertEquals(
            atNy(2026, 3, 8, 3, 30).toInstant().toEpochMilli(),
            ScheduleEngine.nextBoundaryMillis(settings, atNy(2026, 3, 8, 3, 0).toInstant().toEpochMilli(), newYork),
        )
    }

    @Test
    fun `window across fall back follows the repeated local wall clock`() {
        val settings = scheduled(
            rule(daysMask = ScheduleEngine.dayBit(DayOfWeek.SUNDAY), startMinute = 1 * 60 + 30, endMinute = 2 * 60 + 30),
        )
        val first0145 = Instant.parse("2026-11-01T05:45:00Z").atZone(newYork) // 01:45 EDT
        val second0100 = Instant.parse("2026-11-01T06:00:00Z").atZone(newYork) // 01:00 EST（回拨后的重复小时）
        val second0115 = Instant.parse("2026-11-01T06:15:00Z").atZone(newYork) // 01:15 EST
        val second0130 = Instant.parse("2026-11-01T06:30:00Z").atZone(newYork) // 01:30 EST
        val end0230 = Instant.parse("2026-11-01T07:30:00Z").atZone(newYork) // 02:30 EST
        assertEquals(1, first0145.hour)
        assertEquals(45, first0145.minute)

        assertTrue(ScheduleEngine.isActive(settings, first0145))
        assertFalse(ScheduleEngine.isActive(settings, second0100))
        assertFalse(ScheduleEngine.isActive(settings, second0115))
        assertTrue(ScheduleEngine.isActive(settings, second0130))
        assertFalse(ScheduleEngine.isActive(settings, end0230))

        assertEquals(
            Instant.parse("2026-11-01T06:00:00Z").toEpochMilli(),
            ScheduleEngine.nextBoundaryMillis(settings, first0145.toInstant().toEpochMilli(), newYork),
        )
        assertEquals(
            Instant.parse("2026-11-01T06:30:00Z").toEpochMilli(),
            ScheduleEngine.nextBoundaryMillis(settings, second0100.toInstant().toEpochMilli(), newYork),
        )
        assertEquals(
            Instant.parse("2026-11-01T07:30:00Z").toEpochMilli(),
            ScheduleEngine.nextBoundaryMillis(settings, second0130.toInstant().toEpochMilli(), newYork),
        )
    }

    @Test
    fun `multiple rules with overnight and full day compute the union boundary`() {
        val settings = scheduled(
            rule(id = 1, daysMask = ScheduleEngine.WEEKDAYS, startMinute = 22 * 60, endMinute = 7 * 60),
            rule(
                id = 2,
                daysMask = ScheduleEngine.dayBit(DayOfWeek.SATURDAY),
                startMinute = 8 * 60,
                endMinute = 8 * 60,
            ),
            rule(
                id = 3,
                daysMask = ScheduleEngine.dayBit(DayOfWeek.SUNDAY),
                startMinute = 8 * 60,
                endMinute = 18 * 60,
            ),
        )

        // 周五 21:00 -> 周五 22:00 开始跨夜规则
        assertEquals(
            millis(at(2026, 12, 25, 22, 0)),
            ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 25, 21, 0)), zone),
        )
        // 周五 23:00 -> 跨夜规则、周六全天连续覆盖，直到周日 00:00 才停止
        assertEquals(
            millis(at(2026, 12, 27, 0, 0)),
            ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 25, 23, 0)), zone),
        )
        // 周日 00:00 不在任何时段 -> 周日 08:00 开始
        assertEquals(
            millis(at(2026, 12, 27, 8, 0)),
            ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 27, 0, 0)), zone),
        )
        // 周日 18:00 结束 -> 下周一 22:00 开始
        assertEquals(
            millis(at(2026, 12, 28, 22, 0)),
            ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 27, 18, 0)), zone),
        )
        // 周一 06:00 不处于时段内 -> 周一 22:00 开始（不应误判为周日跨夜）
        assertEquals(
            millis(at(2026, 12, 21, 22, 0)),
            ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 6, 0)), zone),
        )
    }

    @Test
    fun `multiple rules across spring forward keep the union active until the last end`() {
        val settings = scheduled(
            rule(
                id = 1,
                daysMask = ScheduleEngine.dayBit(DayOfWeek.SATURDAY),
                startMinute = 22 * 60,
                endMinute = 7 * 60,
            ),
            rule(
                id = 2,
                daysMask = ScheduleEngine.dayBit(DayOfWeek.SUNDAY),
                startMinute = 3 * 60,
                endMinute = 4 * 60,
            ),
        )

        // 周六 22:30 开始跨夜；周日 03:00 春季跳过时仍在跨夜时段内，04:00 那条规则结束也不影响，
        // 直到周日 07:00（EDT）跨夜规则结束才是联合状态的第一次切换。
        assertEquals(
            atNy(2026, 3, 8, 7, 0).toInstant().toEpochMilli(),
            ScheduleEngine.nextBoundaryMillis(settings, atNy(2026, 3, 7, 22, 30).toInstant().toEpochMilli(), newYork),
        )
        assertEquals(
            atNy(2026, 3, 8, 7, 0).toInstant().toEpochMilli(),
            ScheduleEngine.nextBoundaryMillis(settings, atNy(2026, 3, 8, 0, 0).toInstant().toEpochMilli(), newYork),
        )
    }

    @Test
    fun `overlapping rules across fall back keep continuity through the repeated hour`() {
        val settings = scheduled(
            rule(
                id = 1,
                daysMask = ScheduleEngine.dayBit(DayOfWeek.SUNDAY),
                startMinute = 1 * 60 + 30,
                endMinute = 2 * 60 + 30,
            ),
            rule(
                id = 2,
                daysMask = ScheduleEngine.dayBit(DayOfWeek.SUNDAY),
                startMinute = 1 * 60,
                endMinute = 1 * 60 + 15,
            ),
        )
        val first0145 = Instant.parse("2026-11-01T05:45:00Z").atZone(newYork) // 01:45 EDT
        val second0100 = Instant.parse("2026-11-01T06:00:00Z").atZone(newYork) // 01:00 EST（回拨）
        val second0115 = Instant.parse("2026-11-01T06:15:00Z").atZone(newYork) // 01:15 EST
        val second0130 = Instant.parse("2026-11-01T06:30:00Z").atZone(newYork) // 01:30 EST

        // 回拨到 01:00 EST 时第二条规则刚好开始，联合状态仍为启用，不产生边界。
        assertTrue(ScheduleEngine.isActive(settings, first0145))
        assertTrue(ScheduleEngine.isActive(settings, second0100))
        assertFalse(ScheduleEngine.isActive(settings, second0115))
        assertTrue(ScheduleEngine.isActive(settings, second0130))

        assertEquals(
            Instant.parse("2026-11-01T06:15:00Z").toEpochMilli(),
            ScheduleEngine.nextBoundaryMillis(settings, first0145.toInstant().toEpochMilli(), newYork),
        )
        assertEquals(
            Instant.parse("2026-11-01T06:15:00Z").toEpochMilli(),
            ScheduleEngine.nextBoundaryMillis(settings, second0100.toInstant().toEpochMilli(), newYork),
        )
        assertEquals(
            Instant.parse("2026-11-01T06:30:00Z").toEpochMilli(),
            ScheduleEngine.nextBoundaryMillis(settings, second0115.toInstant().toEpochMilli(), newYork),
        )
        assertEquals(
            Instant.parse("2026-11-01T07:30:00Z").toEpochMilli(),
            ScheduleEngine.nextBoundaryMillis(settings, second0130.toInstant().toEpochMilli(), newYork),
        )
    }

    @Test
    fun `maximum number of rules computes correct next boundary`() {
        val monday = ScheduleEngine.dayBit(DayOfWeek.MONDAY)
        val rules = (1..MAX_SCHEDULE_RULES).map { index ->
            if (index == MAX_SCHEDULE_RULES) {
                rule(
                    id = index.toLong(),
                    daysMask = monday,
                    startMinute = 9 * 60,
                    endMinute = 10 * 60,
                )
            } else {
                val start = index * 10
                rule(id = index.toLong(), daysMask = monday, startMinute = start, endMinute = start + 5)
            }
        }
        val settings = scheduled(*rules.toTypedArray())

        // 周一 08:59 之前：09:00 是 09:00-10:00 规则的开始边界。
        assertEquals(
            millis(at(2026, 12, 21, 9, 0)),
            ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 8, 59)), zone),
        )
        // 周一 12:00 之后所有规则均不生效：下一边界是下周一 00:10（仍在 8 天搜索窗口内）。
        assertEquals(
            millis(at(2026, 12, 28, 0, 10)),
            ScheduleEngine.nextBoundaryMillis(settings, millis(at(2026, 12, 21, 12, 0)), zone),
        )
    }

    @Test
    fun `sixty four inactive rules are fast and still find the next Monday boundary`() {
        val monday = ScheduleEngine.dayBit(DayOfWeek.MONDAY)
        val rules = (1..MAX_SCHEDULE_RULES).map { index ->
            rule(
                id = index.toLong(),
                daysMask = monday,
                startMinute = index * 10,
                endMinute = index * 10,
            )
        }
        val settings = scheduled(*rules.toTypedArray())
        val now = millis(at(2026, 12, 22, 10, 37, 30)) // 周二，所有规则均未生效
        val expected = millis(at(2026, 12, 28, 0, 0))

        assertEquals(expected, ScheduleEngine.nextBoundaryMillis(settings, now, zone))

        // 旧实现会从周二逐分钟扫描到下周一 00:00，并且每分钟遍历 64 条规则。
        // 用宽松上限做性能回归哨兵，避免 CI 波动导致偶发失败。
        val iterations = 20
        val startNanos = System.nanoTime()
        repeat(iterations) {
            assertEquals(expected, ScheduleEngine.nextBoundaryMillis(settings, now, zone))
        }
        val elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000
        assertTrue("20 次 64 规则计算耗时 ${elapsedMillis}ms，超过 2000ms", elapsedMillis < 2_000)
    }
}
