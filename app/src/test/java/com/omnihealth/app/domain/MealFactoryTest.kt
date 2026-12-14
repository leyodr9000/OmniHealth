package com.omnihealth.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class MealFactoryTest {
    private val shanghai = ZoneId.of("Asia/Shanghai")
    private val now = Instant.parse("2026-12-10T08:00:00Z")

    @Test fun todayKeepsTheActualInstantAndLocalDate() {
        val date = LocalDate.of(2026, 12, 10)
        val meal = newMealRecord("  lunch  ", "午餐", date, shanghai, now)
        assertEquals("lunch", meal.title)
        assertEquals(date.toString(), meal.localDate)
        assertEquals(now.toEpochMilli(), meal.occurredAtEpochMillis)
        assertEquals("Asia/Shanghai", meal.timeZoneId)
    }

    @Test fun optionalCaloriesDistinguishUnknownFromConfirmedZero() {
        val date = LocalDate.of(2026, 12, 10)
        val unknown = newMealRecord("只记餐", "午餐", date, shanghai, now)
        val zero = newMealRecord("用户确认零", "午餐", date, shanghai, now, caloriesKcal = 0)
        assertEquals(null, unknown.caloriesKcal)
        assertEquals("NOT_ESTIMATED", unknown.nutritionStatus)
        assertEquals(0, zero.caloriesKcal)
        assertEquals("CONFIRMED_MANUAL", zero.nutritionStatus)
    }

    @Test fun backfilledDateUsesStableLocalNoon() {
        val date = LocalDate.of(2026, 12, 9)
        val meal = newMealRecord("复记", "晚餐", date, shanghai, now)
        assertEquals(date.toString(), meal.localDate)
        assertEquals(date.atTime(12, 0).atZone(shanghai).toInstant().toEpochMilli(), meal.occurredAtEpochMillis)
    }
}
