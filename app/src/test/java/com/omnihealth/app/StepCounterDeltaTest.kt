package com.omnihealth.app

import org.junit.Assert.assertEquals
import org.junit.Test

class StepCounterDeltaTest {
    @Test fun bootTotalIsNotTodayAndBatchesCountOnce() {
        val d=StepCounterDelta()
        assertEquals(0L,d.accept(47812,1))
        assertEquals(19L,d.accept(47831,2))
        assertEquals(0L,d.accept(47831,3))
        assertEquals(0L,d.accept(47821,2))
        assertEquals(2L,d.accept(47833,4))
    }
    @Test fun counterResetOrNewSessionCannotReplayEarlierSteps() {
        val d=StepCounterDelta()
        assertEquals(0L,d.accept(500,1))
        assertEquals(0L,d.accept(3,2))
        assertEquals(1L,d.accept(4,3))
        assertEquals(0L,StepCounterDelta().accept(99,4))
    }
}
