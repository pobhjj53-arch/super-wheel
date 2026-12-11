package com.superwheel.app.trigger

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeSettleDebounceTest {
    @Test
    fun eachTransitionMovesTheDeadlineByTheTrailingDelay() {
        val debounce = HomeSettleDebounce()
        debounce.onTransition(1_000)
        assertEquals(1_140L, debounce.dueAt)
        debounce.onTransition(1_115)
        assertEquals(1_255L, debounce.dueAt)
    }

    @Test
    fun aContinuousBurstIsCappedAndResetStartsANewBurst() {
        val debounce = HomeSettleDebounce()
        for (time in 1_000L..1_400L step 80L) debounce.onTransition(time)
        assertEquals(1_420L, debounce.dueAt)
        debounce.reset()
        assertEquals(0L, debounce.dueAt)
        debounce.onTransition(1_500)
        assertEquals(1_640L, debounce.dueAt)
    }
}
