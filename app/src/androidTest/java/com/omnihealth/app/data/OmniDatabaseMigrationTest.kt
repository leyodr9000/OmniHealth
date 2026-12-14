package com.omnihealth.app.data

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OmniDatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OmniDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun v8ToV9CreatesHealthConnectStepSnapshotsAndValidatesTheRoomSchema() {
        val dbName = "migration-v8-to-v9"
        val oldDb = helper.createDatabase(dbName, 8)
        oldDb.execSQL("INSERT INTO meals (id,title,note,mealType,occurredAtEpochMillis,localDate,timeZoneId,caloriesKcal,nutritionStatus) VALUES (41,'synthetic_meal','', 'LUNCH',1000,'2026-12-10','Asia/Shanghai',NULL,'UNKNOWN')")
        oldDb.execSQL("INSERT INTO hydration_entries (id,volumeMl,occurredAtEpochMillis,localDate,timeZoneId,source) VALUES (42,400,2000,'2026-12-10','Asia/Shanghai','MANUAL')")
        oldDb.execSQL("INSERT INTO weight_entries (id,weightKg,occurredAtEpochMillis,localDate,timeZoneId,source) VALUES (43,62.4,3000,'2026-12-10','Asia/Shanghai','MANUAL')")
        oldDb.execSQL("INSERT INTO mood_entries (id,moodLevel,note,occurredAtEpochMillis,localDate,timeZoneId,source) VALUES (44,3,'synthetic',4000,'2026-12-10','Asia/Shanghai','MANUAL')")
        oldDb.execSQL("INSERT INTO heart_rate_entries (id,beatsPerMinute,occurredAtEpochMillis,localDate,timeZoneId,source) VALUES (45,72,5000,'2026-12-10','Asia/Shanghai','MANUAL')")
        oldDb.execSQL("INSERT INTO sleep_entries (id,startAtEpochMillis,endAtEpochMillis,durationMinutes,sleepDate,timeZoneId,source) VALUES (46,1000,28801000,480,'2026-12-09','Asia/Shanghai','MANUAL')")
        oldDb.execSQL("INSERT INTO training_sessions (id,title,startedAtEpochMillis,endedAtEpochMillis,durationSeconds,localDate,timeZoneId,source) VALUES (47,'synthetic_run',1000,61000,60,'2026-12-10','Asia/Shanghai','MANUAL_TIMER')")
        oldDb.close()

        val migrated = helper.runMigrationsAndValidate(dbName, 9, true, MIGRATION_8_9)
        try {
            assertEquals(1, migrated.count("SELECT * FROM meals WHERE id=41"))
            assertEquals(1, migrated.count("SELECT * FROM hydration_entries WHERE id=42 AND volumeMl=400"))
            assertEquals(1, migrated.count("SELECT * FROM weight_entries WHERE id=43 AND weightKg=62.4"))
            assertEquals(1, migrated.count("SELECT * FROM mood_entries WHERE id=44 AND moodLevel=3"))
            assertEquals(1, migrated.count("SELECT * FROM heart_rate_entries WHERE id=45 AND beatsPerMinute=72"))
            assertEquals(1, migrated.count("SELECT * FROM sleep_entries WHERE id=46 AND durationMinutes=480"))
            assertEquals(0, migrated.count("SELECT * FROM step_count_entries"))
            migrated.execSQL("INSERT INTO step_count_entries (id,steps,occurredAtEpochMillis,localDate,timeZoneId,source,sourceRecordId) VALUES (48,5000,100000,'2026-12-10','Asia/Shanghai','LOCAL_SENSOR',NULL)")
            assertEquals(1, migrated.count("SELECT * FROM step_count_entries WHERE id=48 AND steps=5000 AND source='LOCAL_SENSOR'"))
            assertEquals(1, migrated.count("SELECT * FROM training_sessions WHERE id=47 AND durationSeconds=60"))
            assertEquals(0, migrated.count("SELECT * FROM health_connect_steps"))
            migrated.execSQL("INSERT INTO health_connect_steps (id,sourceRecordId,steps,startAtEpochMillis,endAtEpochMillis,localDate,timeZoneId,source) VALUES (49,'hc-v9-synthetic',640,200000,300000,'2026-12-10','Asia/Shanghai','HEALTH_CONNECT')")
            assertEquals(1, migrated.count("SELECT * FROM health_connect_steps WHERE id=49 AND sourceRecordId='hc-v9-synthetic' AND steps=640"))
        } finally {
            migrated.close()
        }
    }

    @Test
    fun v9ToV10AddsSleepExternalIdsAndSyncWatermarksWithoutLosingManualSleep() {
        val dbName = "migration-v9-to-v10"
        val oldDb = helper.createDatabase(dbName, 9)
        oldDb.execSQL("INSERT INTO sleep_entries (id,startAtEpochMillis,endAtEpochMillis,durationMinutes,sleepDate,timeZoneId,source) VALUES (60,1000,28801000,480,'2026-12-09','Asia/Shanghai','MANUAL')")
        oldDb.close()

        val migrated = helper.runMigrationsAndValidate(dbName, 10, true, MIGRATION_9_10)
        try {
            assertEquals(1, migrated.count("SELECT * FROM sleep_entries WHERE id=60 AND sourceRecordId IS NULL AND source='MANUAL'"))
            migrated.execSQL("INSERT INTO sleep_entries (id,startAtEpochMillis,endAtEpochMillis,durationMinutes,sleepDate,timeZoneId,source,sourceRecordId) VALUES (61,2000,3602000,60,'2026-12-10','Asia/Shanghai','HEALTH_CONNECT','hc-sleep-61')")
            migrated.execSQL("INSERT INTO health_connect_sync_states (recordType,localDate,lastAttemptAtEpochMillis,lastSuccessfulSyncAtEpochMillis,status,recordCount,errorType) VALUES ('SLEEP','2026-12-10',100,100,'SUCCESS',1,NULL)")
            assertEquals(1, migrated.count("SELECT * FROM sleep_entries WHERE sourceRecordId='hc-sleep-61'"))
            assertEquals(1, migrated.count("SELECT * FROM health_connect_sync_states WHERE recordType='SLEEP' AND localDate='2026-12-10' AND status='SUCCESS'"))
        } finally {
            migrated.close()
        }
    }

    @Test
    fun v10ToV11AllowsOneSessionSourceIdAcrossLocalDays() {
        val dbName = "migration-v10-to-v11"
        val oldDb = helper.createDatabase(dbName, 10)
        oldDb.execSQL("INSERT INTO sleep_entries (id,startAtEpochMillis,endAtEpochMillis,durationMinutes,sleepDate,timeZoneId,source,sourceRecordId) VALUES (70,2000,28802000,480,'2026-12-10','Asia/Shanghai','HEALTH_CONNECT','hc-overnight-session')")
        oldDb.close()

        val migrated = helper.runMigrationsAndValidate(dbName, 11, true, MIGRATION_10_11)
        try {
            assertEquals(1, migrated.count("SELECT * FROM sleep_entries WHERE id=70 AND sourceRecordId='hc-overnight-session' AND sleepDate='2026-12-10'"))
            migrated.execSQL("INSERT INTO sleep_entries (id,startAtEpochMillis,endAtEpochMillis,durationMinutes,sleepDate,timeZoneId,source,sourceRecordId) VALUES (71,86402000,115202000,480,'2026-12-11','Asia/Shanghai','HEALTH_CONNECT','hc-overnight-session')")
            assertEquals(2, migrated.count("SELECT * FROM sleep_entries WHERE sourceRecordId='hc-overnight-session'"))

            var duplicateSameDateRejected = false
            try {
                migrated.execSQL("INSERT INTO sleep_entries (id,startAtEpochMillis,endAtEpochMillis,durationMinutes,sleepDate,timeZoneId,source,sourceRecordId) VALUES (72,3000,28803000,480,'2026-12-10','Asia/Shanghai','HEALTH_CONNECT','hc-overnight-session')")
            } catch (_: SQLiteConstraintException) {
                duplicateSameDateRejected = true
            }
            assertEquals(true, duplicateSameDateRejected)
            migrated.execSQL("INSERT INTO sleep_entries (id,startAtEpochMillis,endAtEpochMillis,durationMinutes,sleepDate,timeZoneId,source,sourceRecordId) VALUES (73,4000,28804000,480,'2026-12-10','Asia/Shanghai','MANUAL',NULL)")
            migrated.execSQL("INSERT INTO sleep_entries (id,startAtEpochMillis,endAtEpochMillis,durationMinutes,sleepDate,timeZoneId,source,sourceRecordId) VALUES (74,5000,28805000,480,'2026-12-10','Asia/Shanghai','MANUAL',NULL)")
            assertEquals(2, migrated.count("SELECT * FROM sleep_entries WHERE sourceRecordId IS NULL AND sleepDate='2026-12-10'"))
        } finally {
            migrated.close()
        }
    }

    @Test
    fun v11ToV12AddsPauseFieldsAndPreservesAnActiveSession() {
        val dbName = "migration-v11-to-v12"
        val oldDb = helper.createDatabase(dbName, 11)
        oldDb.execSQL("INSERT INTO training_sessions (id,title,startedAtEpochMillis,endedAtEpochMillis,durationSeconds,localDate,timeZoneId,source) VALUES (81,'synthetic_active',1000,NULL,NULL,'2026-12-11','Asia/Shanghai','MANUAL_TIMER')")
        oldDb.execSQL("INSERT INTO training_sessions (id,title,startedAtEpochMillis,endedAtEpochMillis,durationSeconds,localDate,timeZoneId,source) VALUES (82,'synthetic_done',2000,62000,60,'2026-12-11','Asia/Shanghai','MANUAL_TIMER')")
        oldDb.close()

        val migrated = helper.runMigrationsAndValidate(dbName, 12, true, MIGRATION_11_12)
        try {
            assertEquals(1, migrated.count("SELECT * FROM training_sessions WHERE id=81 AND title='synthetic_active' AND endedAtEpochMillis IS NULL AND pausedAtEpochMillis IS NULL AND totalPausedMillis=0"))
            assertEquals(1, migrated.count("SELECT * FROM training_sessions WHERE id=82 AND title='synthetic_done' AND endedAtEpochMillis=62000 AND durationSeconds=60 AND pausedAtEpochMillis IS NULL AND totalPausedMillis=0"))
        } finally {
            migrated.close()
        }
    }

    @Test
    fun v12ToV13CreatesManagedMealAttachmentMetadataWithoutChangingMeals() {
        val dbName = "migration-v12-to-v13"
        val oldDb = helper.createDatabase(dbName, 12)
        oldDb.execSQL("INSERT INTO meals (id,title,note,mealType,occurredAtEpochMillis,localDate,timeZoneId,caloriesKcal,nutritionStatus) VALUES (91,'synthetic_existing','', 'DINNER',1000,'2026-12-09','Asia/Shanghai',NULL,'UNKNOWN')")
        oldDb.close()

        val migrated = helper.runMigrationsAndValidate(dbName, 13, true, MIGRATION_12_13)
        try {
            assertEquals(1, migrated.count("SELECT * FROM meals WHERE id=91 AND title='synthetic_existing'"))
            assertEquals(0, migrated.count("SELECT * FROM meal_photo_attachments"))
            migrated.execSQL("PRAGMA foreign_keys=ON")
            migrated.execSQL("INSERT INTO meal_photo_attachments (attachmentId,mealId,storageKey,mimeType,byteLength,sha256,createdAtEpochMillis) VALUES ('synthetic-attachment',91,'synthetic-attachment.jpg','image/jpeg',3,'abc',2000)")
            assertEquals(1, migrated.count("SELECT * FROM meal_photo_attachments WHERE mealId=91 AND attachmentId='synthetic-attachment'"))
            migrated.execSQL("DELETE FROM meals WHERE id=91")
            assertEquals(0, migrated.count("SELECT * FROM meal_photo_attachments WHERE attachmentId='synthetic-attachment'"))
        } finally {
            migrated.close()
        }
    }

    @Test
    fun v13ToV14CreatesEmptyRestoreJournalAndPreservesAllBusinessAndAttachmentRows() {
        val dbName = "migration-v13-to-v14"
        val oldDb = helper.createDatabase(dbName, 13)
        oldDb.execSQL("INSERT INTO meals (id,title,note,mealType,occurredAtEpochMillis,localDate,timeZoneId,caloriesKcal,nutritionStatus) VALUES (101,'preserved_meal','note','DINNER',1000,'2026-12-11','Asia/Shanghai',550,'CONFIRMED_MANUAL')")
        oldDb.execSQL("INSERT INTO hydration_entries (id,volumeMl,occurredAtEpochMillis,localDate,timeZoneId,source) VALUES (102,350,2000,'2026-12-11','Asia/Shanghai','MANUAL')")
        oldDb.execSQL("INSERT INTO weight_entries (id,weightKg,occurredAtEpochMillis,localDate,timeZoneId,source) VALUES (103,63.2,3000,'2026-12-11','Asia/Shanghai','MANUAL')")
        oldDb.execSQL("INSERT INTO mood_entries (id,moodLevel,note,occurredAtEpochMillis,localDate,timeZoneId,source) VALUES (104,4,'mood-note',4000,'2026-12-11','Asia/Shanghai','MANUAL')")
        oldDb.execSQL("INSERT INTO heart_rate_entries (id,beatsPerMinute,occurredAtEpochMillis,localDate,timeZoneId,source) VALUES (105,71,5000,'2026-12-11','Asia/Shanghai','MANUAL')")
        oldDb.execSQL("INSERT INTO sleep_entries (id,startAtEpochMillis,endAtEpochMillis,durationMinutes,sleepDate,timeZoneId,source,sourceRecordId) VALUES (106,1000,28801000,480,'2026-12-10','Asia/Shanghai','MANUAL',NULL)")
        oldDb.execSQL("INSERT INTO training_sessions (id,title,startedAtEpochMillis,endedAtEpochMillis,durationSeconds,pausedAtEpochMillis,totalPausedMillis,localDate,timeZoneId,source) VALUES (107,'preserved_training',1000,61000,60,NULL,0,'2026-12-11','Asia/Shanghai','MANUAL_TIMER')")
        oldDb.execSQL("INSERT INTO step_count_entries (id,steps,occurredAtEpochMillis,localDate,timeZoneId,source,sourceRecordId) VALUES (108,1234,6000,'2026-12-11','Asia/Shanghai','MANUAL',NULL)")
        oldDb.execSQL("INSERT INTO health_connect_steps (id,sourceRecordId,steps,startAtEpochMillis,endAtEpochMillis,localDate,timeZoneId,source) VALUES (109,'hc-preserve',450,7000,8000,'2026-12-11','Asia/Shanghai','HEALTH_CONNECT')")
        oldDb.execSQL("INSERT INTO health_connect_sync_states (recordType,localDate,lastAttemptAtEpochMillis,lastSuccessfulSyncAtEpochMillis,status,recordCount,errorType) VALUES ('STEPS','2026-12-11',9000,9000,'SUCCESS',1,NULL)")
        oldDb.execSQL("INSERT INTO meal_photo_attachments (attachmentId,mealId,storageKey,mimeType,byteLength,sha256,createdAtEpochMillis) VALUES ('preserved-attachment',101,'0123456789abcdef0123456789abcdef.jpg','image/jpeg',3,'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',10000)")
        oldDb.close()

        val migrated = helper.runMigrationsAndValidate(dbName, 14, true, MIGRATION_13_14)
        try {
            assertEquals(1, migrated.count("SELECT * FROM meals WHERE id=101 AND title='preserved_meal' AND caloriesKcal=550"))
            assertEquals(1, migrated.count("SELECT * FROM hydration_entries WHERE id=102 AND volumeMl=350"))
            assertEquals(1, migrated.count("SELECT * FROM weight_entries WHERE id=103 AND weightKg=63.2"))
            assertEquals(1, migrated.count("SELECT * FROM mood_entries WHERE id=104 AND moodLevel=4 AND note='mood-note'"))
            assertEquals(1, migrated.count("SELECT * FROM heart_rate_entries WHERE id=105 AND beatsPerMinute=71"))
            assertEquals(1, migrated.count("SELECT * FROM sleep_entries WHERE id=106 AND durationMinutes=480"))
            assertEquals(1, migrated.count("SELECT * FROM training_sessions WHERE id=107 AND title='preserved_training' AND durationSeconds=60 AND totalPausedMillis=0"))
            assertEquals(1, migrated.count("SELECT * FROM step_count_entries WHERE id=108 AND steps=1234"))
            assertEquals(1, migrated.count("SELECT * FROM health_connect_steps WHERE id=109 AND sourceRecordId='hc-preserve' AND steps=450"))
            assertEquals(1, migrated.count("SELECT * FROM health_connect_sync_states WHERE recordType='STEPS' AND localDate='2026-12-11' AND status='SUCCESS'"))
            assertEquals(1, migrated.count("SELECT * FROM meal_photo_attachments WHERE attachmentId='preserved-attachment' AND mealId=101 AND storageKey='0123456789abcdef0123456789abcdef.jpg' AND byteLength=3"))
            assertEquals(0, migrated.count("SELECT * FROM photo_restore_operations"))
            assertEquals(0, migrated.count("SELECT * FROM photo_restore_files"))
        } finally {
            migrated.close()
        }
    }

    @Test
    fun fullV1ToV14ChainPreservesTheOriginalMealAndCreatesNewTables() {
        val dbName = "migration-v1-to-v12"
        val oldDb = helper.createDatabase(dbName, 1)
        oldDb.execSQL("INSERT INTO meals (id,title,note,mealType,occurredAtEpochMillis,localDate,timeZoneId,caloriesKcal,nutritionStatus) VALUES (51,'synthetic_v1','', 'DINNER',1000,'2026-12-09','Asia/Shanghai',NULL,'UNKNOWN')")
        oldDb.close()

        val migrated = helper.runMigrationsAndValidate(
            dbName,
            14,
            true,
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
        )
        try {
            assertEquals(1, migrated.count("SELECT * FROM meals WHERE id=51 AND title='synthetic_v1'"))
            assertEquals(0, migrated.count("SELECT * FROM hydration_entries"))
            assertEquals(0, migrated.count("SELECT * FROM weight_entries"))
            assertEquals(0, migrated.count("SELECT * FROM mood_entries"))
            assertEquals(0, migrated.count("SELECT * FROM heart_rate_entries"))
            assertEquals(0, migrated.count("SELECT * FROM sleep_entries"))
            assertEquals(0, migrated.count("SELECT * FROM training_sessions"))
            assertEquals(0, migrated.count("SELECT * FROM step_count_entries"))
            assertEquals(0, migrated.count("SELECT * FROM health_connect_steps"))
            assertEquals(0, migrated.count("SELECT * FROM health_connect_sync_states"))
            assertEquals(0, migrated.count("SELECT * FROM photo_restore_operations"))
            assertEquals(0, migrated.count("SELECT * FROM photo_restore_files"))
        } finally {
            migrated.close()
        }
    }

    @Test
    fun pausedTrainingStateSurvivesDatabaseReopenAndResumesWithFrozenElapsedTime() = kotlinx.coroutines.runBlocking {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbName = "training-pause-reopen-${java.util.UUID.randomUUID()}"
        val start = java.time.Instant.parse("2026-12-11T00:00:00Z")
        try {
            context.deleteDatabase(dbName)
            val firstDb = androidx.room.Room.databaseBuilder(context, OmniDatabase::class.java, dbName).build()
            val original = com.omnihealth.app.domain.startTraining("synthetic_restart", start, java.time.ZoneId.of("Asia/Shanghai"))
            val firstPause = com.omnihealth.app.domain.pauseTraining(original, start.plusSeconds(10))
            val afterFirstResume = com.omnihealth.app.domain.resumeTraining(firstPause, start.plusSeconds(20))
            val paused = com.omnihealth.app.domain.pauseTraining(afterFirstResume, start.plusSeconds(30))
            firstDb.trainingDao().insert(paused)
            firstDb.close()

            val reopened = androidx.room.Room.databaseBuilder(context, OmniDatabase::class.java, dbName).build()
            try {
                val restored = requireNotNull(reopened.trainingDao().observeActive().first())
                assertEquals("synthetic_restart", restored.title)
                assertEquals(start.toEpochMilli(), restored.startedAtEpochMillis)
                assertEquals("2026-12-11", restored.localDate)
                assertEquals("Asia/Shanghai", restored.timeZoneId)
                assertEquals(start.plusSeconds(30).toEpochMilli(), restored.pausedAtEpochMillis)
                assertEquals(10_000L, restored.totalPausedMillis)
                assertEquals(20L, com.omnihealth.app.domain.elapsedTrainingSeconds(restored, start.plusSeconds(150)))
                val resumed = com.omnihealth.app.domain.resumeTraining(restored, start.plusSeconds(150))
                assertEquals(130_000L, resumed.totalPausedMillis)
                assertEquals(50L, com.omnihealth.app.domain.elapsedTrainingSeconds(resumed, start.plusSeconds(180)))
                assertEquals(50L, com.omnihealth.app.domain.finishTraining(resumed, start.plusSeconds(180)).durationSeconds)
            } finally {
                reopened.close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun heartRateDaoFiltersOrdersUpdatesDeletesAndRestoresRows() = kotlinx.coroutines.runBlocking {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = androidx.room.Room.inMemoryDatabaseBuilder(context, OmniDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.heartRateDao()
            val sleepDao = database.sleepDao()
            val trainingDao = database.trainingDao()
            val stepCountDao = database.stepCountDao()
            val healthConnectStepDao = database.healthConnectStepDao()
            val date = "2026-12-10"
            val first = HeartRateEntry(beatsPerMinute = 70, occurredAtEpochMillis = 1000, localDate = date, timeZoneId = "Asia/Shanghai")
            val later = HeartRateEntry(beatsPerMinute = 72, occurredAtEpochMillis = 2000, localDate = date, timeZoneId = "Asia/Shanghai")
            val otherDay = HeartRateEntry(beatsPerMinute = 80, occurredAtEpochMillis = 3000, localDate = "2026-12-11", timeZoneId = "Asia/Shanghai")
            val firstId = dao.insert(first)
            val laterId = dao.insert(later)
            dao.insert(otherDay)

            val initialRows = dao.observeByDate(date).first()
            assertEquals(listOf(72, 70), initialRows.map { it.beatsPerMinute })
            val savedFirst = initialRows.single { it.id == firstId }
            dao.update(savedFirst.copy(beatsPerMinute = 71))
            assertEquals(71, dao.observeByDate(date).first().single { it.id == firstId }.beatsPerMinute)

            val toDelete = dao.observeByDate(date).first().single { it.id == laterId }
            dao.deleteById(laterId)
            assertEquals(listOf(71), dao.observeByDate(date).first().map { it.beatsPerMinute })
            dao.restore(toDelete)
            assertEquals(listOf(72, 71), dao.observeByDate(date).first().map { it.beatsPerMinute })

            val sleepDate = "2026-12-09"
            val night = SleepEntry(startAtEpochMillis = 1000, endAtEpochMillis = 28_801_000, durationMinutes = 480, sleepDate = sleepDate, timeZoneId = "Asia/Shanghai")
            val secondNight = SleepEntry(startAtEpochMillis = 40_000_000, endAtEpochMillis = 50_000_000, durationMinutes = 166, sleepDate = "2026-12-10", timeZoneId = "Asia/Shanghai")
            val nightId = sleepDao.insert(night)
            val laterNightId = sleepDao.insert(secondNight)
            val nightRows = sleepDao.observeByDate(sleepDate).first()
            assertEquals(1, nightRows.size)
            assertEquals(480, nightRows.single().durationMinutes)
            val editedNight = nightRows.single().copy(durationMinutes = 450, endAtEpochMillis = 27_001_000)
            sleepDao.update(editedNight)
            assertEquals(450, sleepDao.observeByDate(sleepDate).first().single().durationMinutes)
            val removed = sleepDao.observeByDate(sleepDate).first().single { it.id == nightId }
            sleepDao.deleteById(nightId)
            assertEquals(0, sleepDao.observeByDate(sleepDate).first().size)
            sleepDao.restore(removed)
            assertEquals(450, sleepDao.observeByDate(sleepDate).first().single().durationMinutes)
            assertEquals(1, sleepDao.observeByDate("2026-12-10").first().count { it.id == laterNightId })

            val startAt = 1_800_000_000_000L
            val trainingId = trainingDao.insert(TrainingSession(title = "合成跑步", startedAtEpochMillis = startAt, localDate = date, timeZoneId = "Asia/Shanghai"))
            assertEquals(trainingId, trainingDao.observeActive().first()?.id)
            assertEquals(1, trainingDao.observeByDate(date).first().size)
            val running = trainingDao.observeActive().first()!!
            trainingDao.update(running.copy(endedAtEpochMillis = startAt + 60_000, durationSeconds = 60))
            assertEquals(null, trainingDao.observeActive().first())
            assertEquals(60L, trainingDao.observeByDate(date).first().single().durationSeconds)
            val completed = trainingDao.observeByDate(date).first().single()
            trainingDao.deleteById(trainingId)
            assertEquals(0, trainingDao.observeByDate(date).first().size)
            trainingDao.restore(completed)
            assertEquals(trainingId, trainingDao.observeByDate(date).first().single().id)

            val localSnapshot = StepCountEntry(
                steps = 1_000,
                occurredAtEpochMillis = 1_800_000_000_000,
                localDate = date,
                timeZoneId = "Asia/Shanghai",
                source = "LOCAL_SENSOR",
            )
            stepCountDao.upsert(localSnapshot)
            stepCountDao.upsert(localSnapshot.copy(steps = 1_500, occurredAtEpochMillis = 1_800_000_060_000))
            stepCountDao.upsert(localSnapshot.copy(steps = 2_500, localDate = "2026-12-11"))
            stepCountDao.upsert(localSnapshot.copy(steps = 4_000, source = "HEALTH_CONNECT", sourceRecordId = "synthetic-hc-day"))

            val sameDateRows = stepCountDao.observeByDate(date).first()
            assertEquals(2, sameDateRows.size)
            assertEquals(1_500L, sameDateRows.single { it.source == "LOCAL_SENSOR" }.steps)
            assertEquals(4_000L, sameDateRows.single { it.source == "HEALTH_CONNECT" }.steps)
            val nextDateRows = stepCountDao.observeByDate("2026-12-11").first()
            assertEquals(1, nextDateRows.size)
            assertEquals(2_500L, nextDateRows.single().steps)

            val hcFirst = HealthConnectStepEntry(
                sourceRecordId = "hc-record-1",
                steps = 300,
                startAtEpochMillis = 1_000,
                endAtEpochMillis = 2_000,
                localDate = date,
                timeZoneId = "Asia/Shanghai",
            )
            val hcSecond = hcFirst.copy(sourceRecordId = "hc-record-2", steps = 450, startAtEpochMillis = 3_000, endAtEpochMillis = 4_000)
            val hcOtherDate = hcFirst.copy(sourceRecordId = "hc-record-next-day", steps = 700, localDate = "2026-12-11")
            val hcBoundaryBefore = hcFirst.copy(sourceRecordId = "hc-before-window", startAtEpochMillis = 500, endAtEpochMillis = 1_500)
            val hcBoundaryAfter = hcFirst.copy(sourceRecordId = "hc-after-window", startAtEpochMillis = 3_500, endAtEpochMillis = 4_500)
            healthConnectStepDao.upsertAll(listOf(hcFirst, hcSecond, hcOtherDate, hcBoundaryBefore, hcBoundaryAfter))
            healthConnectStepDao.upsertAll(listOf(hcFirst.copy(steps = 333)))

            val hcDateRows = healthConnectStepDao.observeByDate(date).first()
            assertEquals(4, hcDateRows.size)
            assertEquals(333L, hcDateRows.single { it.sourceRecordId == "hc-record-1" }.steps)
            assertEquals(1, healthConnectStepDao.observeByDate("2026-12-11").first().size)
            healthConnectStepDao.deleteInWindow(start = 1_500, end = 3_500)
            val afterWindowDelete = healthConnectStepDao.observeByDate(date).first()
            assertEquals(setOf("hc-before-window", "hc-after-window"), afterWindowDelete.map { it.sourceRecordId }.toSet())

            val leftEdge = hcFirst.copy(sourceRecordId = "replace-left-edge", startAtEpochMillis = 5_000, endAtEpochMillis = 10_000)
            val replacedOld = hcFirst.copy(sourceRecordId = "replace-old", startAtEpochMillis = 11_000, endAtEpochMillis = 12_000)
            val rightEdge = hcFirst.copy(sourceRecordId = "replace-right-edge", startAtEpochMillis = 20_000, endAtEpochMillis = 30_000)
            healthConnectStepDao.upsertAll(listOf(leftEdge, replacedOld, rightEdge))
            val freshRow = hcFirst.copy(sourceRecordId = "replace-fresh", steps = 999, startAtEpochMillis = 12_000, endAtEpochMillis = 18_000)
            healthConnectStepDao.replaceWindow(start = 10_000, end = 20_000, entries = listOf(freshRow))
            val replacedRows = healthConnectStepDao.observeByDate(date).first()
            assertEquals(setOf("replace-left-edge", "replace-right-edge", "replace-fresh"),
                replacedRows.filter { it.sourceRecordId.startsWith("replace-") }.map { it.sourceRecordId }.toSet())
            assertEquals(999L, replacedRows.single { it.sourceRecordId == "replace-fresh" }.steps)

            sleepDao.replaceHealthConnectRange(
                date,
                listOf(SleepEntry(startAtEpochMillis = 60_000, endAtEpochMillis = 3_660_000, durationMinutes = 60, sleepDate = date, timeZoneId = "Asia/Shanghai", source = "HEALTH_CONNECT", sourceRecordId = "hc-sleep-record")),
            )
            sleepDao.replaceHealthConnectRange(
                date,
                listOf(SleepEntry(startAtEpochMillis = 60_000, endAtEpochMillis = 5_460_000, durationMinutes = 90, sleepDate = date, timeZoneId = "Asia/Shanghai", source = "HEALTH_CONNECT", sourceRecordId = "hc-sleep-record")),
            )
            val importedSleep = sleepDao.observeByDate(date).first().filter { it.source == "HEALTH_CONNECT" }
            assertEquals(1, importedSleep.size)
            assertEquals("hc-sleep-record", importedSleep.single().sourceRecordId)
            assertEquals(90L, importedSleep.single().durationMinutes)
            val nextDaySleep = SleepEntry(startAtEpochMillis = 86_460_000, endAtEpochMillis = 172_860_000, durationMinutes = 60, sleepDate = "2026-12-11", timeZoneId = "Asia/Shanghai", source = "HEALTH_CONNECT", sourceRecordId = "hc-sleep-record")
            sleepDao.replaceHealthConnectRange("2026-12-11", listOf(nextDaySleep))
            assertEquals(1, sleepDao.observeByDate(date).first().count { it.sourceRecordId == "hc-sleep-record" })
            assertEquals(1, sleepDao.observeByDate("2026-12-11").first().count { it.sourceRecordId == "hc-sleep-record" })

            val syncStateDao = database.healthConnectSyncStateDao()
            syncStateDao.recordAttempt("SLEEP", date, 100)
            assertEquals(1, syncStateDao.recordSuccessIfAttemptMatches("SLEEP", date, 100, 200, 1))
            syncStateDao.recordAttempt("SLEEP", date, 300)
            syncStateDao.recordFailureIfAttemptMatches("SLEEP", date, 300, "IOException")
            val state = syncStateDao.get("SLEEP", date)!!
            assertEquals("FAILED", state.status)
            assertEquals(300L, state.lastAttemptAtEpochMillis)
            assertEquals(200L, state.lastSuccessfulSyncAtEpochMillis)
            assertEquals(1, state.recordCount)
            assertEquals("IOException", state.errorType)
            syncStateDao.recordAttempt("SLEEP", date, 400)
            assertEquals(1, syncStateDao.recordSuccessIfAttemptMatches("SLEEP", date, 400, 500, 2))
            val recoveredState = syncStateDao.get("SLEEP", date)!!
            assertEquals("SUCCESS", recoveredState.status)
            assertEquals(400L, recoveredState.lastAttemptAtEpochMillis)
            assertEquals(500L, recoveredState.lastSuccessfulSyncAtEpochMillis)
            assertEquals(2, recoveredState.recordCount)
            assertEquals(null, recoveredState.errorType)
            syncStateDao.recordAttempt("STEPS", "2026-12-11", 600)
            syncStateDao.recordFailureIfAttemptMatches("STEPS", "2026-12-11", 600, "IOException")
            syncStateDao.recordAttempt("STEPS", "2026-12-11", 700)
            val firstRetry = syncStateDao.get("STEPS", "2026-12-11")!!
            assertEquals("RUNNING", firstRetry.status)
            assertEquals(700L, firstRetry.lastAttemptAtEpochMillis)
            assertEquals(null, firstRetry.lastSuccessfulSyncAtEpochMillis)
            assertEquals(0, firstRetry.recordCount)
            assertEquals(null, firstRetry.errorType)

            healthConnectStepDao.deleteByRecordId("hc-after-window")
            assertEquals(listOf("hc-before-window"), healthConnectStepDao.observeByDate(date).first().map { it.sourceRecordId }.filter { it.startsWith("hc-") })
        } finally {
            database.close()
        }
    }

    @Test
    fun mealUndoAfterDeletingHighestIdDoesNotReplaceLaterMeal() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, OmniDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.mealDao()
            val date = "2026-12-11"
            fun meal(title: String) = MealEntity(
                title = title,
                note = "",
                mealType = "LUNCH",
                occurredAtEpochMillis = 1_000,
                localDate = date,
                timeZoneId = "UTC",
            )
            dao.insert(meal("first"))
            val deletedId = dao.insert(meal("to-undo"))
            assertEquals(1, dao.deleteById(deletedId))
            assertEquals(0, dao.deleteById(deletedId))
            val laterId = dao.insert(meal("later"))
            assertTrue("AUTOINCREMENT id must not be reused", laterId > deletedId)

            dao.restore(meal("to-undo").copy(id = deletedId))

            val titles = dao.observeByDate(date).first().map { it.title }.toSet()
            assertEquals(setOf("first", "to-undo", "later"), titles)

            val existingId = dao.insert(meal("existing"))
            assertEquals(-1L, dao.restore(meal("stale-undo").copy(id = existingId)))
            assertEquals("existing", dao.observeByDate(date).first().single { it.id == existingId }.title)
        } finally {
            database.close()
        }
    }

    private fun SupportSQLiteDatabase.count(query: String): Int = query(query).use { cursor ->
        var rows = 0
        while (cursor.moveToNext()) rows++
        rows
    }
}
