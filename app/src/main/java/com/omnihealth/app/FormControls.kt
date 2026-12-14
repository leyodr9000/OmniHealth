package com.omnihealth.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Button as MiButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiDefaults
import top.yukonga.miuix.kmp.basic.Text as MiText
import top.yukonga.miuix.kmp.basic.TextField as MiField
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun FormField(
    value:String, onValueChange:(String)->Unit, modifier:Modifier=Modifier, label:String,
    enabled:Boolean=true, singleLine:Boolean=false, maxLines:Int=if(singleLine) 1 else Int.MAX_VALUE,
    isError:Boolean=false, keyboardOptions:KeyboardOptions=KeyboardOptions.Default,
    visualTransformation:VisualTransformation=VisualTransformation.None,
    shape:Shape=continuousShape(16.dp), hint:String?=null,
    supportingText:(@Composable ()->Unit)?=null
) {
    if(!LocalMi.current) {
        OutlinedTextField(value,onValueChange,modifier,enabled=enabled,singleLine=singleLine,
            maxLines=maxLines,label={ Text(label) },shape=shape,isError=isError,keyboardOptions=keyboardOptions,
            visualTransformation=visualTransformation,placeholder=hint?.let { { Text(it) } },supportingText=supportingText)
        return
    }
    Column(modifier,verticalArrangement=Arrangement.spacedBy(5.dp)) {
        MiField(value=value,onValueChange=onValueChange,modifier=Modifier.fillMaxWidth(),label=label,
            labelColor=if(isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            useLabelAsPlaceholder=false,enabled=enabled,singleLine=singleLine,maxLines=maxLines,
            keyboardOptions=keyboardOptions,visualTransformation=visualTransformation)
        if(hint!=null) MiText(hint,modifier=Modifier.padding(start=10.dp),
            style=MiuixTheme.textStyles.body1.copy(fontSize=12.sp),color=MaterialTheme.colorScheme.onSurfaceVariant)
        if(supportingText!=null) Box(Modifier.padding(start=10.dp)) {
            CompositionLocalProvider(LocalContentColor provides if(isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) {
                ProvideTextStyle(MaterialTheme.typography.bodySmall, supportingText)
            }
        }
    }
}

@Composable
internal fun FormButton(
    onClick:()->Unit, modifier:Modifier=Modifier, enabled:Boolean=true,
    colors:ButtonColors=ButtonDefaults.buttonColors(), secondary:Boolean=false,
    content:@Composable RowScope.()->Unit
) {
    if(LocalMi.current) {
        MiButton(onClick=onClick,enabled=enabled,modifier=modifier,
            colors=if(secondary) MiDefaults.buttonColors() else MiDefaults.buttonColorsPrimary()) {
            val ink=if(secondary) MaterialTheme.colorScheme.onSurface else Color.White
            CompositionLocalProvider(LocalContentColor provides ink.copy(alpha=if(enabled) 1f else .5f)) {
                ProvideTextStyle(MiuixTheme.textStyles.body1.copy(color=LocalContentColor.current)) { Row(verticalAlignment=Alignment.CenterVertically,content=content) }
            }
        }
    } else {
        val interaction = remember { MutableInteractionSource() }
        val feedbackModifier = modifier.motionPress(interaction, MotionTokens.buttonTapScale).heightIn(min = 48.dp)
        if(secondary) OutlinedButton(onClick=onClick,modifier=feedbackModifier,enabled=enabled,interactionSource=interaction,content=content)
        else Button(onClick=onClick,modifier=feedbackModifier,enabled=enabled,colors=colors,interactionSource=interaction,content=content)
    }
}

private val DialogAction=staticCompositionLocalOf { 0 }

@Composable
internal fun FormLink(
    onClick:()->Unit, modifier:Modifier=Modifier, enabled:Boolean=true,
    content:@Composable RowScope.()->Unit
) {
    if(!LocalMi.current) {
        val interaction = remember { MutableInteractionSource() }
        TextButton(onClick=onClick,modifier=modifier.motionPress(interaction, MotionTokens.buttonTapScale),enabled=enabled,interactionSource=interaction,content=content)
    } else if(DialogAction.current!=0) {
        FormButton(onClick,modifier.fillMaxWidth(),enabled,secondary=DialogAction.current==1,content=content)
    } else MiButton(onClick=onClick,modifier=modifier,enabled=enabled,
        colors=MiDefaults.buttonColors(Color.Transparent,Color.Transparent),
        insideMargin=PaddingValues(horizontal=10.dp,vertical=10.dp)) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary.copy(alpha=if(enabled) 1f else .45f)) {
            ProvideTextStyle(MiuixTheme.textStyles.body1.copy(fontSize=15.sp,color=LocalContentColor.current)) {
                Row(verticalAlignment=Alignment.CenterVertically,content=content)
            }
        }
    }
}

@Composable
internal fun FormProgress(modifier:Modifier=Modifier) {
    if(LocalMi.current) Box(modifier,contentAlignment=Alignment.Center) { InfiniteProgressIndicator() }
    else LinearProgressIndicator(modifier)
}

@Composable
internal fun FormAlert(onDismissRequest:()->Unit,title:@Composable ()->Unit,text:@Composable ()->Unit,
    confirmButton:@Composable ()->Unit,dismissButton:@Composable ()->Unit) {
    if(!LocalMi.current) {
        AlertDialog(onDismissRequest=onDismissRequest,title=title,text=text,confirmButton=confirmButton,dismissButton=dismissButton)
        return
    }
    val show=remember { mutableStateOf(true) }
    SuperDialog(show=show,onDismissRequest=onDismissRequest) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(verticalArrangement=Arrangement.spacedBy(14.dp)) {
                ProvideTextStyle(MiuixTheme.textStyles.title4,title)
                Box(Modifier.weight(1f,false)) { ProvideTextStyle(MiuixTheme.textStyles.body1,text) }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f),contentAlignment=Alignment.Center) { CompositionLocalProvider(DialogAction provides 1) { dismissButton() } }
                    Box(Modifier.weight(1.35f),contentAlignment=Alignment.Center) { CompositionLocalProvider(DialogAction provides 2) { confirmButton() } }
                }
            }
        }
    }
}


@Composable
internal fun MiFeedback(state:SnackbarHostState) {
    SnackbarHost(hostState=state) { data ->
        MiGroup(modifier=Modifier.padding(14.dp)) {
            Row(Modifier.padding(horizontal=16.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                MiText(data.visuals.message,modifier=Modifier.weight(1f))
                data.visuals.actionLabel?.let { label -> FormLink({data.performAction()}) { Text(label) } }
                if(data.visuals.withDismissAction) FormLink({data.dismiss()}) { Text("关闭") }
            }
        }
    }
}

@Composable
private fun RowScope.NumberWheel(start:Int, count:Int, initial:Int, unit:String, change:(Int)->Unit) {
    val state=rememberLazyListState(initial-start)
    val scope=rememberCoroutineScope()
    val height=48.dp
    val half=with(LocalDensity.current){ height.toPx()/2 }
    val selected by remember(state,half,count) { derivedStateOf {
        (state.firstVisibleItemIndex + if(state.firstVisibleItemScrollOffset>=half) 1 else 0).coerceAtMost(count-1)
    } }
    LaunchedEffect(selected) { change(selected+start) }
    LazyColumn(Modifier.weight(1f).height(height*3),state=state,
        contentPadding=PaddingValues(vertical=height),flingBehavior=rememberSnapFlingBehavior(state)) {
        items(count) { i ->
            Box(Modifier.fillMaxWidth().height(height).clickable { scope.launch { state.animateScrollToItem(i) } },
                contentAlignment=Alignment.Center) {
                MiText((start+i).toString().padStart(2,'0')+unit,
                    color=if(selected==i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    style=MiuixTheme.textStyles.body1.copy(fontSize=if(selected==i) 18.sp else 15.sp))
            }
        }
    }
}

@Composable
internal fun MiSleepPicker(day:java.time.LocalDate,time:java.time.LocalTime,dateMode:Boolean,
    dismiss:()->Unit,accept:(java.time.LocalDate,java.time.LocalTime)->Unit) {
    var year by remember { mutableIntStateOf(day.year) }
    var month by remember { mutableIntStateOf(day.monthValue) }
    var number by remember { mutableIntStateOf(day.dayOfMonth) }
    var hour by remember { mutableIntStateOf(time.hour) }
    var minute by remember { mutableIntStateOf(time.minute) }
    val ym=java.time.YearMonth.of(year,month)
    val last=ym.lengthOfMonth()
    SuperDialog(show=remember { mutableStateOf(true) },onDismissRequest=dismiss,
        title=if(dateMode) "选择日期" else "选择时间") {
        Box(contentAlignment=Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(48.dp).background(MaterialTheme.colorScheme.primary.copy(alpha=.09f),continuousShape(16.dp)))
            Row {
                if(dateMode) {
                    NumberWheel(minOf(1900,day.year),maxOf(2100,day.year)-minOf(1900,day.year)+1,day.year,"年"){year=it}
                    NumberWheel(1,12,day.monthValue,"月"){month=it}
                    key(last) { NumberWheel(1,last,minOf(number,last),"日"){number=it} }
                } else {
                    NumberWheel(0,24,time.hour,"时"){hour=it}
                    NumberWheel(0,60,time.minute,"分"){minute=it}
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            FormButton(dismiss,Modifier.weight(1f),secondary=true){Text("取消")}
            FormButton({accept(ym.atDay(minOf(number,last)),java.time.LocalTime.of(hour,minute))},Modifier.weight(1f)){Text("确定")}
        }
    }
}
