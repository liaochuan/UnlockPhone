package com.liaocl.unlockphone.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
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
     * 返回严格晚于当前时刻的下一次广播状态切换时刻（毫秒）。
     * 全天模式或永不广播（无启用规则）时返回 null。
     *
     * 只枚举所有启用规则的开始/结束本地时间（含跨午夜、全天与 DST 重叠时区的两个偏移）
     * 以及搜索窗口内的时区偏移跳变时刻，再按时间顺序检查联合状态是否真正发生切换。
     * 这样既保留左闭右开、规则并集与夏令时/回拨语义，又避免旧的逐分钟扫描（最多 8 天）。
     */
    fun nextBoundaryMillis(
        settings: AppSettings,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        if (settings.mode == BroadcastMode.ALWAYS) return null
        val enabledRules = settings.rules.filter { it.enabled }
        if (enabledRules.isEmpty()) return null

        val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val limit = now.plusDays(MAX_SEARCH_DAYS).truncatedTo(ChronoUnit.MINUTES)
        val limitMillis = limit.toInstant().toEpochMilli()
        val candidates = sortedSetOf<Long>()

        val firstDate = now.toLocalDate().minusDays(1)
        val lastDate = limit.toLocalDate().plusDays(1)
        var date = firstDate
        while (!date.isAfter(lastDate)) {
            for (rule in enabledRules) {
                val start = rule.startMinute.coerceIn(0, MINUTES_PER_DAY - 1)
                val end = rule.endMinute.coerceIn(0, MINUTES_PER_DAY - 1)
                if (start == end) {
                    addCandidate(candidates, date.atStartOfDay(), zone, nowMillis, limitMillis)
                } else {
                    addCandidate(candidates, date.atTime(start / 60, start % 60), zone, nowMillis, limitMillis)
                    val endDate = if (start < end) date else date.plusDays(1)
                    addCandidate(candidates, endDate.atTime(end / 60, end % 60), zone, nowMillis, limitMillis)
                }
            }
            date = date.plusDays(1)
        }

        // 春季跳过/秋季回拨等时区跳变本身也可能让本地时间跨过规则边界。
        var transition = zone.rules.nextTransition(Instant.ofEpochMilli(nowMillis))
        while (transition != null && transition.instant.toEpochMilli() <= limitMillis) {
            val millis = transition.instant.toEpochMilli()
            if (millis > nowMillis) candidates.add(millis)
            transition = zone.rules.nextTransition(transition.instant)
        }

        for (candidate in candidates) {
            val instant = Instant.ofEpochMilli(candidate)
            // 与旧逐分钟扫描一致：对比时间线上前一分钟和当前分钟采样点的联合状态。
            val before = isActive(settings, instant.minus(1, ChronoUnit.MINUTES).atZone(zone))
            val at = isActive(settings, instant.atZone(zone))
            if (before != at) return candidate
        }
        return null
    }

    /**
     * 将本地墙上时间解析为候选时刻。DST 重叠时同一本地时间对应两个偏移，都加入候选；
     * DST 跳过的本地时间没有有效偏移，由时区跳变候选覆盖。
     */
    private fun addCandidate(
        candidates: MutableSet<Long>,
        local: LocalDateTime,
        zone: ZoneId,
        nowMillis: Long,
        limitMillis: Long,
    ) {
        for (offset in zone.rules.getValidOffsets(local)) {
            val millis = local.toInstant(offset).toEpochMilli()
            if (millis > nowMillis && millis <= limitMillis) candidates.add(millis)
        }
    }
}
