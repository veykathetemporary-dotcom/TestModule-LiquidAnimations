package dev.fluidui.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RestartLoopGuardTest {
    @Test
    fun firstAndSecondStartsRemainEnabled() {
        val first = RestartLoopGuard.next(RestartLoopState(0, 0L, false), 1_000L)
        val second = RestartLoopGuard.next(first, 20_000L)
        assertEquals(1, first.starts)
        assertEquals(2, second.starts)
        assertFalse(second.disabled)
    }

    @Test
    fun thirdRapidStartTripsTheGuard() {
        val first = RestartLoopGuard.next(RestartLoopState(0, 0L, false), 1_000L)
        val second = RestartLoopGuard.next(first, 20_000L)
        val third = RestartLoopGuard.next(second, 40_000L)
        assertEquals(3, third.starts)
        assertTrue(third.disabled)
    }

    @Test
    fun aStartOutsideTheWindowResetsTheCount() {
        val previous = RestartLoopState(2, 1_000L, false)
        val next = RestartLoopGuard.next(previous, 121_001L)
        assertEquals(1, next.starts)
        assertFalse(next.disabled)
    }

    @Test
    fun disabledStateNeverAutomaticallyReEnables() {
        val previous = RestartLoopState(3, 10_000L, true)
        val next = RestartLoopGuard.next(previous, 500_000L)
        assertTrue(next.disabled)
    }
}
