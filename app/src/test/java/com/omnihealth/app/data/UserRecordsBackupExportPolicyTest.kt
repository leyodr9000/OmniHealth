package com.omnihealth.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class UserRecordsBackupExportPolicyTest {
    @Test
    fun enforcesRecordCountLimitBeforeMaterializingSnapshot() {
        UserRecordsBackupExportPolicy.requireRecordCount(UserRecordsBackupExportPolicy.MAX_RECORDS.toLong())
        assertPolicyError("BACKUP_TOO_MANY_RECORDS") {
            UserRecordsBackupExportPolicy.requireRecordCount(UserRecordsBackupExportPolicy.MAX_RECORDS.toLong() + 1)
        }
    }

    @Test
    fun limitedStreamRejectsOversizeIncrementalWrite() {
        val stream = UserRecordsBackupExportPolicy.LimitedOutputStream(null)
        stream.write(ByteArray(UserRecordsBackupExportPolicy.MAX_BYTES))
        assertPolicyError("BACKUP_TOO_LARGE") { stream.write(1) }
    }

    @Test
    fun enforcesUtf8PayloadByteLimitBeforeOpeningDestination() {
        UserRecordsBackupExportPolicy.requirePayloadSize(UserRecordsBackupExportPolicy.MAX_BYTES)
        assertPolicyError("BACKUP_TOO_LARGE") {
            UserRecordsBackupExportPolicy.requirePayloadSize(UserRecordsBackupExportPolicy.MAX_BYTES + 1)
        }
    }

    private fun assertPolicyError(message: String, block: () -> Unit) {
        try {
            block()
            fail("Expected IllegalArgumentException")
        } catch (error: IllegalArgumentException) {
            assertEquals(message, error.message)
        }
    }
}
