package com.omnihealth.app.data

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID

/** Stores imported images only under app-private files/meal-photos. */
internal class MealPhotoFileStore(
    context: Context,
    private val stagingQuotaBytes: Long = MAX_STAGING_BYTES,
    private val storageDirectory: File = context.filesDir,
) {
    private val root = File(storageDirectory, "meal-photos")
    private val staging = File(root, ".staging")

    init { require(stagingQuotaBytes >= 0) }

    fun stage(input: InputStream, ensureActive: () -> Unit = {}): StagedPhoto {
        val temp = createStagingTemp(0)
        var retained = false
        try {
            val photo = input.use { source ->
                val target = FileOutputStream(temp)
                try {
                    val validated = MealPhotoImportPolicy.copyAndValidate(source, quotaOutput(temp, target), ensureActive)
                    target.fd.sync()
                    validated
                } finally { target.close() }
            }
            MealPhotoImportPolicy.validateMetadata(photo.mimeType, photo.byteLength, photo.sha256, photo.storageKey)
            retained = true
            return StagedPhoto(temp, photo.storageKey, photo.mimeType, photo.byteLength, photo.sha256)
        } catch (error: Throwable) {
            discardPayloadTemp(temp)
            throw error
        } finally { if (!retained) releaseStagingReservation(temp) }
    }

    companion object {
        const val MAX_STAGING_BYTES = 128L * 1024 * 1024
        private val stagingQuotaLock = Any()
        private val reservedBytesByTemp = HashMap<String, Long>()
        private val UUID_STAGED_BASENAME_PATTERN = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    }

    fun promote(staged: StagedPhoto): File {
        MealPhotoImportPolicy.validateStorageKey(staged.storageKey)
        val destination = resolve(staged.storageKey)
        check(staged.file.parentFile == staging && staged.file.isFile) { "MEAL_PHOTO_INVALID_STAGING_FILE" }
        check(!destination.exists()) { "MEAL_PHOTO_STORAGE_KEY_COLLISION" }
        try {
            // Files.move without REPLACE_EXISTING fails if a UUID collision is ever observed.
            java.nio.file.Files.move(staged.file.toPath(), destination.toPath())
        } catch (error: Exception) {
            throw IllegalStateException("MEAL_PHOTO_PROMOTION_FAILED", error)
        }
        releaseStagingReservation(staged.file)
        return destination
    }

    fun createPayloadTemp(expectedBytes: Long): File {
        require(expectedBytes in 1..MealPhotoImportPolicy.MAX_PHOTO_BYTES.toLong()) { "PHOTO_BACKUP_INVALID_PAYLOAD_LENGTH" }
        return createStagingTemp(expectedBytes)
    }

    fun openPayloadSink(temp: File): OutputStream {
        check(temp.parentFile == staging && temp.isFile) { "MEAL_PHOTO_INVALID_STAGING_FILE" }
        check(reservedBytes(temp) > 0) { "MEAL_PHOTO_INVALID_STAGING_RESERVATION" }
        val output = FileOutputStream(temp)
        return object : OutputStream() {
            override fun write(value: Int) = output.write(value)
            override fun write(bytes: ByteArray, offset: Int, length: Int) = output.write(bytes, offset, length)
            override fun flush() = output.flush()
            override fun close() {
                try { output.fd.sync() } finally { output.close() }
            }
        }
    }

    fun finalizePayloadTemp(temp: File, descriptor: MealPhotoBackupContainerV2.AttachmentDescriptor): StagedPhoto {
        try {
            check(temp.parentFile == staging && temp.isFile) { "MEAL_PHOTO_INVALID_STAGING_FILE" }
            require(temp.length() == descriptor.byteLength) { "PHOTO_BACKUP_PAYLOAD_LENGTH_MISMATCH" }
            val key = UUID.randomUUID().toString().replace("-", "") + if (descriptor.mimeType == "image/jpeg") ".jpg" else ".png"
            MealPhotoImportPolicy.validateMetadata(descriptor.mimeType, descriptor.byteLength, descriptor.sha256, key)
            val staged = StagedPhoto(temp, key, descriptor.mimeType, descriptor.byteLength, descriptor.sha256)
            require(verifyFile(temp, descriptor.byteLength, descriptor.sha256)) { "PHOTO_BACKUP_HASH_MISMATCH" }
            val decoded = MealPhotoThumbnail.decode(temp) ?: throw IllegalArgumentException("MEAL_PHOTO_INVALID_IMAGE")
            decoded.recycle()
            return staged
        } catch (error: Throwable) {
            discardPayloadTemp(temp)
            throw error
        }
    }

    fun stagePayload(input: InputStream, descriptor: MealPhotoBackupContainerV2.AttachmentDescriptor): StagedPhoto {
        require(descriptor.byteLength in 1..MealPhotoImportPolicy.MAX_PHOTO_BYTES.toLong()) { "PHOTO_BACKUP_INVALID_PAYLOAD_LENGTH" }
        val temp = createStagingTemp(descriptor.byteLength)
        try {
            input.use { source ->
                FileOutputStream(temp).use { target ->
                    val digest = MessageDigest.getInstance("SHA-256")
                    val header = ByteArray(8)
                    var headerSize = 0
                    var copied = 0L
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (copied < descriptor.byteLength) {
                        val count = source.read(buffer, 0, minOf(buffer.size.toLong(), descriptor.byteLength - copied).toInt())
                        if (count < 0) throw java.io.EOFException("PHOTO_BACKUP_PAYLOAD_TRUNCATED")
                        if (count == 0) continue
                        if (headerSize < header.size) {
                            val n = minOf(header.size - headerSize, count)
                            buffer.copyInto(header, headerSize, 0, n)
                            headerSize += n
                        }
                        digest.update(buffer, 0, count)
                        target.write(buffer, 0, count)
                        copied += count
                    }
                    require(source.read() == -1) { "PHOTO_BACKUP_PAYLOAD_LENGTH_MISMATCH" }
                    target.fd.sync()
                    MealPhotoBackupContainerV2.verifyStagedPayload(descriptor, digest.digest(), header, headerSize)
                }
            }
            val key = UUID.randomUUID().toString().replace("-", "") + if (descriptor.mimeType == "image/jpeg") ".jpg" else ".png"
            val staged = StagedPhoto(temp, key, descriptor.mimeType, descriptor.byteLength, descriptor.sha256)
            val decoded = MealPhotoThumbnail.decode(temp) ?: throw IllegalArgumentException("MEAL_PHOTO_INVALID_IMAGE")
            decoded.recycle()
            return staged
        } catch (error: Throwable) {
            discardPayloadTemp(temp)
            throw error
        }
    }

    fun discard(staged: StagedPhoto): Boolean = discardPayloadTemp(staged.file)

    /** Attempts every staged-file cleanup independently and returns failures without masking the primary outcome. */
    fun discardAllBestEffort(photos: Iterable<StagedPhoto>, discardPhoto: (StagedPhoto) -> Boolean = ::discard): Int {
        var failures = 0
        photos.forEach { photo ->
            if (!runCatching { discardPhoto(photo) }.getOrDefault(false)) failures++
        }
        return failures
    }

    fun delete(storageKey: String): Boolean {
        MealPhotoImportPolicy.validateStorageKey(storageKey)
        val file = resolve(storageKey)
        return !file.exists() || file.delete()
    }

    fun getFile(storageKey: String): File {
        MealPhotoImportPolicy.validateStorageKey(storageKey)
        return resolve(storageKey)
    }

    internal fun stagingDirectory(): File = staging

    fun open(storageKey: String): InputStream {
        MealPhotoImportPolicy.validateStorageKey(storageKey)
        return FileInputStream(resolve(storageKey))
    }

    data class ReconcileReport(
        val deletedStagingFiles: Int,
        val deletedOrphanFiles: Int,
        val failedStagingDeletes: Int,
        val failedOrphanDeletes: Int,
        val missingReferencedKeys: List<String>,
        val invalidReferencedKeys: List<String>,
        val checkedReferenceCount: Int,
    )

    /** Removes only old, strictly named app-owned files absent from the current DB snapshot. */
    fun reconcileOrphans(referencedAttachments: List<MealPhotoAttachment>, olderThanEpochMillis: Long): ReconcileReport {
        val referencedStorageKeys = referencedAttachments.map { it.storageKey }.toSet()
        val missing = referencedAttachments.filterNot { item -> runCatching { getFile(item.storageKey).isFile }.getOrDefault(false) }.map { it.storageKey }
        val invalid = referencedAttachments.filter { item ->
            item.storageKey !in missing && !runCatching { verify(item.storageKey, item.byteLength, item.sha256) }.getOrDefault(false)
        }.map { it.storageKey }
        var deletedStaging = 0
        var failedStaging = 0
        val stagingEntries = if (staging.exists()) {
            staging.listFiles() ?: throw IllegalStateException("MEAL_PHOTO_STAGING_SCAN_UNAVAILABLE")
        } else emptyArray()
        stagingEntries.forEach { file ->
            if (file.isFile && !isActivelyStaged(file) && file.name.matches(Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")) && file.lastModified() < olderThanEpochMillis) {
                if (file.delete()) deletedStaging++ else if (file.exists()) failedStaging++
            }
        }
        var deletedOrphans = 0
        var failedOrphans = 0
        val rootEntries = if (root.exists()) {
            root.listFiles() ?: throw IllegalStateException("MEAL_PHOTO_ROOT_SCAN_UNAVAILABLE")
        } else emptyArray()
        rootEntries.forEach { file ->
            if (!file.isFile || !file.name.matches(Regex("^[0-9a-f]{32}\\.(jpg|png)$"))) return@forEach
            if (file.name !in referencedStorageKeys && file.lastModified() < olderThanEpochMillis) {
                if (file.delete()) deletedOrphans++ else if (file.exists()) failedOrphans++
            }
        }
        return ReconcileReport(deletedStaging, deletedOrphans, failedStaging, failedOrphans, missing, invalid, referencedAttachments.size)
    }

    private fun createStagingTemp(reservedBytes: Long): File {
        require(reservedBytes >= 0)
        if (!root.isDirectory && !root.mkdirs() && !root.isDirectory) throw IllegalStateException("MEAL_PHOTO_STORAGE_UNAVAILABLE")
        if (!staging.isDirectory && !staging.mkdirs() && !staging.isDirectory) throw IllegalStateException("MEAL_PHOTO_STORAGE_UNAVAILABLE")
        synchronized(stagingQuotaLock) {
            reservedBytesByTemp.keys.toList().filterNot { File(it).exists() }.forEach(reservedBytesByTemp::remove)
            val usedBytes = currentStagingBytes()
            if (Math.addExact(usedBytes, reservedBytes) > stagingQuotaBytes) {
                throw IllegalStateException("MEAL_PHOTO_STAGING_QUOTA_EXCEEDED")
            }
            val temp = File(staging, UUID.randomUUID().toString())
            if (!temp.createNewFile()) throw IllegalStateException("MEAL_PHOTO_STORAGE_UNAVAILABLE")
            reservedBytesByTemp[temp.absolutePath] = reservedBytes
            return temp
        }
    }

    private fun reserveAdditionalBytes(temp: File, additionalBytes: Long) {
        if (additionalBytes <= 0) return
        synchronized(stagingQuotaLock) {
            val path = temp.absolutePath
            val currentReservation = reservedBytesByTemp[path]
                ?: throw IllegalStateException("MEAL_PHOTO_INVALID_STAGING_RESERVATION")
            val usedBytes = currentStagingBytes()
            val nextReservation = Math.addExact(currentReservation, additionalBytes)
            val tempBytes = stagingFileLengthOrFailClosed(temp)
            val oldCoverage = maxOf(currentReservation, tempBytes)
            val newCoverage = maxOf(nextReservation, tempBytes)
            val projectedBytes = Math.addExact(usedBytes - oldCoverage, newCoverage)
            if (projectedBytes > stagingQuotaBytes) {
                throw IllegalStateException("MEAL_PHOTO_STAGING_QUOTA_EXCEEDED")
            }
            reservedBytesByTemp[path] = nextReservation
        }
    }

    /** Called while holding stagingQuotaLock; unknown entries or unreadable scans must not become zero usage. */
    private fun currentStagingBytes(): Long {
        val lengths = stagingFileLengthsOrFailClosed()
        var total = 0L
        lengths.values.forEach { total = Math.addExact(total, it) }
        reservedBytesByTemp.forEach { (path, reserved) ->
            if (File(path).parentFile == staging) {
                val actual = lengths[path] ?: 0L
                total = Math.addExact(total, (reserved - actual).coerceAtLeast(0))
            }
        }
        return total
    }

    private fun stagingFileLengthsOrFailClosed(): Map<String, Long> {
        val entries = staging.listFiles()
            ?: throw IllegalStateException("MEAL_PHOTO_STORAGE_UNAVAILABLE")
        return buildMap {
            entries.forEach { file ->
                if (!file.exists() || !file.isFile || !file.canRead()) throw IllegalStateException("MEAL_PHOTO_STORAGE_UNAVAILABLE")
                put(file.absolutePath, stagingFileLengthOrFailClosed(file))
            }
        }
    }

    private fun stagingFileLengthOrFailClosed(file: File): Long {
        if (!file.exists() || !file.isFile || !file.canRead()) throw IllegalStateException("MEAL_PHOTO_STORAGE_UNAVAILABLE")
        val reportedLength = file.length()
        if (reportedLength > 0) return reportedLength
        return try {
            FileInputStream(file).use { it.channel.size() }
        } catch (error: Exception) {
            throw IllegalStateException("MEAL_PHOTO_STORAGE_UNAVAILABLE", error)
        }
    }

    private fun quotaOutput(temp: File, output: OutputStream): OutputStream = object : OutputStream() {
        override fun write(value: Int) {
            reserveAdditionalBytes(temp, 1)
            output.write(value)
        }
        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            require(offset >= 0 && length >= 0 && offset + length <= bytes.size)
            reserveAdditionalBytes(temp, length.toLong())
            output.write(bytes, offset, length)
        }
        override fun flush() = output.flush()
    }

    private fun reservedBytes(temp: File): Long = synchronized(stagingQuotaLock) {
        reservedBytesByTemp[temp.absolutePath] ?: -1L
    }

    private fun releaseStagingReservation(temp: File) {
        synchronized(stagingQuotaLock) { reservedBytesByTemp.remove(temp.absolutePath) }
    }

    private fun isActivelyStaged(temp: File): Boolean = synchronized(stagingQuotaLock) {
        temp.absolutePath in reservedBytesByTemp
    }

    fun discardPayloadTemp(temp: File): Boolean {
        check(temp.parentFile == staging) { "MEAL_PHOTO_INVALID_STAGING_FILE" }
        return synchronized(stagingQuotaLock) {
            val deleted = !temp.exists() || temp.delete()
            reservedBytesByTemp.remove(temp.absolutePath)
            deleted
        }
    }

    /** Deletes one journal-listed staging basename only; never traverses or follows a path outside .staging. */
    fun deleteStagedBasename(stagedBasename: String): Boolean {
        require(UUID_STAGED_BASENAME_PATTERN.matches(stagedBasename)) { "MEAL_PHOTO_INVALID_STAGING_BASENAME" }
        val target = File(staging, stagedBasename)
        check(target.canonicalFile.parentFile == staging.canonicalFile) { "MEAL_PHOTO_INVALID_STAGING_FILE" }
        check(!java.nio.file.Files.isSymbolicLink(target.toPath())) { "MEAL_PHOTO_INVALID_STAGING_FILE" }
        return synchronized(stagingQuotaLock) {
            val deleted = !target.exists() || target.isFile && target.delete() && !target.exists()
            if (deleted) reservedBytesByTemp.remove(target.absolutePath)
            deleted
        }
    }

    fun verify(storageKey: String, expectedLength: Long, expectedSha256: String): Boolean {
        MealPhotoImportPolicy.validateStorageKey(storageKey)
        return verifyFile(resolve(storageKey), expectedLength, expectedSha256)
    }

    private fun verifyFile(file: File, expectedLength: Long, expectedSha256: String): Boolean {
        if (!file.isFile || file.length() != expectedLength) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == expectedSha256
    }

    private fun resolve(storageKey: String): File {
        MealPhotoImportPolicy.validateStorageKey(storageKey)
        return File(root, storageKey)
    }

    internal data class StagedPhoto(
        val file: File,
        val storageKey: String,
        val mimeType: String,
        val byteLength: Long,
        val sha256: String,
    )
}
