package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Test

class HeadlightModeCycleTest {
    @Test
    fun headlightMode_cyclesAutoParkLowOff() {
        assertEquals(HeadlightMode.Auto, HeadlightMode.nextInCycle(null))
        assertEquals(HeadlightMode.Park, HeadlightMode.nextInCycle(1))
        assertEquals(HeadlightMode.Low, HeadlightMode.nextInCycle(2))
        assertEquals(HeadlightMode.Off, HeadlightMode.nextInCycle(3))
        assertEquals(HeadlightMode.Auto, HeadlightMode.nextInCycle(4))
        assertEquals(HeadlightMode.Auto, HeadlightMode.nextInCycle(99))
    }
}
