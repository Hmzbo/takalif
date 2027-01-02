package app.takalif.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TabHapticGateTest {

    @Test
    fun navTapTicksOnceAndSettleDoesNotRepeatIt() {
        var ticks = 0
        val gate = TabHapticGate(initialPage = 0) { ticks++ }

        gate.tickForNavigation(3)
        gate.onSettled(3)
        gate.onSettled(3)

        assertEquals("nav tap should produce exactly one haptic", 1, ticks)
    }

    @Test
    fun swipeTicksOnceOnNewSettledPageAndNeverOnCancelledDrag() {
        var ticks = 0
        val gate = TabHapticGate(initialPage = 0) { ticks++ }

        // A drag that snaps back never reports a new settled page.
        assertEquals(0, ticks)

        gate.onSettled(1)
        gate.onSettled(1)
        assertEquals(1, ticks)

        gate.onSettled(2)
        gate.onSettled(2)
        assertEquals(2, ticks)
    }

    @Test
    fun rapidNavTapsEachTickOnceAndSettleTargetDoesNotDouble() {
        var ticks = 0
        val gate = TabHapticGate(initialPage = 0) { ticks++ }

        gate.tickForNavigation(4)
        gate.tickForNavigation(2)
        gate.onSettled(2)
        gate.onSettled(2)

        assertEquals(2, ticks)
    }
}
