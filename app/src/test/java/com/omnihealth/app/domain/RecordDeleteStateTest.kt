package com.omnihealth.app.domain

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordDeleteStateTest {
    @Test fun undoIsOfferedOnlyWhenExactlyOneRowWasDeleted() {
        assertFalse(shouldOfferDeleteUndo(0))
        assertTrue(shouldOfferDeleteUndo(1))
        assertFalse(shouldOfferDeleteUndo(2))
        assertFalse(shouldOfferDeleteUndo(-1))
    }

    @Test fun roomIgnoreConflictIsReportedWithoutOverwriting() {
        assertTrue(isUndoRestoreConflict(-1L))
        assertFalse(isUndoRestoreConflict(0L))
        assertFalse(isUndoRestoreConflict(42L))
    }

    @Test fun missingRowDoesNotShowDeletedOrOfferUndo() = runBlocking {
        val events = mutableListOf<String>()
        performDeleteAction(
            delete = { 0 },
            onDeleted = { events += "deleted" },
            onMissing = { events += "missing" },
            onFailure = { events += "failed" },
        )
        assertEquals(listOf("missing"), events)
    }

    @Test fun ordinaryDeleteOrUndoFailureIsReported() = runBlocking {
        val events = mutableListOf<String>()
        performDeleteAction(
            delete = { 1 },
            onDeleted = { throw IllegalStateException("restore failed") },
            onMissing = { events += "missing" },
            onFailure = { events += it.message.orEmpty() },
        )
        assertEquals(listOf("restore failed"), events)
    }

    @Test fun cancellationIsNeverConvertedToUserFacingOrdinaryFailure() = runBlocking {
        var failureReported = false
        val cancelled = runCatching {
            performDeleteAction(
                delete = { throw CancellationException("cancelled") },
                onDeleted = {},
                onMissing = {},
                onFailure = { failureReported = true },
            )
        }.exceptionOrNull()
        assertTrue(cancelled is CancellationException)
        assertFalse(failureReported)
    }
}
