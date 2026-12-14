package com.omnihealth.app

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.omnihealth.app.domain.formatSteps

internal data class StepCaptureState(val message:String,val action:String?,val active:Boolean,val toggle:()->Unit)

internal fun hasStepPermission(context:Context):Boolean =
    Build.VERSION.SDK_INT < 29 || context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION)==PackageManager.PERMISSION_GRANTED

@Composable
internal fun rememberStepCapture():StepCaptureState {
    val context=LocalContext.current
    val manager=remember { context.getSystemService(SensorManager::class.java) }
    val active by StepService.running.collectAsState()
    val error by StepService.issue.collectAsState()
    var denied by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    val service=remember(context) { Intent(context,StepService::class.java) }
    val notifications=context.getSystemService(NotificationManager::class.java)
    fun refresh() {
        visible=notifications.areNotificationsEnabled() &&
            notifications.getNotificationChannel(StepService.CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE
        if(hasStepPermission(context)) denied=false
    }
    LifecycleResumeEffect(Unit) {
        refresh()
        ContinuousSteps.foreground=true
        ContinuousSteps.restore(context)
        onPauseOrDispose { ContinuousSteps.foreground=false }
    }
    fun start() {
        refresh()
        if(!hasStepPermission(context)) { denied=true;return }
        ContinuousSteps.setEnabled(context,true)
        try { context.startForegroundService(service) }
        catch(_:RuntimeException) { StepService.issue.value="未能启动计步，请重新打开应用后再试" }
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { start() }
    val supported=manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)!=null ||
        manager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)!=null ||
        (Build.VERSION.SDK_INT>=29 && !hasStepPermission(context))
    val message=when {
        denied -> "需要身体活动权限，请在应用设置中允许。"
        !supported -> "本机没有可用的计步传感器"
        error!=null -> error.orEmpty()
        active && !visible -> "后台计步中，通知权限已关闭。"
        active -> "前台、后台和锁屏时持续计步，重启后自动尝试恢复。"
        else -> "开启后持续计步，锁屏也能记录。可随时在这里或通知栏停止。"
    }
    return StepCaptureState(message,when {
        active -> "停止计步"
        denied -> "打开权限设置"
        supported -> "开启持续计步"
        else -> null
    },active) {
        StepService.issue.value=null
        if(active) {
            ContinuousSteps.setEnabled(context,false)
            context.stopService(service)
        }
        else if(denied) context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.parse("package:${context.packageName}")))
        else {
            val needed=buildList {
                if(Build.VERSION.SDK_INT>=29 && !hasStepPermission(context)) add(Manifest.permission.ACTIVITY_RECOGNITION)
                if(Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                    add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if(needed.isEmpty()) start() else permission.launch(needed.toTypedArray())
        }
    }
}

@Composable
internal fun StepOptions(state:StepCaptureState,steps:Long?,today:Boolean) {
    val c=MaterialTheme.colorScheme
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Mark("步数",c.primary,24)
        Text(if(today) "本机计步" else "当日本机步数",Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=17.sp)
        Text(formatSteps(steps ?: 0L.takeIf { today && state.active }),fontWeight=FontWeight.Bold,color=c.primary)
    }
    if(today) {
        Text(state.message,color=c.onSurfaceVariant,fontSize=14.sp)
        state.action?.let { action ->
            FormButton(onClick=state.toggle,modifier=Modifier.fillMaxWidth(),secondary=state.active) { Text(action) }
        }
    }
}
