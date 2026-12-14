package com.omnihealth.app

import android.content.Context
import android.content.ComponentName
import android.content.pm.ActivityInfo
import androidx.test.core.app.ApplicationProvider
import java.net.*
import java.io.*
import kotlinx.coroutines.*
import org.junit.Test
import org.json.JSONObject

class CaptureApiTest {
    @get:org.junit.Rule val activity = androidx.compose.ui.test.junit4.createComposeRule()
    private val ctx get()=ApplicationProvider.getApplicationContext<Context>()

    @Test fun portraitOnly() {
        for(name in listOf(MainActivity::class.java,HealthConnectRationaleActivity::class.java)) {
            check(ctx.packageManager.getActivityInfo(ComponentName(ctx,name),0).screenOrientation==ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        }
    }

    @Test fun addressRules() {
        check(baseAddress("https://example.com/v1/chat/completions/")=="https://example.com/v1")
        for(url in listOf("http://example.com","https://user@example.com","https://example.com?secret=1","file:///foo"))
            check(runCatching { baseAddress(url) }.isFailure)
    }

    @Test fun draftRules() {
        check(AiApi.decode("""{"kind":"weight","value":62.5}""","早餐").value=="62.5")
        check(AiApi.decode("""{"kind":"pulse","value":86}""","早餐").valid)
        check(AiApi.decode("""{"kind":"meal","value":"烧麦","kcal":null}""","早餐").kcal=="")
        listOf("""{"kind":"water","value":0}""","""{"kind":"unknown"}""",
            """{"kind":"pulse","value":251}""","""{"kind":"meal","value":"饭","kcal":-5}""").forEach {
            check(runCatching { AiApi.decode(it,"晚餐") }.isFailure)
        }
    }

    private fun exchange(server:ServerSocket,response:String,status:String="200 OK"):Pair<String,String> {
        return server.accept().use { sock ->
            sock.soTimeout=5000
            val input=sock.getInputStream().bufferedReader(Charsets.ISO_8859_1)
            val headers=generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.joinToString("\n")
            val length=headers.lineSequence().first { it.startsWith("Content-Length:",true) }.substringAfter(":").trim().toInt()
            val raw=CharArray(length)
            var read=0
            while(read<length) { val n=input.read(raw,read,length-read);check(n>0);read+=n }
            val bytes=response.toByteArray()
            sock.getOutputStream().apply {
                write("HTTP/1.1 $status\r\nContent-Type: application/json\r\nConnection: close\r\nContent-Length: ${bytes.size}\r\n\r\n".toByteArray())
                write(bytes);flush()
            }
            headers to String(String(raw).toByteArray(Charsets.ISO_8859_1))
        }
    }

    @Test fun localSpeech()=runBlocking {
        val spoken=OfflineSpeech.demo(ctx)
        check(spoken.contains("水") && (spoken.contains("三百") || spoken.contains("300")))
    }

    @Test fun voiceAndImageLoopback()=runBlocking {
            ServerSocket(0,2,InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout=6000
                val v=AiSettings("http://127.0.0.1:${server.localPort}/v1","vision","sample-only")
                val speech="米饭只吃半碗"
                val response=JSONObject().put("choices",org.json.JSONArray().put(JSONObject().put("message",JSONObject()
                    .put("content","""{"kind":"meal","value":"半碗米饭","meal":"午餐","kcal":120}"""))))
                val two=async(Dispatchers.IO) { exchange(server,response.toString()) }
                val draft=AiApi.parse(v,speech,byteArrayOf(1,2,3),"午餐")
                val (headers,body)=two.await()
                check(headers.startsWith("POST /v1/chat/completions ") && headers.contains("Bearer sample-only"))
                check(body.contains("米饭只吃半碗") && body.contains("AQID"))
                check(draft==CaptureDraft("meal","半碗米饭","午餐","120"))
                val three=async(Dispatchers.IO) { exchange(server,"{}","401 Unauthorized") }
                val failure=runCatching { AiApi.parse(v,"测试",null,"午餐") }.exceptionOrNull()
                check(failure is AiIssue && failure.hint.contains("授权"))
                val (request,payload)=three.await()
                check(request.contains("/chat/completions") && !payload.contains("audio") && payload.contains("测试"))
            }
        Unit
    }
    @Test fun cameraFileRoundTrip() {
        val dir=File(ctx.cacheDir,"ai-camera").apply { mkdirs() }
        val file=File.createTempFile("test-",".jpg",dir)
        try {
            val uri=androidx.core.content.FileProvider.getUriForFile(ctx,ctx.packageName+".capture",file)
            val bmp=android.graphics.Bitmap.createBitmap(2048,1200,android.graphics.Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.BLUE)
            ctx.contentResolver.openOutputStream(uri)!!.use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG,90,it) }
            bmp.recycle()
            val jpg=photoBytes(ctx,uri)
            val scaled=android.graphics.BitmapFactory.decodeByteArray(jpg,0,jpg.size)
            check(scaled.width in 800..1536)
            scaled.recycle()
        } finally { file.delete() }
    }
}
