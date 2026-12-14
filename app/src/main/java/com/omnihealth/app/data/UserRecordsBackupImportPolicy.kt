package com.omnihealth.app.data

import android.util.JsonReader
import android.util.JsonToken
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Bounded SAF input handling and streaming structural preflight before JSONObject allocation. */
internal object UserRecordsBackupImportPolicy {
    const val MAX_NESTING_DEPTH = 16
    const val MAX_STRING_CHARS = 4_096

    suspend fun readBounded(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            total += count
            UserRecordsBackupExportPolicy.requirePayloadSize(total)
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    fun decodeDocument(bytes: ByteArray): UserRecordsBackupV1 {
        UserRecordsBackupExportPolicy.requirePayloadSize(bytes.size)
        val json = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
        return UserRecordsBackupCodecV1.decode(json)
    }

    internal fun preflightJson(json: String) {
        val state = PreflightState()
        JsonReader(StringReader(json)).use { reader ->
            reader.isLenient = false
            scanValue(reader, depth = 0, fieldName = null, state = state)
            require(reader.peek() == JsonToken.END_DOCUMENT) { "BACKUP_TRAILING_DATA" }
        }
    }

    private fun scanValue(reader: JsonReader, depth: Int, fieldName: String?, state: PreflightState) {
        require(depth <= MAX_NESTING_DEPTH) { "BACKUP_NESTING_TOO_DEEP" }
        when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> {
                reader.beginObject()
                val names = HashSet<String>()
                while (reader.hasNext()) {
                    val name = reader.nextName()
                    require(name.length <= MAX_STRING_CHARS) { "BACKUP_STRING_TOO_LONG" }
                    require(names.add(name)) { "BACKUP_DUPLICATE_KEY" }
                    scanValue(reader, depth + 1, name, state)
                }
                reader.endObject()
            }
            JsonToken.BEGIN_ARRAY -> {
                reader.beginArray()
                while (reader.hasNext()) {
                    state.arrayItems++
                    UserRecordsBackupExportPolicy.requireRecordCount(state.arrayItems)
                    scanValue(reader, depth + 1, fieldName, state)
                }
                reader.endArray()
            }
            JsonToken.STRING -> require(reader.nextString().length <= MAX_STRING_CHARS) { "BACKUP_STRING_TOO_LONG" }
            JsonToken.NUMBER -> {
                val lexical = reader.nextString()
                if (fieldName != "weightKg") {
                    require(INTEGER_TOKEN.matches(lexical)) { "BACKUP_INTEGER_TOKEN_REQUIRED" }
                }
            }
            JsonToken.BOOLEAN -> reader.nextBoolean()
            JsonToken.NULL -> reader.nextNull()
            else -> throw IllegalArgumentException("BACKUP_INVALID_JSON")
        }
    }

    private data class PreflightState(var arrayItems: Long = 0L)

    private val INTEGER_TOKEN = Regex("-?(0|[1-9][0-9]*)")
}
