package com.omnihealth.app.domain

import com.omnihealth.app.data.MealEntity
import java.time.LocalDate

internal data class MealTrendDay(
    val date: LocalDate,
    val mealCount: Int,
    val mealsWithCalories: Int,
    val caloriesKcal: Int?,
)

/** Builds a calendar-complete seven-day meal trend; absent days remain explicit zero-coverage points. */
internal fun summarizeMealTrend(meals: List<MealEntity>, endDate: LocalDate): List<MealTrendDay> {
    val mealsByDate = meals.groupBy { LocalDate.parse(it.localDate) }
    return (6L downTo 0L).map { daysAgo ->
        val date = endDate.minusDays(daysAgo)
        val dayMeals = mealsByDate[date].orEmpty()
        val calorieMeals = dayMeals.mapNotNull { it.caloriesKcal }
        MealTrendDay(
            date = date,
            mealCount = dayMeals.size,
            mealsWithCalories = calorieMeals.size,
            caloriesKcal = calorieMeals.takeIf { it.isNotEmpty() }?.sum(),
        )
    }
}
