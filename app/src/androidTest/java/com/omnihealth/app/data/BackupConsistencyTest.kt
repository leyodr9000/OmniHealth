package com.omnihealth.app.data

import com.omnihealth.app.domain.*
import java.time.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BackupConsistencyTest {
    private val day = "2026-12-31"
    private val zone = ZoneId.of("Asia/Shanghai")
    private val start = LocalDate.parse(day).atTime(23, 59).atZone(zone).toInstant()
    private val t = start.toEpochMilli()
    private val training = TrainingRecordV1("散步", t, t+120999, 90, null, 30000, day, zone.id, "MANUAL_TIMER")
    private val steps = StepsRecordV1(321, t, day, zone.id, "LOCAL_SENSOR")
    private val backup = UserRecordsBackupV1(t+30000000,
        listOf(MealRecordV1("米饭", "半碗", "晚餐", t, day, zone.id, null, "NOT_ESTIMATED")),
        listOf(HydrationRecordV1(250,t,day,zone.id,"MANUAL")),
        listOf(WeightRecordV1(61.5,t,day,zone.id,"MANUAL")),
        listOf(MoodRecordV1(4,"平静",t,day,zone.id,"MANUAL")),
        listOf(HeartRateRecordV1(70,t,day,zone.id,"MANUAL")),
        listOf(steps), listOf(SleepRecordV1(t,t+28800000,480,day,zone.id,"MANUAL")),listOf(training))
    private val codec = UserRecordsBackupCodecV1
    private fun rejectTraining(field:String,value:Long) {
        val obj = JSONObject(codec.encode(backup))
        obj.getJSONObject("records").getJSONArray("trainingSessions").getJSONObject(0).put(field,value)
        assertThrows(IllegalArgumentException::class.java) { codec.decode(obj.toString()) }
    }
    @Test fun rejectsInflatedDuration() = rejectTraining("durationSeconds",99999)
    @Test fun rejectsIgnoredPause() = rejectTraining("durationSeconds",120)
    @Test fun rejectsPauseOnCompletedSession() = rejectTraining("pausedAtEpochMillis",t+80000)
    @Test fun rejectsDuplicateDailySteps() {
        val obj=JSONObject(codec.encode(backup))
        val rows=obj.getJSONObject("records").getJSONArray("steps")
        rows.put(rows.getJSONObject(0))
        obj.getJSONObject("counts").put("steps",2)
        assertThrows(IllegalArgumentException::class.java) { codec.decode(obj.toString()) }
    }
    @Test fun eightTypesRoundTrip() {
        val json=codec.encode(backup)
        assertEquals(backup,codec.decode(json))
        assertEquals(json.toByteArray().size,codec.measureUtf8Bytes(backup))
    }
    @Test fun repeatedDrinksRemainSeparate() {
        val two=backup.copy(hydration=backup.hydration+backup.hydration)
        assertEquals(500,codec.decode(codec.encode(two)).hydration.sumOf { it.volumeMl })
    }
    @Test fun pausedSessionRoundTrip() {
        val active=training.copy(endedAtEpochMillis=null,durationSeconds=null,pausedAtEpochMillis=t+90000)
        val pending=backup.copy(trainingSessions=listOf(active))
        assertEquals(pending,codec.decode(codec.encode(pending)))
    }
    @Test fun midnightStepsUseDifferentDays() {
        val tomorrow=steps.copy(localDate="2027-01-01",occurredAtEpochMillis=t+60000,steps=1)
        val data=backup.copy(steps=listOf(steps,tomorrow))
        assertEquals(data,codec.decode(codec.encode(data)))
    }
    @Test fun manualSleepSpansLeapDay() {
        val d=LocalDate.of(2024,2,29)
        val sleep=newSleepEntry(d,LocalTime.of(23,45),d.plusDays(1),LocalTime.of(7,15),zone)
        assertEquals("2024-02-29",sleep.sleepDate)
        assertEquals(450L,sleep.durationMinutes)
    }
    @Test fun yearBoundaryPauseIsExcluded() {
        val initial=startTraining("散步",start,zone)
        val resumed=resumeTraining(pauseTraining(initial,start.plusSeconds(45)),start.plusSeconds(75))
        val done=finishTraining(resumed,start.plusMillis(120999))
        assertEquals(day,done.localDate)
        assertEquals(90L,summarizeTraining(listOf(done)).durationSeconds)
    }
}
