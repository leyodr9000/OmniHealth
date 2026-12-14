package com.omnihealth.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.omnihealth.app.data.OmniDatabase
import com.omnihealth.app.domain.*
import java.time.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test

class StepBatchTest {
    @Test fun counterBatchesRemainSeparateByDayAndSource()=runBlocking {
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(ctx,OmniDatabase::class.java).build()
        try {
            val dao=db.stepCountDao()
            val zone=ZoneOffset.UTC
            val now=Instant.parse("2026-12-12T23:59:57Z")
            val entry=localStepSnapshot(17,now,zone)
            dao.upsert(entry.copy(source="HEALTH_CONNECT",steps=120))
            dao.recordStep(entry)
            dao.recordStep(localStepSnapshot(11,now.plusSeconds(1),zone))
            dao.recordStep(localStepSnapshot(4,now.plusSeconds(6),zone))
            val yesterday=summarizeStepSources(dao.observeByDate("2026-12-12").first())
            check(yesterday.localSteps==28L && yesterday.healthConnectSteps==120L && yesterday.totalSteps==28L)
            check(dao.observeByDate("2026-12-13").first().single().steps==4L)
        } finally { db.close() }
    }
}
