package com.omnihealth.app

import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

@Composable
internal fun MealArt(type: String, modifier: Modifier) {
    if (LocalMi.current && type in listOf("晚餐", "晚")) {
        Mark("晚餐", mealTone(type), 23)
        return
    }
    val kind = when (type) {
        "早餐", "早" -> "breakfast"
        "午餐", "午" -> "lunch"
        "晚餐", "晚" -> "dinner"
        "加餐", "零食" -> "snack"
        else -> null
    }
    if (kind == null) {
        Artwork("饮食", modifier)
        return
    }
    Canvas(modifier) {
        val unit = minOf(size.width, size.height) / 80f
        val ox = (size.width - unit * 80f) / 2f
        val oy = (size.height - unit * 80f) / 2f
        fun point(x: Float, y: Float) = Offset(ox + x * unit, oy + y * unit)
        fun oval(color: Color, x: Float, y: Float, w: Float, h: Float) =
            drawOval(color, point(x, y), Size(w * unit, h * unit))
        fun rect(color: Color, x: Float, y: Float, w: Float, h: Float) =
            drawRect(color, point(x, y), Size(w * unit, h * unit))
        fun line(color: Color, x1: Float, y1: Float, x2: Float, y2: Float, width: Float) =
            drawLine(color, point(x1, y1), point(x2, y2), width * unit, cap = StrokeCap.Round)

        // A soft ground shadow keeps each little scene legible on either theme.
        oval(Color(0x22334A40), 10f, 65f, 60f, 7f)
        when (kind) {
            "breakfast" -> {
                // Toast, with a warm crust and soft center.
                oval(Color(0xFFFFD36C), 13f, 21f, 43f, 43f)
                rect(Color(0xFFD98342), 15f, 34f, 39f, 28f)
                oval(Color(0xFFD98342), 15f, 24f, 39f, 24f)
                rect(Color(0xFFFFE5A5), 20f, 34f, 29f, 23f)
                oval(Color(0xFFFFE5A5), 20f, 27f, 29f, 17f)
                // Sunny-side egg.
                oval(Color(0xFFFFFFFF), 37f, 30f, 26f, 25f)
                oval(Color(0xFFFFC845), 44f, 36f, 12f, 12f)
                oval(Color(0xFFFFE78B), 46f, 37f, 5f, 5f)
                line(Color(0xFFB76535), 25f, 44f, 32f, 44f, 2f)
                line(Color(0xFFB76535), 25f, 50f, 32f, 50f, 2f)
            }
            "lunch" -> {
                // Rice bowl and colorful vegetables.
                oval(Color(0xFFB9E5DE), 11f, 51f, 58f, 11f)
                drawArc(Color(0xFF4E9F91), 0f, 180f, false, point(13f, 39f), Size(54f * unit, 27f * unit), style = Stroke(3f * unit))
                oval(Color(0xFFFFFEF3), 17f, 20f, 46f, 30f)
                oval(Color(0xFFFFFFFF), 21f, 23f, 38f, 24f)
                // Rice grains
                listOf(Offset(28f,31f), Offset(36f,27f), Offset(47f,31f), Offset(54f,36f), Offset(34f,39f), Offset(44f,41f)).forEach {
                    oval(Color(0xFFE5D9BA), it.x, it.y, 6f, 2.4f)
                }
                oval(Color(0xFF78B95B), 23f, 27f, 11f, 9f)
                oval(Color(0xFF4F963F), 26f, 25f, 9f, 9f)
                oval(Color(0xFFFF805C), 49f, 26f, 9f, 9f)
                oval(Color(0xFFE95748), 48f, 26f, 6f, 6f)
                oval(Color(0xFFF5C64C), 38f, 34f, 8f, 8f)
            }
            "dinner" -> {
                // Noodle bowl with looping strands and a pair of chopsticks.
                oval(Color(0xFFB9E5DE), 11f, 52f, 58f, 10f)
                drawArc(Color(0xFF4E9F91), 0f, 180f, false, point(14f, 38f), Size(52f * unit, 26f * unit), style = Stroke(3f * unit))
                oval(Color(0xFFFFFFFF), 15f, 20f, 50f, 29f)
                oval(Color(0xFFFFE8B6), 19f, 23f, 42f, 21f)
                listOf(22f, 28f, 34f, 40f, 46f, 52f).forEachIndexed { index, x ->
                    val y = if (index % 2 == 0) 31f else 34f
                    line(Color(0xFFE6A94E), x, y, x + 9f, 42f - (index % 3) * 2f, 2.3f)
                }
                // Greens and a small tomato garnish.
                oval(Color(0xFF5FA84E), 25f, 25f, 9f, 7f)
                oval(Color(0xFF82C765), 29f, 24f, 8f, 7f)
                oval(Color(0xFFE95748), 47f, 26f, 8f, 8f)
                line(Color(0xFF8B5638), 38f, 9f, 60f, 38f, 2.6f)
                line(Color(0xFFB7784B), 44f, 7f, 65f, 35f, 2.6f)
                line(Color(0xFFE7B17B), 39f, 11f, 43f, 10f, 1.4f)
            }
            "snack" -> {
                // Bright red apple with leaf and a crisp highlight.
                oval(Color(0xFFE4524C), 18f, 25f, 25f, 34f)
                oval(Color(0xFFE4524C), 36f, 25f, 25f, 34f)
                oval(Color(0xFFD63D42), 23f, 37f, 34f, 23f)
                oval(Color(0xFFFF7770), 22f, 31f, 8f, 14f)
                line(Color(0xFF79513A), 39f, 20f, 41f, 26f, 3f)
                oval(Color(0xFF69AE58), 40f, 17f, 14f, 8f)
                line(Color(0xFF4B9147), 43f, 22f, 51f, 19f, 1.2f)
            }
        }
    }
}

