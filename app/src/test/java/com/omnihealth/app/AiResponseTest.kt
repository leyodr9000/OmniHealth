package com.omnihealth.app

import kotlin.concurrent.thread
import java.net.*
import kotlinx.coroutines.runBlocking
import org.json.*
import org.junit.Assert.*
import org.junit.Test

class AiResponseTest {
    // Use the loopback adapter only. Never read device settings or credentials.
    private fun serve(status:Int,body:String,check:(String)->Unit) {
        ServerSocket(0,1,InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout=3000
            val worker=thread(isDaemon=true) {
                server.accept().use { socket ->
                    socket.soTimeout=3000
                    val reader=socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                    var size=0
                    while(true) {
                        val line=reader.readLine() ?: break
                        if(line.isEmpty()) break
                        if(line.startsWith("Content-Length:",true)) size=line.substringAfter(':').trim().toInt()
                    }
                    repeat(size) { reader.read() }
                    val data=body.toByteArray()
                    socket.getOutputStream().use {
                        it.write("HTTP/1.1 $status Test\r\nContent-Length: ${data.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        it.write(data)
                    }
                }
            }
            try { check("http://127.0.0.1:"+server.localPort+"/v1") }
            finally { worker.join(3500) }
        }
    }

    private fun parse(base:String)=runBlocking {
        AiApi.parse(AiSettings(base,"test"),"喝水250毫升",null,"早餐")
    }
    @Test fun successfulRequest() {
        val content=JSONObject.quote("""{"kind":"water","value":250}""")
        serve(200,"""{"choices":[{"message":{"content":$content}}]}""") {
            assertEquals("250",parse(it).value)
        }
    }
    @Test fun serviceErrors() {
        for((status,hint) in mapOf(401 to "授权",403 to "授权",404 to "找不到",429 to "超限",
            500 to "不可用",503 to "不可用",504 to "超时",408 to "超时",422 to "不支持")) {
            serve(status,"sensitive response") { base ->
                val error=assertThrows(AiIssue::class.java) { parse(base) }
                assertTrue(error.hint.contains(hint))
                assertFalse(error.hint.contains("sensitive"))
            }
        }
    }
    @Test fun badJson()=serve(200,"<html>error</html>") { base ->
        assertThrows(JSONException::class.java) { parse(base) }
    }
    @Test fun missingContent() {
        for(content in listOf("null","[]","{}","true","123","\"  \"")) {
            val obj=JSONObject("""{"choices":[{"message":{"content":$content}}]}""")
            assertThrows(AiIssue::class.java) { aiContent(obj) }
        }
        assertThrows(AiIssue::class.java) { aiContent(JSONObject("""{"choices":[]}""")) }
    }
    @Test fun textParts() {
        val content="""[{"type":"text","text":"一"},{"type":"image"},{"type":"text","text":"二"}]"""
        assertEquals("一二",aiContent(JSONObject("""{"choices":[{"message":{"content":$content}}]}""")))
    }
    @Test fun oversizedResponse() {
        assertThrows(AiIssue::class.java) { readAiResponse(ByteArray(524289).inputStream()) }
    }
    @Test fun sanitizedModels() {
        serve(200,"""{"data":[{"id":null},{"id":42},{"id":" a "},{"id":"a"},{"id":"bad\nid"},{"id":"b"}]}""") {
            assertEquals(listOf("a","b"),fetchOpenAiModels(it,""))
        }
    }
    @Test fun missingModels()=serve(200,"""{"data":null}""") { base ->
        assertThrows(AiIssue::class.java) { fetchOpenAiModels(base,"") }
    }
    @Test fun offlineAndTimeoutHints() {
        assertTrue(aiHint(UnknownHostException()).contains("连接失败"))
        assertTrue(aiHint(SocketTimeoutException()).contains("超时"))
    }
    @Test fun disconnectedEndpoint() {
        val port=ServerSocket(0,1,InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val failure=assertThrows(java.io.IOException::class.java) { parse("http://127.0.0.1:$port/v1") }
        assertTrue(aiHint(failure).contains("连接失败"))
    }
    @Test fun stalledResponse() {
        ServerSocket(0,1,InetAddress.getByName("127.0.0.1")).use { server ->
            Socket("127.0.0.1",server.localPort).use { client ->
                server.accept().use {
                    client.soTimeout=150
                    val failure=assertThrows(SocketTimeoutException::class.java) {
                        readAiResponse(client.getInputStream())
                    }
                    assertTrue(aiHint(failure).contains("超时"))
                }
            }
        }
    }
    @Test fun rejectedAddresses() {
        for(url in listOf("http://example.org","https://example.org:65536","https://example.org:0",
            "https://example.org?query","https://user@example.org")) {
            assertThrows(AiIssue::class.java) { baseAddress(url) }
        }
    }
    @Test fun invalidDrafts() {
        for(json in listOf("""{"kind":"pulse","value":251}""","""{"kind":"water","value":-1}""",
            """{"kind":"weight","value":"NaN"}""","""{"kind":"unknown"}""",
            """{"kind":"meal","value":"饭","kcal":-1}""")) {
            assertThrows(AiIssue::class.java) { AiApi.decode(json,"午餐") }
        }
        val training=AiApi.decode("""{"kind":"training","value":{},"minutes":30}""","午餐")
        assertFalse(training.valid)
    }
}
