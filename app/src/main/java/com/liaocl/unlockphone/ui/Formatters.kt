package com.liaocl.unlockphone.ui

import com.liaocl.unlockphone.core.PowerMode
import com.liaocl.unlockphone.core.ScheduleEngine
import com.liaocl.unlockphone.core.ScheduleRule
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

private val DAY_NAMES = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

internal fun formatMinute(minute: Int): String =
    String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60)

internal fun formatDaysMask(daysMask: Int): String = when (daysMask and ScheduleEngine.ALL_DAYS) {
    ScheduleEngine.ALL_DAYS -> "每天"
    ScheduleEngine.WEEKDAYS -> "工作日"
    ScheduleEngine.WEEKEND -> "周末"
    else -> (0..6)
        .filter { daysMask and (1 shl it) != 0 }
        .joinToString("、") { DAY_NAMES[it] }
}

/** 时间段的时间文本；不包含星期。 */
internal fun formatRuleTime(rule: ScheduleRule): String = when {
    rule.isFullDay -> "全天（24 小时）"
    rule.isOvernight -> "${formatMinute(rule.startMinute)}–次日 ${formatMinute(rule.endMinute)}"
    else -> "${formatMinute(rule.startMinute)}–${formatMinute(rule.endMinute)}"
}

internal fun formatRuleDays(rule: ScheduleRule): String = formatDaysMask(rule.daysMask)

/** 如“今天 18:00”“明天 08:00”“12月28日 周一 08:00”。 */
internal fun formatBoundary(boundaryMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
    val zone = ZoneId.systemDefault()
    val target = Instant.ofEpochMilli(boundaryMillis).atZone(zone)
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val datePart = when (target.toLocalDate()) {
        today -> "今天"
        today.plusDays(1) -> "明天"
        else -> "${target.monthValue}月${target.dayOfMonth}日 ${DAY_NAMES[target.dayOfWeek.value - 1]}"
    }
    return "$datePart ${formatMinute(target.hour * 60 + target.minute)}"
}

internal fun powerModeTitle(mode: PowerMode): String = when (mode) {
    PowerMode.LOW_POWER -> "省电（推荐）"
    PowerMode.BALANCED -> "均衡"
    PowerMode.LOW_LATENCY -> "灵敏"
}

internal fun powerModeSummary(mode: PowerMode): String = when (mode) {
    PowerMode.LOW_POWER -> "约 1 秒广播一次 · 低发射功率，最省电"
    PowerMode.BALANCED -> "约 250 毫秒广播一次 · 中等发射功率"
    PowerMode.LOW_LATENCY -> "约 100 毫秒广播一次 · 高发射功率，响应最快也最耗电"
}
