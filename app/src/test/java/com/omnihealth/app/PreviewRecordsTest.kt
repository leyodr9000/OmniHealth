package com.omnihealth.app

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewRecordsTest {
    private val anchor = LocalDate.of(2026, 12, 13)

    @Test fun mealsAreStableLocalAndLimitedToFourteenDays() {
        val today = PreviewRecords.meals(anchor, anchor)
        assertEquals(6, today.size)
        assertEquals(today, PreviewRecords.meals(anchor, anchor))
        assertEquals(6, today.map { it.id }.distinct().size)
        assertTrue(today.all { it.id < 0L })
        assertEquals(setOf("早餐", "午餐", "晚餐", "加餐"), today.map { it.mealType }.toSet())
        assertTrue(today.zipWithNext().all { (a, b) -> a.occurredAtEpochMillis >= b.occurredAtEpochMillis })
        assertTrue(today.all { item ->
            java.time.Instant.ofEpochMilli(item.occurredAtEpochMillis).atZone(ZoneId.of(item.timeZoneId)).toLocalDate() == anchor
        })
        assertTrue(today.any { it.title.length >= 14 })
        assertTrue(today.any { it.caloriesKcal == null })
        assertTrue(today.any { it.note == "AI 估算，已核对" })
        assertEquals(3, PreviewRecords.meals(anchor.minusDays(1), anchor).size)
        assertTrue(PreviewRecords.meals(anchor.minusDays(2), anchor).isEmpty())
        assertTrue(PreviewRecords.meals(anchor.plusDays(1), anchor).isEmpty())
        assertTrue(PreviewRecords.meals(anchor.minusDays(14), anchor).isEmpty())
        assertTrue(PreviewRecords.meals(anchor.minusDays(3), anchor).size != PreviewRecords.meals(anchor.minusDays(4), anchor).size)
        assertFalse(PreviewRecords.meals(anchor.minusDays(3), anchor).isEmpty())
        assertTrue(PreviewRecords.meals(anchor.minusDays(4), anchor).isNotEmpty())
    }

    @Test fun metricSeriesAreSevenDaysAndMealCountsMatchMealExamples() {
        val end = anchor
        val meals = PreviewRecords.values(0, end, anchor)
        assertEquals(7, meals.size)
        assertEquals(listOf(null, 3.0, 6.0), meals.takeLast(3))
        for (i in meals.indices) {
            val date = end.minusDays(6L - i)
            val count = PreviewRecords.meals(date, anchor).size.takeIf { it > 0 }?.toDouble()
            assertEquals(count, meals[i])
        }
        for (metric in 1..3) {
            val values = PreviewRecords.values(metric, end, anchor)
            assertEquals(7, values.size)
            assertTrue(values.filterNotNull().distinct().size > 1)
            assertTrue(values.any { it == null })
        }
        assertTrue(PreviewRecords.values(0, end.plusDays(8), anchor).all { it == null })
        assertTrue(PreviewRecords.values(9, end, anchor).all { it == null })
    }
}

