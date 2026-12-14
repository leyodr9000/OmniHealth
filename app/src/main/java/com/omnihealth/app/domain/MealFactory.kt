package com.omnihealth.app.domain

import com.omnihealth.app.data.MealEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

fun newMealRecord(
    title: String,
    mealType: String,
    selectedDate: LocalDate,
    zoneId: ZoneId,
    now: Instant,
    caloriesKcal: Int? = null,
): MealEntity {
    require(title.isNotBlank())
    require(caloriesKcal == null || caloriesKcal >= 0)
    val occurredAt = if (selectedDate == now.atZone(zoneId).toLocalDate()) {
        now
    } else {
        selectedDate.atTime(12, 0).atZone(zoneId).toInstant()
    }
    return MealEntity(
        title = title.trim(),
        note = "",
        mealType = mealType,
        occurredAtEpochMillis = occurredAt.toEpochMilli(),
        localDate = selectedDate.toString(),
        timeZoneId = zoneId.id,
        caloriesKcal = caloriesKcal,
        nutritionStatus = if (caloriesKcal == null) "NOT_ESTIMATED" else "CONFIRMED_MANUAL",
    )
}
