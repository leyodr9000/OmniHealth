package com.omnihealth.app.data

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID

/** Pure bounded byte and key policy for app-managed meal photos. */
internal object MealPhotoImportPolicy {
    const val MAX_PHOTO_BYTES = 8 * 1024 * 1024
    private val STORAGE_KEY_PATTERN = Regex("^[0-9a-f]{32}\\.(jpg|png)$")

    data class ValidatedPhoto(val mimeType: String, val storageKey: String, val byteLength: Long, val sha256: String)

    fun copyAndValidate(input: InputStream, output: OutputStream, ensureActive: () -> Unit = {}): ValidatedPhoto {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        val digest = MessageDigest.getInstance("SHA-256")
        val header = ByteArray(8)
        var headerSize = 0
        var total = 0L
        while (true) {
            ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            total += count
            require(total <= MAX_PHOTO_BYTES.toLong()) { "MEAL_PHOTO_TOO_LARGE" }
            if (headerSize < header.size) {
                val copyCount = minOf(header.size - headerSize, count)
                buffer.copyInto(header, headerSize, 0, copyCount)
                headerSize += copyCount
            }
            digest.update(buffer, 0, count)
            output.write(buffer, 0, count)
        }
        require(total > 0) { "MEAL_PHOTO_EMPTY" }
        val mime = sniffMime(header, headerSize)
        val extension = if (mime == "image/jpeg") "jpg" else "png"
        val key = UUID.randomUUID().toString().replace("-", "") + ".$extension"
        return ValidatedPhoto(mime, key, total, digest.digest().toHex())
    }

    fun validateStorageKey(storageKey: String) {
        require(STORAGE_KEY_PATTERN.matches(storageKey)) { "MEAL_PHOTO_INVALID_STORAGE_KEY" }
    }

    fun validateMetadata(mimeType: String, byteLength: Long, sha256: String, storageKey: String) {
        validateStorageKey(storageKey)
        require(mimeType == "image/jpeg" || mimeType == "image/png") { "MEAL_PHOTO_INVALID_MIME" }
        require(byteLength in 1..MAX_PHOTO_BYTES.toLong()) { "MEAL_PHOTO_INVALID_LENGTH" }
        require(Regex("^[0-9a-f]{64}$").matches(sha256)) { "MEAL_PHOTO_INVALID_HASH" }
        require(storageKey.endsWith(if (mimeType == "image/jpeg") ".jpg" else ".png")) { "MEAL_PHOTO_MIME_KEY_MISMATCH" }
    }

    private fun sniffMime(header: ByteArray, size: Int): String {
        val jpeg = size >= 3 && header[0] == 0xff.toByte() && header[1] == 0xd8.toByte() && header[2] == 0xff.toByte()
        val pngSignature = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
        val png = size >= pngSignature.size && pngSignature.indices.all { header[it] == pngSignature[it] }
        require(jpeg || png) { "MEAL_PHOTO_UNSUPPORTED_FORMAT" }
        return if (jpeg) "image/jpeg" else "image/png"
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
