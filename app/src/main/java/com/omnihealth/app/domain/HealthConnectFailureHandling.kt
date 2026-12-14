package com.omnihealth.app.domain

import kotlinx.coroutines.CancellationException

/** Persist sync error status best-effort without hiding the original read failure or cancellation. */
suspend fun recordFailureBestEffort(recordFailure: suspend () -> Unit): Boolean = try {
    recordFailure()
    true
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    false
}
