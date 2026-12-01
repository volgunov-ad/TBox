package vad.dashing.voice.stt

import java.io.File

/**
 * Installs the Vosk model directory so a crash mid-copy cannot look "ready".
 * The completion marker is written last inside the staging tree, then the
 * staged directory replaces the final one. [isInstalled] requires both the
 * model config and that marker.
 */
object SttModelInstall {
    const val COMPLETE_MARKER = ".install_complete"

    fun isInstalled(modelDir: File): Boolean {
        val conf = File(modelDir, "conf/model.conf")
        val marker = File(modelDir, COMPLETE_MARKER)
        return conf.isFile && conf.length() > 0L && marker.isFile
    }

    fun commit(stagedModelDir: File, finalDir: File) {
        if (!stagedModelDir.isDirectory) {
            error("staged STT model dir missing: ${stagedModelDir.absolutePath}")
        }
        File(stagedModelDir, COMPLETE_MARKER).writeText("1")
        if (finalDir.exists() && !finalDir.deleteRecursively()) {
            error("could not replace incomplete STT model at ${finalDir.absolutePath}")
        }
        finalDir.parentFile?.mkdirs()
        if (!stagedModelDir.renameTo(finalDir)) {
            stagedModelDir.copyRecursively(finalDir, overwrite = true)
            stagedModelDir.deleteRecursively()
        }
    }
}
