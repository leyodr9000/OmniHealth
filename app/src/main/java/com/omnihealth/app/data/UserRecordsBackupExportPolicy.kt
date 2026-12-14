package com.omnihealth.app.data

import java.io.OutputStream

/** Hard cap applied before the SAF output stream is opened. */
internal object UserRecordsBackupExportPolicy {
    const val MAX_BYTES = 16 * 1024 * 1024
    const val MAX_RECORDS = 50_000

    fun requirePayloadSize(sizeBytes: Int) {
        require(sizeBytes in 0..MAX_BYTES) { "BACKUP_TOO_LARGE" }
    }

    fun requireRecordCount(count: Long) {
        require(count in 0..MAX_RECORDS.toLong()) { "BACKUP_TOO_MANY_RECORDS" }
    }

    /** Counts UTF-8 bytes without retaining the encoded document. */
    fun measureUtf8(block: (OutputStream) -> Unit): Int {
        val counter = LimitedOutputStream(delegate = null)
        block(counter)
        return counter.bytesWritten.toInt()
    }

    class LimitedOutputStream(private val delegate: OutputStream?) : OutputStream() {
        var bytesWritten: Long = 0L
            private set

        override fun write(value: Int) {
            ensureCapacity(1)
            delegate?.write(value)
            bytesWritten++
        }

        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            require(offset >= 0 && length >= 0 && offset + length <= buffer.size)
            ensureCapacity(length)
            delegate?.write(buffer, offset, length)
            bytesWritten += length
        }

        override fun flush() { delegate?.flush() }
        override fun close() { delegate?.close() }

        private fun ensureCapacity(length: Int) {
            require(length >= 0 && bytesWritten + length <= MAX_BYTES) { "BACKUP_TOO_LARGE" }
        }
    }
}
