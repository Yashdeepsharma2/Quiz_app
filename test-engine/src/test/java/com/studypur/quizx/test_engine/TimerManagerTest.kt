package com.studypur.quizx.test_engine

import org.junit.Assert.assertEquals
import org.junit.Test

class TimerManagerTest {
    @Test fun delayedTicksUseElapsedTimeAndNeverGoNegative() {
        var clock = 100L
        val timer = TimerManager { clock }
        val deadline = clock + 10_000L
        assertEquals(10L, timer.secondsUntil(deadline))
        clock += 4300
        assertEquals(6L, timer.secondsUntil(deadline))
        clock += 6000
        assertEquals(0L, timer.secondsUntil(deadline))
    }
}
