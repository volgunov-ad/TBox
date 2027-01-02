package vad.dashing.store.grant

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vad.dashing.tbox.adb.AdbShellResult

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class StorePermissionGranterTest {

    private val ok = AdbShellResult("", "", 0, true)
    private val denied = AdbShellResult("", "Permission denial", 255, true)

    @Test
    fun returnsPartialCountWhenLaterCommandFails() {
        var calls = 0
        val outcome = StorePermissionGranter.runGrantCommands(
            commands = listOf("one", "two", "three"),
            execute = {
                calls += 1
                if (calls == 1) ok else denied
            },
            cancelled = { false },
            deadlineMs = 1_000L,
            nowMs = { 0L },
        )
        assertEquals(StoreGrantState.Partial("", 1, 2), outcome)
    }

    @Test
    fun returnsPartialCountWhenAdbDropsMidList() {
        var calls = 0
        val outcome = StorePermissionGranter.runGrantCommands(
            commands = listOf("one", "two"),
            execute = {
                calls += 1
                if (calls == 1) ok else throw IOException("adb closed")
            },
            cancelled = { false },
            deadlineMs = 1_000L,
            nowMs = { 0L },
        )
        assertEquals(StoreGrantState.Partial("", 1, 1), outcome)
    }

    @Test
    fun honorsCancelBetweenCommandsAndKeepsPartialCount() {
        var calls = 0
        val outcome = StorePermissionGranter.runGrantCommands(
            commands = listOf("one", "two"),
            execute = {
                calls += 1
                ok
            },
            cancelled = { calls >= 1 },
            deadlineMs = 1_000L,
            nowMs = { 0L },
        )
        assertEquals(1, calls)
        assertEquals(StoreGrantState.Partial("", 1, 0), outcome)
    }

    @Test
    fun honorsDeadlineBetweenCommands() {
        var now = 0L
        var calls = 0
        val outcome = StorePermissionGranter.runGrantCommands(
            commands = listOf("one", "two"),
            execute = {
                calls += 1
                now = 50L
                ok
            },
            cancelled = { false },
            deadlineMs = 40L,
            nowMs = { now },
        )
        assertEquals(1, calls)
        assertEquals(StoreGrantState.Partial("", 1, 0), outcome)
    }

    @Test
    fun cancelBeforeAnyCommandIsCancelled() {
        val outcome = StorePermissionGranter.runGrantCommands(
            commands = listOf("one"),
            execute = { ok },
            cancelled = { true },
            deadlineMs = 1_000L,
            nowMs = { 0L },
        )
        assertTrue(outcome is StoreGrantState.Failed)
        assertEquals(StoreGrantErrors.CANCELLED, (outcome as StoreGrantState.Failed).message)
    }
}
