package com.omnihealth.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthConnectSyncRecoveryGateTest {
    @Test
    fun sameInstanceRunsRecoveryOnlyOnce() = runBlocking {
        val gate = HealthConnectSyncRecoveryGate()
        var calls = 0

        gate.recoverOnce { calls++ }
        gate.recoverOnce { calls++ }

        assertEquals(1, calls)
    }

    @Test
    fun concurrentCallersWaitForSingleRecovery() = runBlocking {
        val gate = HealthConnectSyncRecoveryGate()
        val calls = AtomicInteger()
        coroutineScope {
            List(8) {
                async(Dispatchers.Default) {
                    gate.recoverOnce {
                        calls.incrementAndGet()
                        delay(20)
                    }
                }
            }.forEach { it.await() }
        }
        assertEquals(1, calls.get())
    }

    @Test
    fun failureResetsGateAndAllowsRetry() = runBlocking {
        val gate = HealthConnectSyncRecoveryGate()
        var calls = 0

        try {
            gate.recoverOnce {
                calls++
                error("recovery failed")
            }
        } catch (failure: IllegalStateException) {
            assertEquals("recovery failed", failure.message)
        }

        gate.recoverOnce { calls++ }

        assertEquals(2, calls)
    }
}
