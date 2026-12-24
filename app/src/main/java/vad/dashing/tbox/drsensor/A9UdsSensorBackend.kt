package vad.dashing.tbox.drsensor

import android.os.SystemClock
import android.util.Log
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.charset.Charset
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * A9 Mengbo FactoryMode path: LocalSocket abstract name `uds-sensor`.
 */
class A9UdsSensorBackend internal constructor(
    private val openConnection: () -> UdsSensorConnection = { LocalSocketUdsSensorConnection.open() },
    private val reconnectDelayMs: Long = RECONNECT_MS,
    private val elapsedRealtimeMs: () -> Long = { SystemClock.elapsedRealtime() },
) : DrSensorBackend {
    constructor() : this(
        openConnection = { LocalSocketUdsSensorConnection.open() },
        reconnectDelayMs = RECONNECT_MS,
        elapsedRealtimeMs = { SystemClock.elapsedRealtime() },
    )

    override val source: DrSensorSource = DrSensorSource.A9_UDS

    private val running = AtomicBoolean(false)
    private var worker: Thread? = null
    @Volatile
    private var connection: UdsSensorConnection? = null

    private var gyroYaw: Float? = null
    private var gyroPitch: Float? = null
    private var gyroRoll: Float? = null
    private var gyroTemp: Float? = null
    private var accelX: Float? = null
    private var accelY: Float? = null
    private var accelZ: Float? = null
    private var statusText: String = "connecting…"

    override fun start(onUpdate: (DrSensorSnapshot) -> Unit) {
        stop()
        running.set(true)
        statusText = "connecting…"
        onUpdate(buildSnapshot())
        worker = thread(name = "a9-uds-sensor", isDaemon = true) {
            val buf = ByteArray(4096)
            var clockSent = false
            while (running.get()) {
                try {
                    val conn = openConnection()
                    connection = conn
                    statusText = "connected"
                    onUpdate(buildSnapshot())
                    val input = conn.input
                    val output = conn.output
                    while (running.get()) {
                        val n = try {
                            input.read(buf)
                        } catch (e: IOException) {
                            // Android LocalSocket throws IOException ("Try again"),
                            // not SocketTimeoutException. A quiet sensor is a pause.
                            if (!running.get()) break
                            if (isReadPause(e)) continue
                            break
                        }
                        if (!running.get()) break
                        if (n <= 0) break
                        if (!clockSent) {
                            try {
                                output.write(CLOCK_CMD)
                                output.flush()
                                clockSent = true
                            } catch (_: IOException) {
                                break
                            }
                        }
                        val raw = String(buf, 0, n, UTF8)
                        applyParsed(UdsSensorParser.parse(raw))
                        statusText = "ok"
                        onUpdate(buildSnapshot())
                    }
                } catch (e: Exception) {
                    statusText = "error: ${e.javaClass.simpleName}: ${e.message}"
                    Log.d(TAG, "uds-sensor: $statusText")
                    onUpdate(buildSnapshot())
                } finally {
                    closeConnectionQuietly()
                    clockSent = false
                }
                if (running.get()) {
                    try {
                        Thread.sleep(reconnectDelayMs)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            }
        }
    }

    override fun stop() {
        running.set(false)
        closeConnectionQuietly()
        worker?.interrupt()
        worker = null
    }

    private fun applyParsed(parsed: UdsSensorParser.ParseResult) {
        parsed.gyros.lastOrNull()?.let { g ->
            gyroTemp = g.temperature
            gyroPitch = g.pitch
            gyroYaw = g.yaw
            gyroRoll = g.roll
        }
        parsed.accels.lastOrNull()?.let { a ->
            // OEM labels pitch/yaw/roll for A3D — map to X/Y/Z display fields.
            accelX = a.pitch
            accelY = a.yaw
            accelZ = a.roll
        }
    }

    private fun buildSnapshot(): DrSensorSnapshot = DrSensorSnapshot(
        source = source,
        statusText = statusText,
        gyroYaw = gyroYaw,
        gyroPitch = gyroPitch,
        gyroRoll = gyroRoll,
        gyroTemp = gyroTemp,
        accelX = accelX,
        accelY = accelY,
        accelZ = accelZ,
        lastUpdateElapsedMs = elapsedRealtimeMs(),
    )

    private fun closeConnectionQuietly() {
        try {
            connection?.close()
        } catch (_: Exception) {
        }
        connection = null
    }

    companion object {
        private const val TAG = "A9UdsSensor"
        private const val RECONNECT_MS = 2_000L
        private val UTF8: Charset = Charset.forName("UTF-8")
        internal val CLOCK_CMD = "\$SET,CLOCK,7\r\n".toByteArray(Charsets.UTF_8)

        /**
         * LocalSocket on API 28 reports a receive timeout as [IOException]
         * with errno EAGAIN ("Try again"). [SocketTimeoutException] is kept
         * for Java sockets and the unit-test fake.
         */
        internal fun isReadPause(error: IOException): Boolean {
            if (error is SocketTimeoutException) return true
            var current: Throwable? = error
            while (current != null) {
                val message = current.message.orEmpty()
                if (message.contains("Try again", ignoreCase = true) ||
                    message.contains("EAGAIN", ignoreCase = true) ||
                    message.contains("timed out", ignoreCase = true)
                ) {
                    return true
                }
                current = current.cause
            }
            return false
        }
    }
}
