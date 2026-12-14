package com.omnihealth.app

import android.content.*
import android.hardware.Sensor
import android.hardware.SensorManager
import android.provider.Settings
import com.omnihealth.app.data.StepCountEntry
import java.util.UUID

internal object ContinuousSteps {
    private fun prefs(ctx:Context)=ctx.getSharedPreferences("step-service",Context.MODE_PRIVATE)
    var foreground=false
    fun enabled(ctx:Context)=prefs(ctx).getBoolean("enabled",true)
    fun setEnabled(ctx:Context,on:Boolean) {
        val edit=prefs(ctx).edit().putBoolean("enabled",on)
        if(!on) edit.remove("session")
        edit.apply()
    }
    fun session(ctx:Context):String {
        val p=prefs(ctx)
        val key=p.getString("session",null) ?: UUID.randomUUID().toString().also {
            p.edit().putString("session",it).apply()
        }
        val boot=Settings.Global.getInt(ctx.contentResolver,Settings.Global.BOOT_COUNT,-1)
        return if(boot<0) UUID.randomUUID().toString() else "$boot:$key"
    }
    fun supported(ctx:Context):Boolean {
        val sm=ctx.getSystemService(SensorManager::class.java)
        return sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)!=null ||
            sm.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)!=null
    }
    fun restore(ctx:Context) {
        if(!enabled(ctx) || StepService.running.value || !hasStepPermission(ctx)) return
        try {
            if(supported(ctx)) ctx.startForegroundService(Intent(ctx,StepService::class.java))
        } catch(_:RuntimeException) {
            StepService.issue.value="后台计步未能恢复，请打开应用重试"
        }
    }
}

class StepBootReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        if(intent.action==Intent.ACTION_BOOT_COMPLETED || intent.action==Intent.ACTION_MY_PACKAGE_REPLACED)
            ContinuousSteps.restore(context)
    }
}

internal data class StepWrite(val entry:StepCountEntry,val firstCounter:Long?,val session:String)

// First counter after a process restart is compared only against the same boot, day and opt-in.
internal fun StepWrite.merge(previous:StepCountEntry?):StepCountEntry? {
    val saved=previous?.sourceRecordId?.takeIf { it.startsWith("$session:") }
        ?.substringAfterLast(':')?.toLongOrNull()
    val recovered=if(saved!=null && firstCounter!=null && previous?.localDate==entry.localDate)
        (firstCounter-saved).coerceAtLeast(0) else 0L
    val added=entry.steps+recovered
    if(added==0L && previous==null) return null
    return entry.copy(id=previous?.id ?: 0,steps=(previous?.steps ?: 0L)+added)
}

internal class StepWindow(private val session:String) {
    private var pending:StepWrite?=null
    private var first=true
    var deadline=Long.MAX_VALUE
        private set
    fun offer(entry:StepCountEntry,raw:Long?,now:Long,foreground:Boolean):StepWrite? {
        val due=if(pending?.entry?.localDate!=entry.localDate || now>=deadline) drain() else null
        val old=pending
        val value=entry.copy(steps=entry.steps+(old?.entry?.steps ?: 0L),
            sourceRecordId=raw?.let { "$session:$it" })
        pending=StepWrite(value,if(first) raw else old?.firstCounter,session)
        first=false
        deadline=minOf(deadline,now+if(foreground) 3000L else 30000L)
        return due
    }
    fun drain():StepWrite? {
        val value=pending
        pending=null
        deadline=Long.MAX_VALUE
        return value
    }
}
