package vad.dashing.tbox.radio

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import vad.dashing.rootsvc.client.RootSvcClient
import vad.dashing.rootsvc.client.RootSvcProtocol
import vad.dashing.tbox.BuildConfig
import vad.dashing.tbox.adb.LocalhostAdbSession
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.Charset
import java.security.MessageDigest
import java.util.Locale

/**
 * A9 FM/AM client. Starts [A9RadioHalMain] through rootsvc (preferred) or
 * localhost ADB shell, then talks the line protocol on 127.0.0.1:8771.
 *
 * Direct [android.hardware.radio.RadioManager] from TBox fails:
 * ACCESS_BROADCAST_RADIO is signature|privileged. Binding
 * `com.tinnove.radioservice` crashes that service on the car
 * (`WtAudio` / incorrect binder interface).
 */
internal class A9RadioHalClient(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val lock = Any()

    fun snapshot(): A9RadioHalProtocol.Snapshot =
        A9RadioHalProtocol.parseSnapshot(transact(A9RadioHalProtocol.snapshotCommand()))

    fun setMuted(muted: Boolean): Boolean =
        A9RadioHalProtocol.parseSnapshot(transact(A9RadioHalProtocol.muteCommand(muted))).available

    fun seek(next: Boolean): Boolean =
        A9RadioHalProtocol.parseSnapshot(transact(A9RadioHalProtocol.seekCommand(next))).available

    fun switchBand(target: RadioBand): Boolean {
        if (target == RadioBand.DAB) return false
        return A9RadioHalProtocol.parseSnapshot(
            transact(A9RadioHalProtocol.bandCommand(target)),
        ).available
    }

    fun close() {
        transact(A9RadioHalProtocol.closeCommand(), startIfNeeded = false)
    }

    private fun transact(command: String, startIfNeeded: Boolean = true): String? {
        synchronized(lock) {
            talk(command)?.let { return it }
            if (!startIfNeeded) return null
            ensureHelper()
            return talk(command)
        }
    }

    private fun talk(command: String): String? {
        return try {
            Socket().use { socket ->
                socket.soTimeout = 4_000
                socket.connect(InetSocketAddress("127.0.0.1", A9RadioHalProtocol.PORT), 400)
                val writer = OutputStreamWriter(socket.getOutputStream(), UTF8)
                writer.write(command)
                writer.write("\n")
                writer.flush()
                BufferedReader(InputStreamReader(socket.getInputStream(), UTF8)).readLine()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun ensureHelper() {
        if (talk(A9RadioHalProtocol.pingCommand())?.startsWith("OK") == true) return
        if (startViaRootSvc()) {
            waitUntilUp()
            if (talk(A9RadioHalProtocol.pingCommand())?.startsWith("OK") == true) return
        }
        startViaAdb()
        waitUntilUp()
    }

    private fun startViaRootSvc(): Boolean {
        val apk = File(appContext.applicationInfo.sourceDir)
        if (!apk.isFile) return false
        val args = JSONObject()
            .put("name", A9RadioHalProtocol.HELPER_NAME)
            .put("path", apk.absolutePath)
            .put("sha256", sha256(apk))
            .put("version", "${BuildConfig.VERSION_NAME}-${A9RadioHalProtocol.HELPER_VERSION}")
            .put("kind", "dex")
            .put("mainClass", A9RadioHalProtocol.MAIN_CLASS)
        val result = runCatching {
            RootSvcClient.callWithBootWait(
                RootSvcProtocol.CMD_HELPER_ENSURE,
                args,
                RootSvcProtocol.HELPER_TIMEOUT_MS,
            )
        }.getOrNull()
        return result?.isOk == true
    }

    private fun startViaAdb() {
        val apk = appContext.applicationInfo.sourceDir ?: return
        val command = "CLASSPATH=${shellQuote(apk)} /system/bin/app_process " +
            "/system/bin ${A9RadioHalProtocol.MAIN_CLASS} " +
            "</dev/null >/data/local/tmp/a9radio.log 2>&1 &"
        runCatching {
            runBlocking {
                LocalhostAdbSession.run(
                    gateway = LocalhostAdbSession.AndroidGateway(),
                    keysDir = appContext.filesDir.resolve("adb"),
                    clientName = LocalhostAdbSession.defaultClientName(),
                ) { execute ->
                    execute(command)
                }
            }
        }
    }

    private fun waitUntilUp() {
        repeat(20) {
            if (talk(A9RadioHalProtocol.pingCommand())?.startsWith("OK") == true) return
            Thread.sleep(150)
        }
    }

    companion object {
        private val UTF8 = Charset.forName("UTF-8")

        private fun shellQuote(value: String): String =
            "'" + value.replace("'", "'\\''") + "'"

        private fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    digest.update(buf, 0, n)
                }
            }
            return digest.digest().joinToString("") { byte ->
                String.format(Locale.US, "%02x", byte.toInt() and 0xff)
            }
        }
    }
}
