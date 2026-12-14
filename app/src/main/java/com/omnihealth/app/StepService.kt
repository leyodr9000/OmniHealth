package com.omnihealth.app

import android.app.*
import android.content.Intent
import android.hardware.*
import android.os.*
import androidx.core.app.NotificationCompat
import androidx.room.withTransaction
import kotlinx.coroutines.channels.Channel
import com.omnihealth.app.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.*

internal class StepCounterDelta {
    private var baseline:Long?=null
    private var timestamp=Long.MIN_VALUE

    // The first event is cumulative since boot, not a daily total.
    fun accept(value:Long, nanos:Long):Long {
        if(value<0 || nanos<=timestamp) return 0
        timestamp=nanos
        val previous=baseline
        baseline=value
        return if(previous!=null && value>previous) value-previous else 0L
    }
}

open class StepService : Service(), SensorEventListener {
    companion object {
        const val CHANNEL="daily-steps"
        private const val ID=4231
        private const val STOP="com.omnihealth.app.STOP_STEPS"
        internal val running=MutableStateFlow(false)
        internal val issue=MutableStateFlow<String?>(null)
    }
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val delta=StepCounterDelta()
    private val manager by lazy { getSystemService(SensorManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val database by lazy { applicationContext.omniDatabase() }
    private val dao by lazy { database.stepCountDao() }
    private val pending by lazy { StepWindow(ContinuousSteps.session(this)) }
    private var scheduled:Job?=null
    private var nextFlush=Long.MAX_VALUE
    private var lastEvent=Long.MIN_VALUE
    private val queue=Channel<StepWrite>(Channel.UNLIMITED)
    override fun onCreate() {
        super.onCreate()
        // A graceful stop closes the queue after its last batch; let the writer finish.
        CoroutineScope(Dispatchers.IO).launch {
            try {
                for(batch in queue) database.withTransaction {
                    val previous=dao.localForDate(batch.entry.localDate)
                    batch.merge(previous)?.let { dao.upsert(it) }
                }
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { withContext(Dispatchers.Main) { fail("步数保存失败，已停止记录") } }
        }
    }
    private var observing:Job?=null

    override fun onBind(intent:Intent?) : IBinder? = null
    protected open fun registerStepSensor():Boolean =
        listOf(Sensor.TYPE_STEP_COUNTER,Sensor.TYPE_STEP_DETECTOR).any { type ->
            val target=manager.getDefaultSensor(type) ?: return@any false
            manager.registerListener(this,target,SensorManager.SENSOR_DELAY_NORMAL,5_000_000) ||
                manager.registerListener(this,target,SensorManager.SENSOR_DELAY_NORMAL)
        }

    override fun onStartCommand(intent:Intent?, flags:Int, startId:Int):Int {
        if(intent?.action==STOP) ContinuousSteps.setEnabled(this,false)
        if(!ContinuousSteps.enabled(this) || !hasStepPermission(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if(running.value) return START_STICKY
        try {
            notifications.createNotificationChannel(NotificationChannel(CHANNEL,"本机计步",NotificationManager.IMPORTANCE_LOW).apply {
                description="显示今日步数和停止按钮"
                setShowBadge(false)
            })
            startForeground(ID,notification(null))
            if(!registerStepSensor()) return fail("当前无法启动计步传感器")
            issue.value=null
            running.value=true
            observing=scope.launch {
                var date: LocalDate?=null
                var collector:Job?=null
                while(isActive) {
                    if(!hasStepPermission(this@StepService)) {
                        fail("身体活动权限已撤回")
                        break
                    }
                    val today=LocalDate.now()
                    if(today!=date) {
                        date=today
                        collector?.cancel()
                        collector=launch {
                            dao.observeByDate(today.toString()).map { summarizeStepSources(it).localSteps ?: 0L }
                                .distinctUntilChanged().catch { fail("无法读取步数") }.collect { steps ->
                                    if(hasStepPermission(this@StepService)) {
                                        runCatching { notifications.notify(ID,notification(steps)) }
                                    } else fail("身体活动权限已撤回")
                                }
                        }
                    }
                    delay(60_000L)
                }
            }
        } catch(_:RuntimeException) { return fail("无法启动后台计步，请检查身体活动权限") }
        return START_STICKY
    }
    private fun fail(reason:String):Int {
        issue.value=reason
        stopSelf()
        return START_NOT_STICKY
    }
    private fun notification(steps:Long?):Notification {
        val flags=PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),flags)
        val stop=PendingIntent.getService(this,1,Intent(this,StepService::class.java).setAction(STOP),flags)
        return NotificationCompat.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_steps)
            .setContentTitle(if(steps==null) "正在开启本机计步" else "今日已走 ${formatSteps(steps)}")
            .setContentText("本机计步中 · 点按查看详情").setContentIntent(open)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setSilent(true).setOngoing(true)
            .setOnlyAlertOnce(true).setShowWhen(false)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0,"停止计步",stop).build()
    }
    override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int) = Unit
    override fun onSensorChanged(event:SensorEvent) {
        if(!running.value) return
        if(!hasStepPermission(this)) {
            fail("身体活动权限已撤回")
            return
        }
        val raw=event.values.firstOrNull()?.takeIf { it.isFinite() && it>=0 } ?: return
        if(event.timestamp<=lastEvent) return
        val first=lastEvent==Long.MIN_VALUE
        lastEvent=event.timestamp
        val counter=event.sensor.type==Sensor.TYPE_STEP_COUNTER
        val count=if(counter) delta.accept(raw.toLong(),event.timestamp)
            else if(raw==1f) 1L else 0L
        if(count<=0L && !(first && counter)) return
        val elapsed=(SystemClock.elapsedRealtimeNanos()-event.timestamp).coerceAtLeast(0L)
        val entry=localStepSnapshot(count,Instant.now().minusNanos(elapsed),ZoneId.systemDefault())
        val now=SystemClock.elapsedRealtime()
        pending.offer(entry,if(counter) raw.toLong() else null,now,ContinuousSteps.foreground)?.let { queue.trySend(it) }
        if(pending.deadline!=nextFlush) {
            scheduled?.cancel()
            nextFlush=pending.deadline
            scheduled=scope.launch {
                delay((nextFlush-now).coerceAtLeast(1))
                pending.drain()?.let { queue.trySend(it) }
                nextFlush=Long.MAX_VALUE
            }
        }
    }
    override fun onDestroy() {
        manager.unregisterListener(this)
        if(lastEvent!=Long.MIN_VALUE) pending.drain()?.let { queue.trySend(it) }
        queue.close()
        running.value=false
        scope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
