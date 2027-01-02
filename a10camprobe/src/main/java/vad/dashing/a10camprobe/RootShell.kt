package vad.dashing.a10camprobe

import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import vad.dashing.tbox.adb.AdbAuthKeys
import vad.dashing.tbox.adb.AdbConnection
import vad.dashing.tbox.adb.AdbTcpTransport

/** Root command through the head unit's own adbd. The app itself cannot execute su. */
internal class RootShell private constructor(private val connection: AdbConnection) : AutoCloseable {
    fun root(command: String): String {
        require('\'' !in command) { "single quote in root command" }
        val result = connection.execute("su 0 sh -c '$command'")
        if (result.exitCode != null && result.exitCode != 0) {
            throw IOException(result.stderr.ifBlank { result.stdout }.trim().ifBlank { "exit ${result.exitCode}" })
        }
        return result.stdout
    }

    override fun close() {
        connection.close()
    }

    companion object {
        fun open(keysDir: File): RootShell {
            val transport = AdbTcpTransport.connect("127.0.0.1", 5555, timeoutMs = 8_000)
            val connection = try {
                transport.setReadTimeoutMs(180_000)
                AdbConnection(transport, AdbAuthKeys.loadOrCreate(keysDir), "a10camprobe")
            } catch (error: Exception) {
                runCatching { transport.close() }
                throw error
            }
            try {
                connection.connect()
            } catch (error: Exception) {
                connection.close()
                throw error
            }
            return RootShell(connection)
        }

        fun portOpen(): Boolean = try {
            Socket().use { it.connect(InetSocketAddress("127.0.0.1", 5555), 300) }
            true
        } catch (_: IOException) {
            false
        }
    }
}
