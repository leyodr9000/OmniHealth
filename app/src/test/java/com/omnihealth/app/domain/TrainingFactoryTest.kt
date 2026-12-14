package com.omnihealth.app.domain

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class TrainingFactoryTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val start = Instant.parse("2026-12-10T12:00:00Z")

    @Test fun activeTrainingLoadStateDistinguishesUnknownFromLoadedEmptyOrActive() {
        val unknown = ActiveTrainingLoadState(loaded = false, session = null)
        val loadedEmpty = activeTrainingLoadState(null)
        val session = startTraining("训练", start, zone)
        val loadedActive = activeTrainingLoadState(session)

        assertFalse(unknown.loaded)
        assertNull(unknown.session)
        assertFalse(canStartTraining(unknown, isToday = true, actionPending = false))
        assertTrue(loadedEmpty.loaded)
        assertNull(loadedEmpty.session)
        assertTrue(canStartTraining(loadedEmpty, isToday = true, actionPending = false))
        assertFalse(canStartTraining(loadedEmpty, isToday = false, actionPending = false))
        assertFalse(canStartTraining(loadedEmpty, isToday = true, actionPending = true))
        assertTrue(loadedActive.loaded)
        assertEquals(session, loadedActive.session)
        assertFalse(canStartTraining(loadedActive, isToday = true, actionPending = false))
        assertEquals(session, activeTrainingForDisplay(unknown, session))
        assertNull(activeTrainingForDisplay(loadedEmpty, null))
        assertEquals(session, activeTrainingForDisplay(loadedActive, null))
    }

    @Test fun timerCapturesDateAndElapsedAcrossRestart() {
        val session = startTraining("  跑步  ", start, zone)
        assertEquals("跑步", session.title)
        assertEquals("2026-12-10", session.localDate)
        assertEquals("Asia/Shanghai", session.timeZoneId)
        assertNull(session.endedAtEpochMillis)
        assertEquals(90L, elapsedTrainingSeconds(session, start.plusSeconds(90)))
        val ended = finishTraining(session, start.plusSeconds(90))
        assertEquals(90L, ended.durationSeconds)
        assertEquals(TrainingSummary(1, 90, ended), summarizeTraining(listOf(ended)))
    }

    @Test fun crossMidnightSessionRemainsGroupedByStartDate() {
        val started = startTraining("夜间训练", start, zone)
        val finished = finishTraining(started, start.plusSeconds(6 * 60 * 60))

        assertEquals("2026-12-10", finished.localDate)
        assertEquals("2026-12-11", Instant.ofEpochMilli(finished.endedAtEpochMillis!!).atZone(zone).toLocalDate().toString())
    }

    @Test fun rejectsBlankAndZeroLengthAndDoubleFinish() {
        assertThrows(IllegalArgumentException::class.java) { startTraining("  ", start, zone) }
        val session = startTraining("运动", start, zone)
        assertThrows(IllegalArgumentException::class.java) { finishTraining(session, start) }
        val ended = finishTraining(session, start.plusSeconds(1))
        assertThrows(IllegalArgumentException::class.java) { finishTraining(ended, start.plusSeconds(2)) }
    }

    @Test fun pausesAndResumesExcludePausedIntervalsFromElapsedAndFinishedDuration() {
        val session = startTraining("跑步", start, zone)
        val firstPause = pauseTraining(session, start.plusSeconds(30))
        assertEquals(30L, elapsedTrainingSeconds(firstPause, start.plusSeconds(60)))
        val resumed = resumeTraining(firstPause, start.plusSeconds(90))
        assertEquals(60_000L, resumed.totalPausedMillis)
        assertEquals(60L, elapsedTrainingSeconds(resumed, start.plusSeconds(120)))
        val secondPause = pauseTraining(resumed, start.plusSeconds(150))
        val resumedAgain = resumeTraining(secondPause, start.plusSeconds(180))
        val finished = finishTraining(resumedAgain, start.plusSeconds(240))
        assertEquals(90_000L, finished.totalPausedMillis)
        assertEquals(150L, finished.durationSeconds)
        assertNull(finished.pausedAtEpochMillis)
    }

    @Test fun finishingWhilePausedCountsActiveTimeOnlyAndClearsPauseMarker() {
        val session = pauseTraining(startTraining("训练", start, zone), start.plusSeconds(30))
        val finished = finishTraining(session, start.plusSeconds(60))
        assertEquals(30L, finished.durationSeconds)
        assertEquals(30_000L, finished.totalPausedMillis)
        assertNull(finished.pausedAtEpochMillis)
    }

    @Test fun rejectsInvalidPauseResumeTransitions() {
        val session = startTraining("训练", start, zone)
        assertThrows(IllegalArgumentException::class.java) { resumeTraining(session, start.plusSeconds(1)) }
        val paused = pauseTraining(session, start.plusSeconds(1))
        assertThrows(IllegalArgumentException::class.java) { pauseTraining(paused, start.plusSeconds(2)) }
        assertThrows(IllegalArgumentException::class.java) { resumeTraining(paused, start) }
        val ended = finishTraining(resumeTraining(paused, start.plusSeconds(2)), start.plusSeconds(3))
        assertThrows(IllegalArgumentException::class.java) { pauseTraining(ended, start.plusSeconds(4)) }
    }

    @Test fun durationFormatsAndRunningSessionsAreNotCountedAsCompleted() {
        val session = startTraining("训练", start, zone)
        assertEquals("01:01", formatTrainingDuration(61))
        assertEquals("1:01:01", formatTrainingDuration(3661))
        assertEquals(TrainingSummary(0, 0, null), summarizeTraining(listOf(session)))
    }
}
