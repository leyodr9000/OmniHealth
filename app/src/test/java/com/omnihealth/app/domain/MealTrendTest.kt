package com.omnihealth.app.domain

import com.omnihealth.app.data.MealEntity
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MealTrendTest {
    private val endDate = LocalDate.parse("2026-12-12")

    @Test fun trendIncludesEveryDayAndKeepsMissingCaloriesDistinctFromZero() {
        val points = summarizeMealTrend(
            listOf(
                meal("记录但未估算", "2026-12-11", null),
                meal("真实零", "2026-12-12", 0),
                meal("有营养", "2026-12-12", 230),
            ),
            endDate,
        )

        assertEquals(7, points.size)
        assertEquals(LocalDate.parse("2026-12-06"), points.first().date)
        assertEquals(0, points.first().mealCount)
        assertNull(points.first().caloriesKcal)
        assertEquals(1, points[5].mealCount)
        assertEquals(0, points[5].mealsWithCalories)
        assertNull(points[5].caloriesKcal)
        assertEquals(2, points.last().mealCount)
        assertEquals(2, points.last().mealsWithCalories)
        assertEquals(230, points.last().caloriesKcal)
    }

    private fun meal(title: String, date: String, calories: Int?) = MealEntity(
        title = title,
        note = "",
        mealType = "午餐",
        occurredAtEpochMillis = 1,
        localDate = date,
        timeZoneId = "Asia/Shanghai",
        caloriesKcal = calories,
    )
}
