package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingOverlayZOrderTest {

    private fun r(x: Int, y: Int, w: Int, h: Int) = PanelPxBounds(x, y, w, h)

    @Test
    fun rectsIntersect_overlapAndTouch() {
        assertTrue(FloatingOverlayZOrder.rectsIntersect(r(0, 0, 100, 100), r(50, 50, 100, 100)))
        assertFalse(FloatingOverlayZOrder.rectsIntersect(r(0, 0, 100, 100), r(100, 0, 50, 50)))
        assertFalse(FloatingOverlayZOrder.rectsIntersect(r(0, 0, 100, 100), r(200, 200, 10, 10)))
    }

    @Test
    fun overlappingComponents_singletonsOmitted() {
        val order = listOf("a", "b", "c")
        val bounds = mapOf(
            "a" to r(0, 0, 50, 50),
            "b" to r(100, 0, 50, 50),
            "c" to r(200, 0, 50, 50),
        )
        assertTrue(
            FloatingOverlayZOrder.overlappingComponentsInConfigOrder(order, bounds).isEmpty(),
        )
    }

    @Test
    fun overlappingComponents_oneClusterPreservesConfigOrder() {
        val order = listOf("a", "b", "c")
        val bounds = mapOf(
            "a" to r(0, 0, 100, 100),
            "b" to r(50, 50, 100, 100),
            "c" to r(300, 0, 50, 50),
        )
        val components = FloatingOverlayZOrder.overlappingComponentsInConfigOrder(order, bounds)
        assertEquals(listOf(listOf("a", "b")), components)
    }

    @Test
    fun overlappingComponents_transitiveCluster() {
        // a overlaps b, b overlaps c, a does not overlap c → one component
        val order = listOf("c", "a", "b")
        val bounds = mapOf(
            "a" to r(0, 0, 60, 60),
            "b" to r(50, 0, 60, 60),
            "c" to r(100, 0, 60, 60),
        )
        val components = FloatingOverlayZOrder.overlappingComponentsInConfigOrder(order, bounds)
        assertEquals(1, components.size)
        assertEquals(listOf("c", "a", "b"), components.single())
    }

    private fun remountCalls(
        desired: List<String>,
        mounted: LinkedHashMap<String, Int>,
        overlaps: (String, String) -> Boolean = { _, _ -> true },
    ): List<String> {
        val calls = mutableListOf<String>()
        FloatingOverlayZOrder.remountOutOfOrder(listOf(desired), mounted, overlaps) { id, _ ->
            calls.add(id)
        }
        return calls
    }

    private fun mountedInOrder(vararg ids: String): LinkedHashMap<String, Int> =
        linkedMapOf<String, Int>().apply { ids.forEach { put(it, 0) } }

    @Test
    fun remountOutOfOrder_panelRestoredAtBottomRaisesOnlyPanelsAboveIt() {
        val mounted = mountedInOrder("b", "c", "a")

        assertEquals(listOf("b", "c"), remountCalls(listOf("a", "b", "c"), mounted))
        assertEquals(listOf("a", "b", "c"), mounted.keys.toList())
    }

    @Test
    fun remountOutOfOrder_panelRestoredInMiddleKeepsPanelsBelowIt() {
        val mounted = mountedInOrder("a", "c", "b")

        assertEquals(listOf("c"), remountCalls(listOf("a", "b", "c"), mounted))
    }

    @Test
    fun remountOutOfOrder_correctOrderIsNoOpOnEveryPass() {
        val mounted = mountedInOrder("b", "a")
        remountCalls(listOf("a", "b"), mounted)

        assertTrue(remountCalls(listOf("a", "b"), mounted).isEmpty())
        assertTrue(remountCalls(listOf("a", "b"), mounted).isEmpty())
    }

    @Test
    fun remountOutOfOrder_ignoresPanelsThatDoNotOverlap() {
        // a–b–c is a chain: a and c share the component but never cover each other.
        val chain: (String, String) -> Boolean = { x, y -> setOf(x, y) != setOf("a", "c") }
        val mounted = mountedInOrder("c", "a", "b")

        assertEquals(listOf("c"), remountCalls(listOf("a", "b", "c"), mounted, chain))
    }

    @Test
    fun remountOutOfOrder_failedRemountKeepsRecordedOrder() {
        val mounted = mountedInOrder("b", "a")

        assertFalse(
            FloatingOverlayZOrder.remountOutOfOrder(
                listOf(listOf("a", "b")),
                mounted,
                { _, _ -> true },
            ) { _, _ -> false },
        )
        assertEquals(listOf("b", "a"), mounted.keys.toList())
    }
}
