package com.omnihealth.app.domain

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthConnectFailureHandlingTest {
    @Test fun persistenceFailureDoesNotReplaceOriginalFailurePath(): Unit = runBlocking {
        var continuedToOtherRecordType = false
        val persisted = recordFailureBestEffort { error("synthetic database write failure") }
        continuedToOtherRecordType = true

        assertFalse(persisted)
        assertTrue(continuedToOtherRecordType)
    }

    @Test fun cancellationWhilePersistingFailureIsNotSwallowed(): Unit = runBlocking {
        assertThrows(CancellationException::class.java) {
            runBlocking { recordFailureBestEffort { throw CancellationException("cancelled") } }
        }
    }

    @Test fun successfulFailureStatusWriteReturnsTrue(): Unit = runBlocking {
        assertTrue(recordFailureBestEffort { Unit })
    }
}
