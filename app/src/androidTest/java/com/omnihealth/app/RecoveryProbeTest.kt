package com.omnihealth.app

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.omnihealth.app.domain.*
import java.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Orchestrated by the archive's run-probes.ps1 on a disposable emulator. */
class RecoveryProbeTest {
    @Test fun phase() {
        val stage=InstrumentationRegistry.getArguments().getString("r4")
        assumeTrue(stage!=null && Build.FINGERPRINT.contains("emu"))
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        check(ctx.packageName=="com.omnihealth.app.studio")
        val dao=ctx.omniDatabase().trainingDao()
        fun marker(detail:String)=Log.i("OmniR4","stage=$stage pid="+Process.myPid()+" "+detail)
        fun hold() { Thread.sleep(60000); error("Host did not interrupt probe") }
        runBlocking {
            when(stage) {
                "running","paused" -> {
                    check(dao.countActive()==0)
                    val time=Instant.now().minusSeconds(45)
                    val start=startTraining("r4-"+stage,time,ZoneOffset.UTC)
                    val row=if(stage=="paused") pauseTraining(start,time.plusSeconds(15)) else start
                    check(dao.insertIfNoActive(row).inserted)
                    ActivityScenario.launch(MainActivity::class.java).use {
                        marker("READY committed elapsed="+elapsedTrainingSeconds(row,Instant.now()))
                        hold()
                    }
                }
                "check-running","check-paused" -> {
                    val row=checkNotNull(dao.observeActive().first())
                    check(row.title=="r4-"+stage.removePrefix("check-"))
                    check(dao.countActive()==1)
                    val now=Instant.now()
                    val seconds=elapsedTrainingSeconds(row,now)
                    if(stage=="check-paused") {
                        check(seconds==15L)
                        val resumed=resumeTraining(row,now)
                        check(dao.updateWithoutCreatingDuplicateActive(resumed,row))
                        val done=finishTraining(resumed,now.plusSeconds(5))
                        check(done.durationSeconds==20L)
                        check(dao.updateWithoutCreatingDuplicateActive(done,resumed))
                    } else {
                        check(seconds>=47)
                        check(dao.updateWithoutCreatingDuplicateActive(finishTraining(row,now),row))
                    }
                    check(dao.countActive()==0)
                    marker("PASS restored="+seconds+" finished="+dao.getById(row.id)?.durationSeconds)
                }
                else -> ActivityScenario.launch(MainActivity::class.java).use {
                    val intent=Intent(ctx,if(stage=="no-sensor") StepService::class.java else LifecycleProbeService::class.java)
                    val nm=ctx.getSystemService(NotificationManager::class.java)
                    fun visible()=nm.activeNotifications.any { it.id==4231 }
                    suspend fun awaitState(condition:()->Boolean)=withTimeout(8000L) { while(!condition()) delay(50) }
                    ContinuousSteps.setEnabled(ctx,true)
                    if(stage=="denied") {
                        check(!hasStepPermission(ctx))
                        ctx.startService(intent)
                        delay(1200)
                        check(!StepService.running.value && !visible())
                        marker("PASS denied inactive")
                    } else {
                        check(hasStepPermission(ctx))
                        ctx.startForegroundService(intent)
                        if(stage=="no-sensor") {
                            awaitState { StepService.issue.value?.contains("传感器")==true && !visible() }
                            check(!StepService.running.value)
                            marker("PASS no sensor stopped")
                        } else {
                            awaitState { StepService.running.value }
                            if(stage=="silent") check(!nm.areNotificationsEnabled()) else awaitState { visible() }
                            marker("READY active notifications="+nm.areNotificationsEnabled())
                            if(stage=="revoke") hold()
                            if(stage=="stop-action") ctx.startService(intent.setAction("com.omnihealth.app.STOP_STEPS"))
                            else check(ctx.stopService(intent))
                            awaitState { !StepService.running.value && !visible() }
                            if(stage=="stop-action") check(!ContinuousSteps.enabled(ctx))
                            marker("PASS stopped")
                        }
                    }
                }
            }
        }
    }
}
