package com.liaocl.unlockphone.core

import org.json.JSONArray
import org.json.JSONObject

/** SharedPreferences 中规则列表的 JSON 编解码；坏数据一律忽略，不让应用崩溃。 */
object SettingsCodec {
    private const val KEY_ID = "id"
    private const val KEY_DAYS = "days"
    private const val KEY_START = "start"
    private const val KEY_END = "end"
    private const val KEY_ENABLED = "enabled"

    fun encodeRules(rules: List<ScheduleRule>): String {
        val array = JSONArray()
        rules.take(MAX_SCHEDULE_RULES).forEach { rule ->
            array.put(
                JSONObject()
                    .put(KEY_ID, rule.id)
                    .put(KEY_DAYS, rule.daysMask)
                    .put(KEY_START, rule.startMinute)
                    .put(KEY_END, rule.endMinute)
                    .put(KEY_ENABLED, rule.enabled),
            )
        }
        return array.toString()
    }

    fun decodeRules(json: String?): List<ScheduleRule> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(json)
            buildList {
                for (index in 0 until array.length()) {
                    if (size >= MAX_SCHEDULE_RULES) break
                    val item = array.optJSONObject(index) ?: continue
                    val id = item.optLong(KEY_ID, 0L)
                    val days = item.optInt(KEY_DAYS, 0) and ScheduleEngine.ALL_DAYS
                    val start = item.optInt(KEY_START, -1)
                    val end = item.optInt(KEY_END, -1)
                    if (id <= 0L || days == 0 || start !in 0 until 1440 || end !in 0 until 1440) continue
                    add(
                        ScheduleRule(
                            id = id,
                            daysMask = days,
                            startMinute = start,
                            endMinute = end,
                            enabled = item.optBoolean(KEY_ENABLED, true),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
