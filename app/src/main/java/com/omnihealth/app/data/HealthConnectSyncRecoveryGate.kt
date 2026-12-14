package com.omnihealth.app.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Serializes process-start recovery and records success only after it completes. */
internal class HealthConnectSyncRecoveryGate {
    private val mutex = Mutex()
    private var recovered = false

    suspend fun recoverOnce(recovery: suspend () -> Unit) {
        mutex.withLock {
            if (recovered) return
            recovery()
            recovered = true
        }
    }
}
