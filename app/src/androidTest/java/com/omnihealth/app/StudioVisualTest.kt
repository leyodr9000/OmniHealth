package com.omnihealth.app

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.omnihealth.app.data.*
import com.omnihealth.app.domain.newMealRecord
import kotlinx.coroutines.runBlocking
import java.time.*
import java.io.ByteArrayOutputStream
import org.junit.Rule
import org.junit.Test

class StudioVisualTest {
    @get:Rule val screen = createComposeRule()

    @Test fun miuixFormActions() {
        var saved=""
        screen.setContent {
            GardenTheme(true) {
                top.yukonga.miuix.kmp.theme.MiuixTheme(controller=androidx.compose.runtime.remember {
                    top.yukonga.miuix.kmp.theme.ThemeController(top.yukonga.miuix.kmp.theme.ColorSchemeMode.System)
                }) {
                    var value by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
                    Column {
                        FormField(value,{value=it},label="API 基础地址",singleLine=true,hint="地址示例")
                        FormButton({saved=value},enabled=value.isNotBlank()) { androidx.compose.material3.Text("保存设置") }
                        FormButton({value=""},secondary=true) { androidx.compose.material3.Text("清空") }
                    }
                }
            }
        }
        screen.onNode(hasSetTextAction()).performTextReplacement("https://example.com/v1")
        screen.onNodeWithText("地址示例").assertIsDisplayed()
        screen.onNodeWithText("保存设置").performClick()
        screen.runOnIdle { check(saved=="https://example.com/v1") }
        screen.onNodeWithText("清空").performClick()
        screen.onNode(hasSetTextAction()).assert(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.EditableText, androidx.compose.ui.text.AnnotatedString("")
        ))
    }
    @Test fun mdActionsAndDateLargeText() {
        val routes=mutableListOf<String>()
        val now=LocalDate.now()
        var next=now.minusDays(2)
        screen.setContent {
            val density=androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                androidx.compose.ui.unit.Density(density.density,1.6f)) {
                GardenTheme(false) {
                    Column(Modifier.width(androidx.compose.ui.unit.Dp(320f))) {
                        DayHeader("时间线",now.minusDays(1),{next=it},true)
                        MdQuickActions { routes.add(it) }
                    }
                }
            }
        }
        screen.onNodeWithContentDescription("回到今天").assertIsDisplayed().performClick()
        screen.onNodeWithText("拍照识别").assertIsDisplayed().performClick()
        screen.onNodeWithText("语音速记").assertIsDisplayed().performClick()
        screen.runOnIdle {
            check(routes==listOf("camera","voice"))
            check(next==now)
        }
    }
    @Test fun photoTimeline() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val dir = java.nio.file.Files.createTempDirectory(ctx.cacheDir.toPath(),"visual-").toFile()
        val db = Room.inMemoryDatabaseBuilder(ctx,OmniDatabase::class.java).build()
        val store = MealPhotoFileStore(ctx,storageDirectory=dir)
        val meal = newMealRecord("吐司和煎蛋","早餐",LocalDate.now(),ZoneId.systemDefault(),Instant.now())
        try {
            var show by androidx.compose.runtime.mutableStateOf(false)
            val record=meal.copy(id=runBlocking { db.mealDao().insert(meal) })
            screen.setContent {
                GardenTheme(false) {
                    androidx.compose.material3.Surface {
                        if(!show) Breakfast(Modifier.fillMaxWidth().aspectRatio(2f).testTag("sample"))
                        else MealLine(record,"08:30",db.mealPhotoAttachmentDao(),store) {}
                    }
                }
            }
            val bmp=screen.onNodeWithTag("sample").captureToImage().asAndroidBitmap()
            val bytes=ByteArrayOutputStream().apply { bmp.compress(Bitmap.CompressFormat.PNG,100,this) }.toByteArray()
            runBlocking { MealPhotoRepository(db,store).attachPhoto(record.id,bytes.inputStream()) }
            screen.runOnIdle { show=true }
            val photo=hasContentDescription("吐司和煎蛋的照片，点击放大")
            screen.waitUntil(5000) { screen.onAllNodes(photo).fetchSemanticsNodes().isNotEmpty() }
            screen.onNode(photo).assertIsDisplayed().performClick()
            screen.onNodeWithText("关闭").assertIsDisplayed().performClick()
            screen.onNodeWithText("关闭").assertDoesNotExist()
            screen.onNode(photo).assertIsDisplayed()
            screen.runOnIdle { show=false }
            screen.waitForIdle()
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test fun waterPreset() {
        var saved = 0
        screen.setContent { GardenTheme(false) { DrinkSheet(null,{}) { saved = it } } }
        screen.onNodeWithText("350").performClick()
        screen.onNodeWithText("保存  350 mL").performClick()
        screen.runOnIdle { check(saved==350) }
    }
    @Test fun weightSelection() {
        var result=0.0
        screen.setContent { GardenTheme(false) { NumberSheet(false,null,{}) { result=it } } }
        screen.onNodeWithText("保存").assertIsNotEnabled()
        screen.onNodeWithContentDescription("增大").performClick()
        screen.onNodeWithText("保存").performClick()
        screen.runOnIdle { check(result==60.1) }
    }

    @Test fun manualPulseLimits() {
        var result=0.0
        screen.setContent { GardenTheme(false) { NumberSheet(true,null,{}) { result=it } } }
        screen.onNodeWithText("直接输入数值").performClick()
        screen.onNode(hasSetTextAction()).performTextReplacement("251")
        screen.onNodeWithText("保存").assertIsNotEnabled()
        screen.onNode(hasSetTextAction()).performTextReplacement("80")
        screen.onNodeWithText("保存").performClick()
        screen.runOnIdle { check(result==80.0) }
    }

    @Test fun moodSelection() {
        var result=0
        screen.setContent { GardenTheme(false) { FeelingSheet(null,{}) { level,_->result=level } } }
        screen.onNodeWithText("很好").performClick()
        screen.onNodeWithText("保存").performClick()
        screen.runOnIdle { check(result==5) }
    }

    @Test fun sleepAcrossMidnight() {
        var elapsed=0L
        val day=LocalDate.of(2026,12,12)
        screen.setContent { GardenTheme(false) {
            RestSheet(null,day,ZoneId.of("Asia/Shanghai"),{}) { d,t,d2,t2 ->
                elapsed=Duration.between(d.atTime(t),d2.atTime(t2)).toMinutes()
            }
        } }
        screen.onNodeWithText("08:00").assertIsDisplayed()
        screen.onNodeWithText("保存").performClick()
        screen.runOnIdle { check(elapsed==480L) }
    }

    @Test fun largeValuesAndType() {
        screen.setContent {
            val density=androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                androidx.compose.ui.unit.Density(density.density,1.6f)) {
                GardenTheme(false) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        HealthTile("饮食",0xffd26b24,"12",Modifier.weight(1f),"餐","记一餐","已知 12345 千卡") {}
                        HealthTile("饮水",0xff2478dc,"12345",Modifier.weight(1f),"mL","记饮水","已记 25 次") {}
                    }
                }
            }
        }
        listOf("12","12345","记一餐","记饮水").forEach {
            screen.onNodeWithText(it,useUnmergedTree=true).assertIsDisplayed()
            val results=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            screen.onNodeWithText(it,useUnmergedTree=true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { action -> action(results) }
            val layout=results.single()
            // Compose can report the parent constraint as paragraph width. Check each glyph against the node instead.
            check(layout.lineCount==1 && !layout.isLineEllipsized(0) && layout.getLineEnd(0)==it.length)
            it.indices.forEach { offset ->
                val box=layout.getBoundingBox(offset)
                check(box.left>=-1f && box.right<=layout.size.width+1 && box.top>=-1f && box.bottom<=layout.size.height+1) {
                    "label=$it char=$offset bounds=$box node=${layout.size}"
                }
            }
        }
    }
}






