package vad.dashing.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListenSessionGateTest {
    @Test
    fun dayNightRecreate_doesNotRestartConsumedListen() {
        val gate = ListenSessionGate()
        gate.open(restoring = false, launchSource = "hard_key")
        assertEquals("hard_key", gate.pendingSource())
        gate.consume()
        assertNull(gate.pendingSource())

        val recreated = ListenSessionGate()
        recreated.open(
            restoring = true,
            launchSource = "hard_key",
            savedNextId = gate.nextId,
            savedConsumedId = gate.consumedId,
        )
        assertNull(recreated.pendingSource())
    }

    @Test
    fun hardKeyAfterRecreate_startsANewListen() {
        val gate = ListenSessionGate()
        gate.open(restoring = false, launchSource = "hard_key")
        gate.consume()
        gate.onNewListen("hard_key")
        gate.consume()

        val recreated = ListenSessionGate()
        recreated.open(
            restoring = true,
            launchSource = "hard_key",
            savedNextId = gate.nextId,
            savedConsumedId = gate.consumedId,
        )
        assertNull(recreated.pendingSource())
        recreated.onNewListen("hard_key")
        assertEquals("hard_key", recreated.pendingSource())
        assertEquals(gate.nextId + 1, recreated.pendingRequest()!!.id)
    }

    @Test
    fun unconsumedListen_survivesRecreateWithTheSameId() {
        val gate = ListenSessionGate()
        gate.open(restoring = false, launchSource = "hard_key")
        val pending = gate.pendingRequest()!!

        val recreated = ListenSessionGate()
        recreated.open(
            restoring = true,
            launchSource = "hard_key",
            savedNextId = gate.nextId,
            savedConsumedId = gate.consumedId,
            savedPendingId = pending.id,
            savedPendingSource = pending.source,
        )
        assertEquals(pending.id, recreated.pendingRequest()!!.id)
        assertEquals("hard_key", recreated.pendingSource())
    }
}
