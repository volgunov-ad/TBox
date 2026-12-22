package vad.dashing.tbox

import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsParsedFlowTest {

    /** Stands in for preferences: the key under test plus an unrelated one. */
    private data class Stored(val panels: String, val other: Int)

    @Test
    fun parsedOnChange_skipsParseForUnrelatedWrites() = runBlocking {
        val parsed = mutableListOf<String>()

        val result = flowOf(Stored("a", 1), Stored("a", 2), Stored("b", 3), Stored("b", 4))
            .parsedOnChange(raw = { it.panels }, parse = { parsed.add(it); it.uppercase() })
            .toList()

        assertEquals(listOf("a", "b"), parsed)
        assertEquals(listOf("A", "B"), result)
    }

    @Test
    fun parsedOnChange_dropsRewriteWithSameResult() = runBlocking {
        val result = flowOf("a", " a ")
            .parsedOnChange(raw = { it }, parse = { it.trim() })
            .toList()

        assertEquals(listOf("a"), result)
    }

    @Test
    fun parsedOnChange_parsesOnGivenDispatcher() = runBlocking {
        val executor = Executors.newSingleThreadExecutor { Thread(it, "parse-thread") }
        try {
            val threads = flowOf("a")
                .parsedOnChange(
                    raw = { it },
                    parse = { Thread.currentThread().name },
                    dispatcher = executor.asCoroutineDispatcher(),
                )
                .toList()

            assertTrue(threads.single().startsWith("parse-thread"))
        } finally {
            executor.shutdown()
        }
    }
}
