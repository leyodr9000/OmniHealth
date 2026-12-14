package com.omnihealth.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.omnihealth.app.data.OmniDatabase
import com.omnihealth.app.domain.*
import java.time.*
import kotlinx.coroutines.runBlocking
import org.junit.Test

class TrainingLifecycleTest {
    private val t=Instant.parse("2026-12-13T12:00:00Z")
    private val start=startTraining("walk",t,ZoneOffset.UTC)
    private fun testDb()=Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),OmniDatabase::class.java).build()

    @Test fun delayedFinishCannotRewriteCompletedDuration()=runBlocking {
        val db=testDb()
        try {
            val dao=db.trainingDao()
            val active=dao.insertIfNoActive(start).session
            check(dao.updateWithoutCreatingDuplicateActive(finishTraining(active,t.plusSeconds(60))))
            check(!dao.updateWithoutCreatingDuplicateActive(finishTraining(active,t.plusSeconds(90))))
            check(dao.getById(active.id)?.durationSeconds==60L)
        } finally { db.close() }
    }
    @Test fun delayedFinishCannotOverwriteReusedId()=runBlocking {
        val db=testDb()
        try {
            val dao=db.trainingDao()
            val active=dao.insertIfNoActive(start).session
            dao.deleteById(active.id)
            val replacement=startTraining("run",t.plusSeconds(120),ZoneOffset.UTC).copy(id=active.id)
            dao.insert(replacement)
            check(!dao.updateWithoutCreatingDuplicateActive(finishTraining(active,t.plusSeconds(180))))
            check(dao.getActive()==replacement)
        } finally { db.close() }
    }
    @Test fun finishMustPreserveCurrentPause()=runBlocking {
        val db=testDb()
        try {
            val dao=db.trainingDao()
            val active=dao.insertIfNoActive(start).session
            val paused=pauseTraining(active,t.plusSeconds(10))
            check(dao.updateWithoutCreatingDuplicateActive(paused))
            check(!dao.updateWithoutCreatingDuplicateActive(finishTraining(active,t.plusSeconds(80))))
            check(dao.updateWithoutCreatingDuplicateActive(finishTraining(paused,t.plusSeconds(80))))
            check(dao.getById(active.id)?.durationSeconds==10L)
        } finally { db.close() }
    }
    @Test fun cannotFinishBeforeStoredPause() {
        val paused=pauseTraining(start,t.plusSeconds(90))
        check(runCatching { finishTraining(paused,t.plusSeconds(60)) }.isFailure)
    }
    @Test fun restoredPauseStaysFrozen() {
        val paused=pauseTraining(start,t.plusSeconds(22))
        check(elapsedTrainingSeconds(paused,t.plusSeconds(86400))==22L)
    }
}
