package vad.dashing.store.install

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StoreInstallFlowTest {
    @get:Rule
    val temp = TemporaryFolder()

    private data class Trace(
        var systemInstalls: Int = 0,
        var quietInstalls: Int = 0,
        var compiles: Int = 0,
        val order: MutableList<String> = mutableListOf(),
    )

    private fun flow(adbAvailable: Boolean, trace: Trace) = StoreInstallFlow(
        adbAvailable = { adbAvailable },
        systemInstall = {
            trace.systemInstalls++
            trace.order += "system"
        },
        quietInstall = {
            trace.quietInstalls++
            trace.order += "quiet"
        },
        compile = {
            trace.compiles++
            trace.order += "compile"
        },
    )

    @Test
    fun adbUnavailable_keepsSystemInstallWithoutQuestion() {
        val trace = Trace()
        val session = flow(adbAvailable = false, trace)
        session.onInstallTap()
        assertFalse(session.askedCompile)
        assertEquals(1, trace.systemInstalls)
        assertEquals(0, trace.quietInstalls)
        assertEquals(0, trace.compiles)
        assertFalse(session.showedOwnResult)
        assertEquals(listOf("system"), trace.order)
    }

    @Test
    fun adbAvailable_no_usesSystemInstall() {
        val trace = Trace()
        val session = flow(adbAvailable = true, trace)
        session.onInstallTap()
        assertTrue(session.askedCompile)
        assertEquals(0, trace.systemInstalls)
        session.onCompileAnswer(CompilePromptAnswer.NO, apk(), "vad.dashing.mqtt")
        assertFalse(session.askedCompile)
        assertEquals(1, trace.systemInstalls)
        assertEquals(0, trace.quietInstalls)
        assertEquals(0, trace.compiles)
        assertFalse(session.showedOwnResult)
        assertEquals(listOf("system"), trace.order)
    }

    @Test
    fun adbAvailable_yes_quietInstallThenCompileThenOwnResult() {
        val trace = Trace()
        val session = flow(adbAvailable = true, trace)
        session.onInstallTap()
        assertTrue(session.askedCompile)
        session.onCompileAnswer(CompilePromptAnswer.YES, apk(), "vad.dashing.mqtt")
        assertEquals(0, trace.systemInstalls)
        assertEquals(1, trace.quietInstalls)
        assertEquals(1, trace.compiles)
        assertTrue(session.showedOwnResult)
        assertEquals("vad.dashing.mqtt", session.lastQuietPackage)
        assertEquals(listOf("quiet", "compile"), trace.order)
    }

    private fun apk(): File = temp.newFile("app.apk").apply { writeBytes(byteArrayOf(1)) }
}
