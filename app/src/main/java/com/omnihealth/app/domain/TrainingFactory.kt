package com.omnihealth.app.domain

import com.omnihealth.app.data.TrainingSession
import java.time.Instant
import java.time.ZoneId

data class TrainingSummary(val completedCount: Int, val durationSeconds: Long, val latest: TrainingSession?)

data class ActiveTrainingLoadState(val loaded: Boolean, val session: TrainingSession?)

fun activeTrainingLoadState(session: TrainingSession?): ActiveTrainingLoadState =
    ActiveTrainingLoadState(loaded = true, session = session)

fun canStartTraining(state: ActiveTrainingLoadState, isToday: Boolean, actionPending: Boolean): Boolean =
    state.loaded && state.session == null && isToday && !actionPending

fun activeTrainingForDisplay(state: ActiveTrainingLoadState, raceResolved: TrainingSession?): TrainingSession? =
    state.session ?: raceResolved

fun startTraining(title: String, instant: Instant, zone: ZoneId): TrainingSession {
    require(title.isNotBlank()) { "Training title is required" }
    return TrainingSession(
        title = title.trim().take(80),
        startedAtEpochMillis = instant.toEpochMilli(),
        localDate = instant.atZone(zone).toLocalDate().toString(),
        timeZoneId = zone.id,
    )
}

fun finishTraining(session: TrainingSession, instant: Instant): TrainingSession {
    require(session.endedAtEpochMillis == null) { "Training session already ended" }
    val endedAt = instant.toEpochMilli()
    require(session.pausedAtEpochMillis == null || endedAt >= session.pausedAtEpochMillis) {
        "Finish cannot precede the current pause"
    }
    val pausedMillis = session.totalPausedMillis + (session.pausedAtEpochMillis?.let { (endedAt - it).coerceAtLeast(0) } ?: 0)
    val elapsed = ((endedAt - session.startedAtEpochMillis - pausedMillis).coerceAtLeast(0)) / 1000
    require(elapsed >= 1) { "Training duration must be at least one second" }
    return session.copy(
        endedAtEpochMillis = endedAt,
        durationSeconds = elapsed,
        pausedAtEpochMillis = null,
        totalPausedMillis = pausedMillis,
    )
}

fun pauseTraining(session: TrainingSession, instant: Instant): TrainingSession {
    require(session.endedAtEpochMillis == null) { "Training session already ended" }
    require(session.pausedAtEpochMillis == null) { "Training session already paused" }
    val pausedAt = instant.toEpochMilli()
    require(pausedAt >= session.startedAtEpochMillis) { "Pause cannot precede training start" }
    return session.copy(pausedAtEpochMillis = pausedAt)
}

fun resumeTraining(session: TrainingSession, instant: Instant): TrainingSession {
    require(session.endedAtEpochMillis == null) { "Training session already ended" }
    val pausedAt = requireNotNull(session.pausedAtEpochMillis) { "Training session is not paused" }
    val resumedAt = instant.toEpochMilli()
    require(resumedAt >= pausedAt) { "Resume cannot precede pause" }
    return session.copy(
        pausedAtEpochMillis = null,
        totalPausedMillis = session.totalPausedMillis + resumedAt - pausedAt,
    )
}

fun elapsedTrainingSeconds(session: TrainingSession, now: Instant): Long {
    val nowMillis = now.toEpochMilli()
    val currentPause = session.pausedAtEpochMillis?.let { (nowMillis - it).coerceAtLeast(0) } ?: 0
    return ((nowMillis - session.startedAtEpochMillis - session.totalPausedMillis - currentPause).coerceAtLeast(0)) / 1000
}

fun summarizeTraining(sessions: List<TrainingSession>): TrainingSummary {
    val completed = sessions.filter { it.endedAtEpochMillis != null && it.durationSeconds != null }
    return TrainingSummary(
        completedCount = completed.size,
        durationSeconds = completed.sumOf { it.durationSeconds!! },
        latest = completed.maxByOrNull { it.startedAtEpochMillis },
    )
}

fun formatTrainingDuration(totalSeconds: Long): String {
    val safeSeconds = totalSeconds.coerceAtLeast(0)
    val hours = safeSeconds / 3600
    val minutes = (safeSeconds % 3600) / 60
    val seconds = safeSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%02d:%02d".format(minutes, seconds)
}
