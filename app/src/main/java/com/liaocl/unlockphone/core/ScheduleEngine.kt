package com.liaocl.unlockphone.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * 广播时间段计算。全部为纯函数，时区通过参数传入，便于单元测试。
 */
object ScheduleEngine {
    const val ALL_DAYS = 0b1111111
    const val WEEKDAYS = 0b0011111
    const val WEEKEND = 0b1100000

    private const val MINUTES_PER_DAY = 24 * 60
    private const val MAX_SEARCH_DAYS = 8L

    fun dayBit(day: DayOfWeek): Int = 1 shl (day.value - 1)

    fun hasEnabledRule(rules: List<ScheduleRule>): Boolean = rules.any { it.enabled }

    fun isActive(settings: AppSettings, now: ZonedDateTime): Boolean = when (settings.mode) {
        BroadcastMode.ALWAYS -> true
        BroadcastMode.SCHEDULED -> activeRule(settings.rules, now) != null
    }

    fun isActiveNow(settings: AppSettings, nowMillis: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Boolean =
        isActive(settings, Instant.ofEpochMilli(nowMillis).atZone(zone))

    fun activeRule(rules: List<ScheduleRule>, now: ZonedDateTime): ScheduleRule? =
        rules.firstOrNull { isRuleActive(it, now) }

    fun activeRule(settings: AppSettings, now: ZonedDateTime): ScheduleRule? = when (settings.mode) {
        BroadcastMode.ALWAYS -> null
        BroadcastMode.SCHEDULED -> activeRule(settings.rules, now)
    }

    /** 左闭右开 [start, end)；跨午夜规则归属开始日。 */
    fun isRuleActive(rule: ScheduleRule, now: ZonedDateTime): Boolean {
        if (!rule.enabled) return false
        val start = rule.startMinute.coerceIn(0, MINUTES_PER_DAY - 1)
        val end = rule.endMinute.coerceIn(0, MINUTES_PER_DAY - 1)
        val minute = now.hour * 60 + now.minute
        val todayBit = dayBit(now.dayOfWeek)
        val yesterdayBit = dayBit(now.dayOfWeek.minus(1))
        val startsToday = rule.daysMask and todayBit != 0
        val startedYesterday = rule.daysMask and yesterdayBit != 0
        return when {
            start == end -> startsToday
            start < end -> startsToday && minute in start until end
            else -> (startsToday && minute >= start) || (startedYesterday && minute < end)
        }
    }

    /**
     * 返回严格晚于“当前分钟”的下一次广播状态切换时刻（毫秒）。
     * 全天模式或永不广播（无启用规则）时返回 null。
     */
    fun nextBoundaryMillis(
        settings: AppSettings,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        if (settings.mode == BroadcastMode.ALWAYS) return null
        if (!hasEnabledRule(settings.rules)) return null

        val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val current = isActive(settings, now)
        var candidate = now.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1)
        val limit = now.plusDays(MAX_SEARCH_DAYS).truncatedTo(ChronoUnit.MINUTES)
        while (!candidate.isAfter(limit)) {
            if (isActive(settings, candidate) != current) return candidate.toInstant().toEpochMilli()
            candidate = candidate.plusMinutes(1)
        }
        return null
    }
}
