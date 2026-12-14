package com.omnihealth.app.domain

import kotlinx.coroutines.CancellationException

/** Only offer undo when this action actually removed exactly the targeted row. */
fun shouldOfferDeleteUndo(affectedRows: Int): Boolean = affectedRows == 1

/** Room returns -1 when an IGNORE restore collides with an existing primary key. */
fun isUndoRestoreConflict(insertedRowId: Long): Boolean = insertedRowId == -1L

/** Keep delete/undo failures visible without swallowing structured coroutine cancellation. */
suspend fun performDeleteAction(
    delete: suspend () -> Int,
    onDeleted: suspend () -> Unit,
    onMissing: suspend () -> Unit,
    onFailure: suspend (Exception) -> Unit,
) {
    try {
        if (shouldOfferDeleteUndo(delete())) onDeleted() else onMissing()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        onFailure(failure)
    }
}
