package com.omnihealth.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrainingDaoTest {
    @Test fun onlyOneConcurrentStartCanCreateAnActiveSession() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, OmniDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.trainingDao()
            val candidates = (1L..8L).map { index ->
                TrainingSession(
                    title = "Synthetic training $index",
                    startedAtEpochMillis = index,
                    localDate = "2026-12-11",
                    timeZoneId = "UTC",
                )
            }
            val outcomes = coroutineScope {
                candidates.map { candidate ->
                    async(Dispatchers.IO) { dao.insertIfNoActive(candidate) }
                }.map { it.await() }
            }
            assertEquals(1, outcomes.count { it.inserted })
            val active = database.trainingDao().observeActive().first()
            assertNotNull(active)
            assertEquals(setOf(active?.id), outcomes.filterNot { it.inserted }.map { it.session.id }.toSet())
            assertEquals(1, dao.countActive())
        } finally {
            database.close()
        }
    }

    @Test fun updatingCompletedSessionBackToActiveIsRejectedWhenAnotherSessionIsActive() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, OmniDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.trainingDao()
            val active = TrainingSession(title = "Active", startedAtEpochMillis = 1, localDate = "2026-12-11", timeZoneId = "UTC")
            val completed = TrainingSession(title = "Completed", startedAtEpochMillis = 2, endedAtEpochMillis = 3, durationSeconds = 1, localDate = "2026-12-11", timeZoneId = "UTC")
            val activeId = dao.insert(active)
            val completedId = dao.insert(completed)

            val updated = dao.updateWithoutCreatingDuplicateActive(completed.copy(id = completedId, endedAtEpochMillis = null, durationSeconds = null))

            assertTrue(!updated)
            assertEquals(activeId, dao.getActive()?.id)
            assertEquals(1, dao.countActive())
        } finally {
            database.close()
        }
    }

    @Test fun staleUpdateAndRestoreDoNotReportSuccessOrReplaceExistingRows() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, OmniDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.trainingDao()
            val missing = TrainingSession(id = 700, title = "Missing", startedAtEpochMillis = 1, endedAtEpochMillis = 2, durationSeconds = 1, localDate = "2026-12-11", timeZoneId = "UTC")
            assertTrue(!dao.updateWithoutCreatingDuplicateActive(missing))

            val completed = missing.copy(id = 0, title = "Completed")
            val id = dao.insert(completed)
            val snapshot = completed.copy(id = id)
            assertTrue(dao.updateWithoutCreatingDuplicateActive(snapshot.copy(title = "Edited")))
            val newer = snapshot.copy(title = "Newer")
            dao.deleteById(id)
            val replacementId = dao.insert(newer)
            assertEquals(id, replacementId)
            assertTrue(!dao.restoreCompleted(snapshot))
            assertEquals("Newer", dao.getById(id)?.title)
        } finally {
            database.close()
        }
    }

    @Test fun deletingMissingTrainingReturnsZeroAffectedRows() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, OmniDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.trainingDao()
            val id = dao.insert(TrainingSession(title = "Completed", startedAtEpochMillis = 1, endedAtEpochMillis = 2, durationSeconds = 1, localDate = "2026-12-11", timeZoneId = "UTC"))
            assertEquals(1, dao.deleteById(id))
            assertEquals(0, dao.deleteById(id))
        } finally {
            database.close()
        }
    }

    @Test fun restoreRejectsActiveSnapshot() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, OmniDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.trainingDao()
            val active = TrainingSession(title = "Active", startedAtEpochMillis = 1, localDate = "2026-12-11", timeZoneId = "UTC")
            dao.insert(active)
            val restored = dao.restoreCompleted(active.copy(id = 99))
            assertTrue(!restored)
            assertEquals(1, dao.countActive())
        } finally {
            database.close()
        }
    }

    @Test fun existingActiveSessionRejectsAnotherStart() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, OmniDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.trainingDao()
            val existing = TrainingSession(
                title = "Existing synthetic session",
                startedAtEpochMillis = 1,
                localDate = "2026-12-11",
                timeZoneId = "UTC",
            )
            val existingId = dao.insert(existing)
            val accepted = dao.insertIfNoActive(existing.copy(id = 0, title = "Second synthetic session"))
            assertTrue(!accepted.inserted)
            assertEquals(existingId, accepted.session.id)
            assertEquals(1, dao.countActive())
        } finally {
            database.close()
        }
    }
}
