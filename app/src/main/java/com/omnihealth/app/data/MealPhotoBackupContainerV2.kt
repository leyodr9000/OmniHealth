package com.omnihealth.app.data

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Sequential, uncompressed v2 container framing. Payloads stream directly between caller-owned streams. */
internal object MealPhotoBackupContainerV2 {
    private val MAGIC = byteArrayOf(0x4f, 0x4d, 0x4e, 0x49, 0x48, 0x32, 0x0d, 0x0a)
    const val VERSION = 2
    const val MAX_MANIFEST_BYTES = 1 * 1024 * 1024
    const val MAX_RECORDS_BYTES = 16 * 1024 * 1024
    const val MAX_ATTACHMENTS = 500
    const val MAX_ATTACHMENT_BYTES = 8 * 1024 * 1024
    const val MAX_ATTACHMENT_TOTAL_BYTES = 64 * 1024 * 1024L
    const val MAX_CONTAINER_BYTES = MAX_MANIFEST_BYTES + MAX_RECORDS_BYTES + MAX_ATTACHMENT_TOTAL_BYTES + 64 * 1024L

    data class AttachmentDescriptor(
        val mealRef: String,
        val mimeType: String,
        val byteLength: Long,
        val sha256: String,
        val payloadIndex: Int = -1,
    )

    data class PayloadSource(val descriptor: AttachmentDescriptor, val storageKey: String? = null, val open: () -> InputStream)

    data class PortableRecords(val json: String, val mealRefs: List<String>)
    data class ParsedContainer(val manifestJson: String, val recordsJson: String, val attachments: List<AttachmentDescriptor>, val mealRefs: List<String>)
    class StagedContainer(val parsed: ParsedContainer, val stagedPhotos: List<MealPhotoFileStore.StagedPhoto>, val backup: UserRecordsBackupV1) {
        private enum class Ownership { AVAILABLE, RESTORING, DISCARDED, CONSUMED }
        private var ownership = Ownership.AVAILABLE

        @Synchronized fun claimForRestore(): Boolean {
            if (ownership != Ownership.AVAILABLE) return false
            ownership = Ownership.RESTORING
            return true
        }

        @Synchronized fun finishRestore() {
            check(ownership == Ownership.RESTORING) { "PHOTO_BACKUP_STAGING_OWNERSHIP_INVALID" }
            ownership = Ownership.CONSUMED
        }

        fun discardPreview(fileStore: MealPhotoFileStore): Boolean {
            synchronized(this) {
                if (ownership != Ownership.AVAILABLE) return false
                ownership = Ownership.DISCARDED
            }
            fileStore.discardAllBestEffort(stagedPhotos)
            return true
        }
    }

    /** Owns SAF stream closure and removes parsed staging if closing the provider stream fails. */
    fun readToStagingAndClose(
        input: InputStream,
        fileStore: MealPhotoFileStore,
        ensureActive: () -> Unit = {},
        discardStaged: (List<MealPhotoFileStore.StagedPhoto>) -> Int = fileStore::discardAllBestEffort,
    ): StagedContainer {
        var result: StagedContainer? = null
        try {
            return input.use {
                readToStaging(it, fileStore, ensureActive).also { staged -> result = staged }
            }
        } catch (error: Throwable) {
            result?.let { staged ->
                try {
                    discardStaged(staged.stagedPhotos)
                } catch (cleanupFailure: Throwable) {
                    if (cleanupFailure !== error) error.addSuppressed(cleanupFailure)
                }
            }
            throw error
        }
    }

    fun createPortableRecords(backup: UserRecordsBackupV1): PortableRecords {
        UserRecordsBackupCodecV1.validateBackup(backup)
        val root = JSONObject(UserRecordsBackupCodecV1.encode(backup))
        val meals = root.getJSONObject("records").getJSONArray("meals")
        val refs = List(meals.length()) { UUID.randomUUID().toString().replace("-", "") }
        (0 until meals.length()).forEach { meals.getJSONObject(it).put("mealRef", refs[it]) }
        root.put("formatVersion", VERSION)
        return PortableRecords(root.toString(), refs)
    }

    fun decodePortableRecords(recordsJson: String, descriptors: List<AttachmentDescriptor>): Pair<UserRecordsBackupV1, List<String>> {
        UserRecordsBackupImportPolicy.preflightJson(recordsJson)
        val root = JSONObject(recordsJson)
        require(root.opt("format") is String && root.opt("format") == UserRecordsBackupCodecV1.FORMAT && root.exactInt("formatVersion") == VERSION) { "PHOTO_BACKUP_BAD_RECORDS_FORMAT" }
        val meals = root.getJSONObject("records").getJSONArray("meals")
        val refs = ArrayList<String>(meals.length())
        val unique = HashSet<String>()
        (0 until meals.length()).forEach { index ->
            val meal = meals.getJSONObject(index)
            require(meal.has("mealRef") && meal.opt("mealRef") is String) { "PHOTO_BACKUP_MEAL_REF_MISSING_OR_INVALID_TYPE" }
            val ref = meal.getString("mealRef")
            require(ref.matches(Regex("^[0-9a-f]{32}$"))) { "PHOTO_BACKUP_INVALID_MEAL_REF" }
            require(unique.add(ref)) { "PHOTO_BACKUP_DUPLICATE_MEAL_REF" }
            refs += ref
            meal.remove("mealRef")
        }
        val refsWithAttachments = descriptors.map { it.mealRef }.toSet()
        require(refsWithAttachments.all { it in unique }) { "PHOTO_BACKUP_DANGLING_MEAL_REF" }
        root.put("formatVersion", UserRecordsBackupCodecV1.FORMAT_VERSION)
        return UserRecordsBackupCodecV1.decode(root.toString()) to refs
    }

    private data class Prepared(val records: ByteArray, val manifest: ByteArray, val totalBytes: Long)

    fun validateForWrite(recordsJson: String, attachments: List<PayloadSource>): Long {
        val prepared = prepare(recordsJson, attachments)
        return MAGIC.size + 16L + prepared.manifest.size + prepared.records.size + attachments.sumOf { 4L + it.descriptor.byteLength }
    }

    private fun prepare(recordsJson: String, attachments: List<PayloadSource>): Prepared {
        validateDescriptors(attachments.map { it.descriptor })
        decodePortableRecords(recordsJson, attachments.map { it.descriptor })
        val records = recordsJson.toByteArray(Charsets.UTF_8)
        require(records.size <= MAX_RECORDS_BYTES) { "PHOTO_BACKUP_RECORDS_TOO_LARGE" }
        val manifest = createManifest(attachments.map { it.descriptor }).toByteArray(Charsets.UTF_8)
        require(manifest.size <= MAX_MANIFEST_BYTES) { "PHOTO_BACKUP_MANIFEST_TOO_LARGE" }
        val totalBytes = attachments.sumOf { it.descriptor.byteLength }
        require(totalBytes <= MAX_ATTACHMENT_TOTAL_BYTES) { "PHOTO_BACKUP_ATTACHMENTS_TOO_LARGE" }
        val totalContainer = MAGIC.size + 16L + manifest.size + records.size + attachments.sumOf { 4L + it.descriptor.byteLength }
        require(totalContainer <= MAX_CONTAINER_BYTES) { "PHOTO_BACKUP_CONTAINER_TOO_LARGE" }
        return Prepared(records, manifest, totalBytes)
    }

    /** Writes v2 framing and byte-counted payloads without compression or archive paths. */
    fun writeTo(recordsJson: String, attachments: List<PayloadSource>, output: OutputStream, ensureActive: () -> Unit = {}) {
        ensureActive()
        val prepared = prepare(recordsJson, attachments)
        val data = DataOutputStream(output)
        data.write(MAGIC)
        ensureActive()
        data.writeInt(VERSION)
        data.writeInt(prepared.manifest.size)
        data.writeInt(prepared.records.size)
        data.writeInt(attachments.size)
        data.write(prepared.manifest)
        ensureActive()
        data.write(prepared.records)
        attachments.forEach { source ->
            ensureActive()
            data.writeInt(source.descriptor.byteLength.toInt())
            source.open().use { input ->
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var copied = 0L
                var header = ByteArray(8)
                var headerSize = 0
                while (copied < source.descriptor.byteLength) {
                    ensureActive()
                    var count = input.read(buffer, 0, minOf(buffer.size.toLong(), source.descriptor.byteLength - copied).toInt())
                    if (count < 0) throw EOFException("PHOTO_BACKUP_PAYLOAD_TRUNCATED")
                    if (count == 0) {
                        val single = input.read()
                        if (single < 0) throw EOFException("PHOTO_BACKUP_PAYLOAD_TRUNCATED")
                        buffer[0] = single.toByte()
                        count = 1
                    }
                    if (headerSize < header.size) {
                        val n = minOf(header.size - headerSize, count)
                        buffer.copyInto(header, headerSize, 0, n)
                        headerSize += n
                    }
                    copied += count
                    digest.update(buffer, 0, count)
                    ensureActive()
                    data.write(buffer, 0, count)
                }
                ensureActive()
                require(input.read() == -1) { "PHOTO_BACKUP_PAYLOAD_LENGTH_MISMATCH" }
                verifyStagedPayload(source.descriptor, digest.digest(), header, headerSize)
            }
        }
        ensureActive()
        data.flush()
        ensureActive()
    }

    fun readToStaging(input: InputStream, fileStore: MealPhotoFileStore, ensureActive: () -> Unit = {}): StagedContainer {
        val tempFiles = ArrayList<java.io.File>()
        val staged = ArrayList<MealPhotoFileStore.StagedPhoto>()
        try {
            val parsed = readFrom(input, ensureActive = ensureActive) { _, descriptor ->
                val temp = fileStore.createPayloadTemp(descriptor.byteLength)
                tempFiles += temp
                fileStore.openPayloadSink(temp)
            }
            parsed.attachments.forEachIndexed { index, descriptor ->
                ensureActive()
                staged += fileStore.finalizePayloadTemp(tempFiles[index], descriptor)
            }
            ensureActive()
            val backup = decodePortableRecords(parsed.recordsJson, parsed.attachments).first
            return StagedContainer(parsed, staged, backup)
        } catch (error: Throwable) {
            tempFiles.forEach { temp -> runCatching { fileStore.discardPayloadTemp(temp) } }
            fileStore.discardAllBestEffort(staged)
            throw error
        }
    }

    /** Reads and validates the entire framing; payload sink must return a fresh output per descriptor index. */
    fun readFrom(input: InputStream, ensureActive: () -> Unit = {}, payloadSink: (Int, AttachmentDescriptor) -> OutputStream): ParsedContainer {
        val data = DataInputStream(input)
        val magic = ByteArray(MAGIC.size)
        readFullyProgressing(data, magic)
        require(magic.contentEquals(MAGIC)) { "PHOTO_BACKUP_BAD_MAGIC" }
        require(data.readInt() == VERSION) { "PHOTO_BACKUP_UNSUPPORTED_VERSION" }
        val manifestLength = data.readInt()
        val recordsLength = data.readInt()
        val attachmentCount = data.readInt()
        require(manifestLength in 1..MAX_MANIFEST_BYTES) { "PHOTO_BACKUP_INVALID_MANIFEST_LENGTH" }
        require(recordsLength in 1..MAX_RECORDS_BYTES) { "PHOTO_BACKUP_INVALID_RECORDS_LENGTH" }
        require(attachmentCount in 0..MAX_ATTACHMENTS) { "PHOTO_BACKUP_INVALID_ATTACHMENT_COUNT" }
        val manifestBytes = ByteArray(manifestLength).also { readFullyProgressing(data, it) }
        val recordsBytes = ByteArray(recordsLength).also { readFullyProgressing(data, it) }
        val manifestJson = decodeUtf8(manifestBytes)
        val recordsJson = decodeUtf8(recordsBytes)
        UserRecordsBackupImportPolicy.preflightJson(manifestJson)
        UserRecordsBackupImportPolicy.preflightJson(recordsJson)
        val descriptors = parseManifest(manifestJson)
        require(descriptors.size == attachmentCount) { "PHOTO_BACKUP_ATTACHMENT_COUNT_MISMATCH" }
        validateDescriptors(descriptors)
        val (_, mealRefs) = decodePortableRecords(recordsJson, descriptors)
        val total = descriptors.sumOf { it.byteLength }
        require(total <= MAX_ATTACHMENT_TOTAL_BYTES) { "PHOTO_BACKUP_ATTACHMENTS_TOO_LARGE" }
        var actualContainerBytes = MAGIC.size + 16L + manifestLength + recordsLength
        descriptors.forEachIndexed { index, descriptor ->
            ensureActive()
            val payloadLength = data.readInt()
            require(payloadLength.toLong() == descriptor.byteLength) { "PHOTO_BACKUP_PAYLOAD_LENGTH_MISMATCH" }
            val sink = payloadSink(index, descriptor)
            val digest = MessageDigest.getInstance("SHA-256")
            val header = ByteArray(8)
            var headerSize = 0
            var remaining = payloadLength.toLong()
            sink.use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (remaining > 0) {
                    ensureActive()
                    var count = data.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (count < 0) throw EOFException("PHOTO_BACKUP_PAYLOAD_TRUNCATED")
                    if (count == 0) {
                        val single = data.read()
                        if (single < 0) throw EOFException("PHOTO_BACKUP_PAYLOAD_TRUNCATED")
                        buffer[0] = single.toByte()
                        count = 1
                    }
                    if (headerSize < header.size) {
                        val n = minOf(header.size - headerSize, count)
                        buffer.copyInto(header, headerSize, 0, n)
                        headerSize += n
                    }
                    digest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                    remaining -= count
                }
            }
            verifyStagedPayload(descriptor, digest.digest(), header, headerSize)
            actualContainerBytes += 4L + payloadLength
            require(actualContainerBytes <= MAX_CONTAINER_BYTES) { "PHOTO_BACKUP_CONTAINER_TOO_LARGE" }
        }
        require(data.read() == -1) { "PHOTO_BACKUP_TRAILING_DATA" }
        return ParsedContainer(manifestJson, recordsJson, descriptors, mealRefs)
    }

    private fun createManifest(descriptors: List<AttachmentDescriptor>): String {
        val attachmentsJson = JSONArray()
        descriptors.forEachIndexed { index, descriptor ->
            attachmentsJson.put(JSONObject()
                .put("mealRef", descriptor.mealRef)
                .put("mimeType", descriptor.mimeType)
                .put("byteLength", descriptor.byteLength)
                .put("sha256", descriptor.sha256)
                .put("payloadIndex", index))
        }
        return JSONObject().put("format", UserRecordsBackupCodecV1.FORMAT)
            .put("formatVersion", VERSION).put("attachments", attachmentsJson).toString()
    }

    internal fun parseManifest(json: String): List<AttachmentDescriptor> {
        val root = JSONObject(json)
        require(root.keys().asSequence().toSet() == setOf("format", "formatVersion", "attachments")) { "PHOTO_BACKUP_UNKNOWN_MANIFEST_FIELD" }
        require(root.opt("format") is String && root.opt("format") == UserRecordsBackupCodecV1.FORMAT) { "PHOTO_BACKUP_BAD_FORMAT" }
        require(root.exactInt("formatVersion") == VERSION) { "PHOTO_BACKUP_UNSUPPORTED_VERSION" }
        val array = root.getJSONArray("attachments")
        require(array.length() <= MAX_ATTACHMENTS) { "PHOTO_BACKUP_INVALID_ATTACHMENT_COUNT" }
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            require(item.keys().asSequence().toSet() == setOf("mealRef", "mimeType", "byteLength", "sha256", "payloadIndex")) { "PHOTO_BACKUP_UNKNOWN_ATTACHMENT_FIELD" }
            require(item.opt("mealRef") is String && item.opt("mimeType") is String && item.opt("sha256") is String) { "PHOTO_BACKUP_INVALID_FIELD_TYPE" }
            val payloadIndex = item.exactInt("payloadIndex")
            require(payloadIndex == index) { "PHOTO_BACKUP_INVALID_PAYLOAD_ORDER" }
            AttachmentDescriptor(item.getString("mealRef"), item.getString("mimeType"), item.getLong("byteLength"), item.getString("sha256"), payloadIndex)
        }
    }

    private fun validateDescriptors(descriptors: List<AttachmentDescriptor>) {
        require(descriptors.size <= MAX_ATTACHMENTS) { "PHOTO_BACKUP_INVALID_ATTACHMENT_COUNT" }
        val keys = HashSet<String>()
        descriptors.forEachIndexed { index, descriptor ->
            require(descriptor.payloadIndex == index || descriptor.payloadIndex == -1) { "PHOTO_BACKUP_INVALID_PAYLOAD_ORDER" }
            require(descriptor.mealRef.matches(Regex("^[0-9a-f]{32}$"))) { "PHOTO_BACKUP_INVALID_MEAL_REF" }
            require(keys.add(descriptor.mealRef)) { "PHOTO_BACKUP_DUPLICATE_MEAL_ATTACHMENT" }
            require(descriptor.mimeType in setOf("image/jpeg", "image/png")) { "PHOTO_BACKUP_UNSUPPORTED_MIME" }
            require(descriptor.byteLength in 1..MAX_ATTACHMENT_BYTES.toLong()) { "PHOTO_BACKUP_INVALID_PAYLOAD_LENGTH" }
            require(descriptor.sha256.matches(Regex("^[0-9a-f]{64}$"))) { "PHOTO_BACKUP_INVALID_SHA256" }
        }
    }

    internal fun verifyStagedPayload(descriptor: AttachmentDescriptor, digest: ByteArray, header: ByteArray, headerSize: Int) {
        require(headerSize >= 8) { "PHOTO_BACKUP_INVALID_IMAGE_SIGNATURE" }
        val actualHash = digest.joinToString("") { "%02x".format(it) }
        require(actualHash == descriptor.sha256) { "PHOTO_BACKUP_HASH_MISMATCH" }
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
        val jpeg = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte())
        val signatureMatches = when (descriptor.mimeType) {
            "image/png" -> header.copyOfRange(0, 8).contentEquals(png)
            "image/jpeg" -> header.copyOfRange(0, 3).contentEquals(jpeg)
            else -> false
        }
        require(signatureMatches) { "PHOTO_BACKUP_INVALID_IMAGE_SIGNATURE" }
    }

    private fun decodeUtf8(bytes: ByteArray): String =
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()

    private fun readFullyProgressing(input: InputStream, target: ByteArray) {
        var offset = 0
        while (offset < target.size) {
            var count = input.read(target, offset, target.size - offset)
            if (count < 0) throw EOFException("PHOTO_BACKUP_TRUNCATED")
            if (count == 0) {
                val single = input.read()
                if (single < 0) throw EOFException("PHOTO_BACKUP_TRUNCATED")
                target[offset++] = single.toByte()
            } else {
                offset += count
            }
        }
    }

    private fun JSONObject.exactInt(key: String): Int {
        val value = opt(key)
        require(value is Number) { "PHOTO_BACKUP_EXPECTED_INTEGER" }
        val number = value.toLong()
        require(number in Int.MIN_VALUE..Int.MAX_VALUE && value.toDouble() == number.toDouble()) { "PHOTO_BACKUP_EXPECTED_INTEGER" }
        return number.toInt()
    }
}
