package com.omnihealth.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.ZoneId

internal data class HomeClock(val date:LocalDate,val zone:ZoneId,val greeting:String)

internal fun homeClock(now:ZonedDateTime=ZonedDateTime.now())=HomeClock(
    now.toLocalDate(),now.zone,when(now.hour) {
        in 5..10 -> "早上好"
        in 11..13 -> "中午好"
        in 14..17 -> "下午好"
        else -> "晚上好"
    }
)

@Composable
internal fun rememberHomeClock():HomeClock {
    val context=LocalContext.current
    val owner=LocalLifecycleOwner.current
    var clock by remember { mutableStateOf(homeClock()) }
    DisposableEffect(context,owner) {
        val receiver=object:BroadcastReceiver() {
            override fun onReceive(context:Context,intent:Intent) { clock=homeClock() }
        }
        val observer=LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_RESUME) clock=homeClock()
        }
        owner.lifecycle.addObserver(observer)
        ContextCompat.registerReceiver(context,receiver,IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        },ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            context.unregisterReceiver(receiver)
            owner.lifecycle.removeObserver(observer)
        }
    }
    return clock
}
