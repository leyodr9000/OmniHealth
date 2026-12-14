package com.omnihealth.app.domain

import com.omnihealth.app.data.MealEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MealCoverageTest {
    @Test fun noMealsHasUnknownCaloriesNotZero() {
        val summary = summarizeMeals(emptyList())
        assertEquals(0, summary.mealCount)
        assertEquals(0, summary.mealsWithCalories)
        assertNull(summary.caloriesKcal)
    }

    @Test fun recordsCountSeparatelyFromNutritionCoverage() {
        val summary = summarizeMeals(listOf(meal("随手记"), meal("标签食品", calories = 240), meal("真实零", calories = 0)))
        assertEquals(3, summary.mealCount)
        assertEquals(2, summary.mealsWithCalories)
        assertEquals(240, summary.caloriesKcal)
    }

    private fun meal(title: String, calories: Int? = null) = MealEntity(
        title = title,
        note = "",
        mealType = "午餐",
        occurredAtEpochMillis = 1,
        localDate = "2026-12-10",
        timeZoneId = "Asia/Shanghai",
        caloriesKcal = calories,
        nutritionStatus = if (calories == null) "NOT_ESTIMATED" else "CONFIRMED",
    )
}
