package vad.dashing.voice.stt

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SttModelInstallTest {
    @Test
    fun commit_marksInstallOnlyAfterMarker() {
        val root = File.createTempFile("stt-install", "").apply {
            delete()
            mkdirs()
        }
        try {
            val staged = File(root, "staged/vosk-model")
            File(staged, "conf").mkdirs()
            File(staged, "conf/model.conf").writeText("model")
            val finalDir = File(root, "vosk-model")
            assertFalse(SttModelInstall.isInstalled(staged))
            SttModelInstall.commit(staged, finalDir)
            assertTrue(SttModelInstall.isInstalled(finalDir))
            assertTrue(File(finalDir, SttModelInstall.COMPLETE_MARKER).isFile)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun confWithoutMarker_isNotInstalled() {
        val root = File.createTempFile("stt-partial", "").apply {
            delete()
            mkdirs()
        }
        try {
            val partial = File(root, "vosk-model")
            File(partial, "conf").mkdirs()
            File(partial, "conf/model.conf").writeText("model")
            assertFalse(SttModelInstall.isInstalled(partial))
        } finally {
            root.deleteRecursively()
        }
    }
}
