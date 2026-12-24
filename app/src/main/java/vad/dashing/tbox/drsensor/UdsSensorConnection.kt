package vad.dashing.tbox.drsensor

import android.net.LocalSocket
import android.net.LocalSocketAddress
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream

/** Byte pipe to the A9 `uds-sensor` source. */
internal interface UdsSensorConnection : Closeable {
    val input: InputStream
    val output: OutputStream
}

/** Production connection: abstract LocalSocket `uds-sensor`. */
internal class LocalSocketUdsSensorConnection private constructor(
    private val socket: LocalSocket,
) : UdsSensorConnection {
    override val input: InputStream = socket.inputStream
    override val output: OutputStream = socket.outputStream

    override fun close() {
        socket.close()
    }

    companion object {
        fun open(): LocalSocketUdsSensorConnection {
            val sock = LocalSocket()
            sock.connect(
                LocalSocketAddress(SOCKET_NAME, LocalSocketAddress.Namespace.ABSTRACT),
            )
            sock.soTimeout = SOCKET_TIMEOUT_MS
            return LocalSocketUdsSensorConnection(sock)
        }

        private const val SOCKET_NAME = "uds-sensor"
        private const val SOCKET_TIMEOUT_MS = 5_000
    }
}
