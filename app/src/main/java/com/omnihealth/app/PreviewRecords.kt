package com.omnihealth.app

import com.omnihealth.app.data.MealEntity
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Deterministic, in-memory records used by preview surfaces. */
internal object PreviewRecords {
    private data class MealSample(
        val title: String,
        val type: String,
        val time: LocalTime,
        val calories: Int?,
        val note: String = "",
    )

    private val todayMeals = listOf(
        MealSample("莓果燕麦碗", "早餐", LocalTime.of(8, 10), 386),
        MealSample("全麦吐司配单面煎蛋和新鲜牛油果切片", "早餐", LocalTime.of(7, 35), 428, "AI 估算，已核对"),
        MealSample("鸡肉彩蔬沙拉", "午餐", LocalTime.of(12, 25), 612),
        MealSample("香草烤土豆配蔬菜和面包", "晚餐", LocalTime.of(19, 5), 734),
        MealSample("下午加餐", "加餐", LocalTime.of(16, 20), null),
        MealSample("原味酸奶", "加餐", LocalTime.of(15, 0), 128),
    )
    private val yesterdayMeals = listOf(
        MealSample("豆浆和菜包", "早餐", LocalTime.of(8, 5), 315),
        MealSample("三文鱼藜麦沙拉", "午餐", LocalTime.of(12, 40), 548),
        MealSample("菌菇豆腐汤", "晚餐", LocalTime.of(18, 50), 402),
    )
    private val variedDayCounts = listOf(2, 4, 1, 3, 5, 2, 4, 3, 1, 5, 2)
    private val reusableMeals = listOf(
        MealSample("小米粥和鸡蛋", "早餐", LocalTime.of(7, 50), 296),
        MealSample("鸡肉杂粮饭", "午餐", LocalTime.of(12, 15), 536),
        MealSample("水果和坚果", "加餐", LocalTime.of(15, 30), 214),
        MealSample("清蒸鱼与蔬菜", "晚餐", LocalTime.of(18, 45), 468),
        MealSample("无糖豆浆", "加餐", LocalTime.of(16, 10), 96),
    )

    fun meals(date: LocalDate, anchor: LocalDate): List<MealEntity> {
        val daysAgo = java.time.temporal.ChronoUnit.DAYS.between(date, anchor).toInt()
        if (daysAgo !in 0..13) return emptyList()
        val samples = when (daysAgo) {
            0 -> todayMeals
            1 -> yesterdayMeals
            2 -> emptyList()
            else -> reusableMeals.take(variedDayCounts[(daysAgo - 3) % variedDayCounts.size])
        }
        val zone = ZoneId.systemDefault()
        return samples.mapIndexed { index, sample ->
            MealEntity(
                id = -((daysAgo + 1L) * 100L + index + 1L),
                title = sample.title,
                note = sample.note,
                mealType = sample.type,
                occurredAtEpochMillis = date.atTime(sample.time).atZone(zone).toInstant().toEpochMilli(),
                localDate = date.toString(),
                timeZoneId = zone.id,
                caloriesKcal = sample.calories,
                nutritionStatus = if (sample.calories == null) "NOT_ESTIMATED" else "CONFIRMED_MANUAL",
            )
        }.sortedByDescending { it.occurredAtEpochMillis }
    }

    /** Seven daily points ending at [end], with null for absent data or dates outside the demo window. */
    fun values(metric: Int, end: LocalDate, anchor: LocalDate): List<Double?> =
        (6L downTo 0L).map { daysBeforeEnd ->
            val date = end.minusDays(daysBeforeEnd)
            val daysAgo = java.time.temporal.ChronoUnit.DAYS.between(date, anchor).toInt()
            if (daysAgo !in 0..13) return@map null
            when (metric) {
                0 -> meals(date, anchor).size.takeIf { it > 0 }?.toDouble()
                1 -> listOf(1450.0, 1820.0, null, 1260.0, 2050.0, 1680.0, 1510.0, 1940.0, 1320.0, 1760.0, 2210.0, null, 1590.0, 1880.0)[daysAgo]
                2 -> listOf(425.0, 390.0, 468.0, null, 412.0, 455.0, 378.0, 440.0, 405.0, 482.0, 396.0, 430.0, null, 461.0)[daysAgo]
                3 -> listOf(64.2, null, 64.5, 64.1, 63.9, 64.4, 64.0, 63.8, 64.3, 64.6, null, 64.1, 63.7, 64.2)[daysAgo]
                else -> null
            }
        }
}
