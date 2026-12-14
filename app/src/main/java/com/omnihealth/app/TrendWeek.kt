package com.omnihealth.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.util.Locale

@Composable
internal fun TrendWeek(
    values: List<Double?>,
    unit: String,
    weight: Boolean,
    tint: Color,
    demo: Boolean,
    first: LocalDate,
    last: LocalDate,
    entrance: () -> Float
) {
    val c = MaterialTheme.colorScheme
    val week = (0..6).map { values.getOrNull(it) }
    val count = week.count { it != null }
    val total = if (weight) week.lastOrNull { it != null } else week.filterNotNull().takeIf { it.isNotEmpty() }?.sum()
    val average = week.filterNotNull().takeIf { it.isNotEmpty() }?.average()
    fun amount(n: Double?): String = n?.let {
        val number = if (!weight && it % 1.0 == 0.0) it.toLong().toString() else String.format(Locale.ROOT, "%.1f", it)
        "$number $unit"
    } ?: "—"
    val range = if (first.year == last.year && first.monthValue == last.monthValue)
        "${first.monthValue}月${first.dayOfMonth}日 – ${last.dayOfMonth}日"
    else "${first.monthValue}月${first.dayOfMonth}日 – ${last.monthValue}月${last.dayOfMonth}日"

    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if(LocalMi.current) "七日统计" else "一周小结", color = c.onSurface, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (demo) Text("  示例", color = c.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text(range, color = c.onSurfaceVariant, fontSize = 12.sp)
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(62.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 5.dp.toPx()
                    val diameter = size.minDimension - stroke
                    val topLeft = Offset((size.width - diameter) / 2, (size.height - diameter) / 2)
                    val arcSize = androidx.compose.ui.geometry.Size(diameter, diameter)
                    for (i in 0..6) {
                        val start = -90f + i * (360f / 7f) + 7f
                        drawArc(c.outlineVariant.copy(alpha = .52f), start, 360f / 7f - 14f, false, topLeft, arcSize,
                            style = Stroke(stroke, cap = StrokeCap.Round))
                        val reveal = (entrance() * 4f - i * .5f).coerceIn(0f,1f)
                        if (week[i] != null && reveal > 0f) drawArc(tint, start, (360f / 7f - 14f) * reveal, false, topLeft, arcSize,
                            style = Stroke(stroke, cap = StrokeCap.Round))
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$count", color = c.onSurface, fontSize = 21.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
                    Text("/ 7 天", color = c.onSurfaceVariant, fontSize = 10.sp)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                WeekMetric(if (weight) "体重" else "趋势", if (weight) "最近记录" else "累计", amount(total), tint)
                WeekMetric("时间线", "记录日均", amount(average), tint)
            }
        }
    }
}

@Composable
private fun WeekMetric(icon: String, label: String, value: String, tint: Color) {
    val c = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(25.dp).background(tint.copy(.13f),CircleShape), contentAlignment = Alignment.Center) {
            Mark(icon,tint,16)
        }
        Spacer(Modifier.width(7.dp))
        Text(label, color = c.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(value, color = c.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}


