package com.liaocl.unlockphone.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.liaocl.unlockphone.core.ScheduleEngine
import com.liaocl.unlockphone.core.ScheduleRule

private val WEEKDAY_LABELS = listOf("一", "二", "三", "四", "五", "六", "日")

/** 新建（[rule] 为 null，id 传 0）或编辑一条时间段。 */
@Composable
fun ScheduleRuleDialog(
    rule: ScheduleRule?,
    onDismiss: () -> Unit,
    onSave: (ScheduleRule) -> Unit,
) {
    val context = LocalContext.current
    var daysMask by remember(rule) { mutableIntStateOf(rule?.daysMask ?: ScheduleEngine.WEEKDAYS) }
    var startMinute by remember(rule) { mutableIntStateOf(rule?.startMinute ?: 8 * 60) }
    var endMinute by remember(rule) { mutableIntStateOf(rule?.endMinute ?: 18 * 60) }
    var enabled by remember(rule) { mutableStateOf(rule?.enabled ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (rule == null) "添加时间段" else "编辑时间段") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    "重复日期（按时间段开始的星期计算）",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                WeekdaySelector(daysMask) { daysMask = it }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TimeButton(
                        label = "开始",
                        minute = startMinute,
                        modifier = Modifier.weight(1f),
                    ) {
                        openTimePicker(context, startMinute) { startMinute = it }
                    }
                    TimeButton(
                        label = "结束",
                        minute = endMinute,
                        modifier = Modifier.weight(1f),
                    ) {
                        openTimePicker(context, endMinute) { endMinute = it }
                    }
                }

                val hint = when {
                    startMinute == endMinute ->
                        "开始与结束相同：所选日期的 00:00–24:00 全天广播。"
                    endMinute < startMinute ->
                        "结束时间早于开始时间：会跨到次日 ${formatMinute(endMinute)} 结束。"
                    else ->
                        "在所选日期的 ${formatMinute(startMinute)}–${formatMinute(endMinute)} 广播。"
                }
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("启用这条时间段", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "关闭后保留规则但不参与广播",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }

                if (daysMask == 0) {
                    Text(
                        "请至少选择一天",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        ScheduleRule(
                            id = rule?.id ?: 0L,
                            daysMask = daysMask,
                            startMinute = startMinute,
                            endMinute = endMinute,
                            enabled = enabled,
                        ),
                    )
                },
                enabled = daysMask != 0,
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun WeekdaySelector(daysMask: Int, onChange: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        WEEKDAY_LABELS.forEachIndexed { index, label ->
            val bit = 1 shl index
            val selected = daysMask and bit != 0
            val background = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
            val foreground = if (selected) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(background)
                    .selectable(
                        selected = selected,
                        role = Role.Checkbox,
                        onClick = { onChange(daysMask xor bit) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = foreground, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun TimeButton(
    label: String,
    minute: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(vertical = 2.dp),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                formatMinute(minute),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private fun openTimePicker(
    context: android.content.Context,
    currentMinute: Int,
    onPicked: (Int) -> Unit,
) {
    TimePickerDialog(
        context,
        { _, hour, minute -> onPicked(hour * 60 + minute) },
        currentMinute / 60,
        currentMinute % 60,
        true,
    ).show()
}
