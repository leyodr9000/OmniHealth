package com.omnihealth.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class WeatherNowTest {
    @Test fun coordinatesAreRoundedToApproximateArea() {
        assertEquals(31.2, weatherCoarseCoordinate(31.234), 0.00001)
        assertEquals(-122.4, weatherCoarseCoordinate(-122.36), 0.00001)
    }
    @Test fun locationAgeRespectsBoundariesAndRejectsInvalidTimestamps() {
        val now = 10_000_000_000_000L
        val tenMinutes = 600_000_000_000L
        val twoHours = 7_200_000_000_000L
        assertTrue(weatherLocationAgeAccepted(now, now - tenMinutes, tenMinutes))
        assertFalse(weatherLocationAgeAccepted(now, now - tenMinutes - 1, tenMinutes))
        assertTrue(weatherLocationAgeAccepted(now, now - twoHours, twoHours))
        assertFalse(weatherLocationAgeAccepted(now, now - twoHours - 1, twoHours))
        assertFalse(weatherLocationAgeAccepted(now, now + 1, twoHours))
        assertFalse(weatherLocationAgeAccepted(now, 0, twoHours))
    }
    @Test fun knownWeatherCodesHaveReadableDescriptions() {
        assertEquals("晴朗", weatherDescription(0))
        assertEquals("下雨", weatherDescription(80))
        assertEquals("下雪", weatherDescription(71))
        assertEquals("天气", weatherDescription(-1))
    }
}
