package com.omnihealth.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.*
import com.omnihealth.app.data.TrainingSession
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val sportPaths=mapOf(
    "跑步" to "M15 2a2 2 0 1 0 .01 4A2 2 0 0 0 15 2 M4 10L8 7L13 8L16 12H21 M12 9L9 14L15 16L17 22 M10 14L6 19H2",
    "骑行" to "M5 13a4 4 0 1 0 .01 8A4 4 0 0 0 5 13 M19 13a4 4 0 1 0 .01 8A4 4 0 0 0 19 13 M15 2a1.6 1.6 0 1 0 .01 3.2A1.6 1.6 0 0 0 15 2 M19 10H15L12 7L8 11L12 14V19 M5 17L8 11",
    "力量" to "M6 5L3 8L7 12L10 9Z M14 15L17 12L21 16L18 19Z M9 10L15 16 M2 10L5 13 M19 11L22 14",
    "瑜伽" to "M12 3a2 2 0 1 0 .01 4A2 2 0 0 0 12 3 M12 10V15 M2 14L7 13L10 10H14L17 13L22 14 M12 15L6 17Q3 19 7 20H17Q21 19 18 17Z"
)

internal fun sportColor(name:String)=when(name) {
    "跑步" -> Color(0xffff8042)
    "骑行" -> Color(0xff408bea)
    "力量" -> Color(0xff9464da)
    "瑜伽" -> Color(0xffde618e)
    else -> Color(0xff16ab89)
}

@Composable
internal fun SportMark(name:String,ink:Color,sizeDp:Int=22) {
    val data=sportPaths[name]
    if(data==null) { WalkGlyph(ink,sizeDp);return }
    val path=remember(data) { PathParser().parsePathString(data).toPath() }
    Canvas(Modifier.size(sizeDp.dp)) {
        scale(size.width/24f,pivot=Offset.Zero) {
            drawPath(path,ink,style=Stroke(1.9f,cap=StrokeCap.Round,join=StrokeJoin.Round))
        }
    }
}

private val clockFormat=DateTimeFormatter.ofPattern("HH:mm")
internal fun clockRange(session:TrainingSession):String {
    val zone=runCatching { ZoneId.of(session.timeZoneId) }.getOrDefault(ZoneId.systemDefault())
    val start=Instant.ofEpochMilli(session.startedAtEpochMillis).atZone(zone)
    val end=Instant.ofEpochMilli(requireNotNull(session.endedAtEpochMillis)).atZone(zone)
    val days=ChronoUnit.DAYS.between(start.toLocalDate(),end.toLocalDate())
    val suffix=if(days>0) " +${days}天" else ""
    return "${start.format(clockFormat)} – ${end.format(clockFormat)}$suffix"
}
