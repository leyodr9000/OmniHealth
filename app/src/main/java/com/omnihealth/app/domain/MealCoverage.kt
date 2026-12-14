package com.omnihealth.app.domain

import com.omnihealth.app.data.MealEntity

data class MealCoverage(val mealCount: Int, val mealsWithCalories: Int, val caloriesKcal: Int?)

fun summarizeMeals(meals: List<MealEntity>): MealCoverage {
    val known = meals.mapNotNull { it.caloriesKcal }
    return MealCoverage(
        mealCount = meals.size,
        mealsWithCalories = known.size,
        caloriesKcal = known.sum().takeIf { known.isNotEmpty() },
    )
}
