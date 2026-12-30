package vad.dashing.camd

import android.util.Log
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * One line in, one line out, on localhost only.
 * OPEN <id> <x> <y> <w> <h> [0|90|180|270 [flipH [flipV]]] [crop=cx,cy,cw,ch] [shape=circle]
 * OPEN preset=<name> <x> <y> <w> <h> [shape=circle]
 * CLOSE
 * CLOSE <id>
 * AVM ON|OFF
 * REC ON|OFF
 * REC SOS (alias REC SAVE)
 * STATUS
 * PRESETS
 * SNAP <id> [count=N] [interval=мс]
 * SNAP preset=<имя> [count=N] [interval=мс]
 * SNAP FREE <req>
 *
 * Listen loop is supervised: bind/accept failures retry with backoff (P1-2 / P1-5).
 * [stop] closes the [ServerSocket] so a stuck accept wakes and the thread exits.
 * Client handlers run on a bounded pool ([CamdApiClientLimit.MAX_CONCURRENT], P2-3).
 */
class CamdApiServer internal constructor(
    private val engine: CamdEngine,
    private val windows: CameraWindows? = null,
    private val recorder: RecorderController? = null,
    private val snaps: SnapController? = null,
    private val clientTimeoutMs: Int = CLIENT_TIMEOUT_MS,
    private val port: Int = DaemonScripts.API_PORT,
    private val sleeper: (Long) -> Unit = { ms -> Thread.sleep(ms) },
    /** Test seam: override to simulate a failed bind without racing SO_REUSEADDR. */
    private val binder: (ServerSocket) -> Unit = { server ->
        server.bind(
            InetSocketAddress(InetAddress.getByName("127.0.0.1"), port),
            8,
        )
    },
    private val maxClientThreads: Int = CamdApiClientLimit.MAX_CONCURRENT,
) {

    @Volatile
    private var running = false

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var clientExecutor: ExecutorService? = null

    private val generation = AtomicInteger(0)

    fun start() {
        if (running) return
        running = true
        ensureClientPool()
        val gen = generation.incrementAndGet()
        thread(name = "camd-api", isDaemon = true) {
            supervise(gen)
        }
    }

    /** Stop accepting and close the listen socket (idempotent). */
    fun stop() {
        running = false
        generation.incrementAndGet()
        val socket = serverSocket
        serverSocket = null
        runCatching { socket?.close() }
        val pool = clientExecutor
        clientExecutor = null
        pool?.shutdownNow()
    }

    /** True while the supervisor intends to keep listening. */
    fun isRunning(): Boolean = running

    private fun ensureClientPool() {
        val existing = clientExecutor
        if (existing != null && !existing.isShutdown) return
        clientExecutor = Executors.newFixedThreadPool(maxClientThreads.coerceAtLeast(1)) { runnable ->
            Thread(runnable, "camd-api-client").apply { isDaemon = true }
        }
    }

    private fun supervise(gen: Int) {
        var backoffMs = CamdApiListenBackoff.INITIAL_MS
        while (running && generation.get() == gen) {
            var server: ServerSocket? = null
            try {
                server = ServerSocket()
                server.reuseAddress = true
                binder(server)
                serverSocket = server
                ensureClientPool()
                backoffMs = CamdApiListenBackoff.INITIAL_MS
                // Log stubs throw in JVM unit tests — never let logging kill the supervisor.
                runCatching { Log.i(TAG, "API слушает $port") }
                while (running && generation.get() == gen) {
                    val socket = server.accept()
                    val pool = clientExecutor
                    if (pool == null || pool.isShutdown) {
                        runCatching { socket.close() }
                        continue
                    }
                    try {
                        pool.execute { serveClient(socket) }
                    } catch (_: java.util.concurrent.RejectedExecutionException) {
                        runCatching { socket.close() }
                    }
                }
            } catch (error: Throwable) {
                if (!running || generation.get() != gen) break
                // Closing the socket from [stop] wakes accept with SocketException — expected.
                if (error is SocketException && !running) break
                runCatching {
                    Log.e(TAG, "API не слушает $port — повтор через ${backoffMs}ms", error)
                }
                runCatching { server?.close() }
                if (serverSocket === server) serverSocket = null
                try {
                    sleeper(backoffMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
                backoffMs = CamdApiListenBackoff.next(backoffMs)
            } finally {
                runCatching { server?.close() }
                if (serverSocket === server) serverSocket = null
            }
        }
        // Only clear [running] for this generation — a newer start() must keep it true.
        if (generation.get() == gen) {
            running = false
        }
        runCatching { Log.i(TAG, "API supervisor остановлен (port=$port gen=$gen)") }
    }

    internal fun serveClient(socket: Socket) {
        runCatching { socket.soTimeout = clientTimeoutMs }
        try {
            socket.use { client ->
                val request = client.getInputStream().bufferedReader().readLine() ?: return
                val reply = reply(request)
                if (clientGone(client)) {
                    snaps?.discardUndelivered(reply)
                    return
                }
                try {
                    client.getOutputStream().write((reply + "\n").toByteArray())
                    client.getOutputStream().flush()
                } catch (error: Throwable) {
                    snaps?.discardUndelivered(reply)
                    throw error
                }
            }
        } catch (_: SocketTimeoutException) {
        } catch (error: Throwable) {
            runCatching { Log.e(TAG, "запрос API", error) }
        }
    }

    /**
     * After SNAP the client is waiting for the reply and sends nothing more.
     * A closed localhost socket then reads as EOF. A live client times out.
     * If the close is not visible yet, the 60 s TTL still removes the files.
     */
    private fun clientGone(client: Socket): Boolean {
        if (client.isClosed) return true
        val previous = client.soTimeout
        return try {
            client.soTimeout = 1
            client.getInputStream().read() < 0
        } catch (_: SocketTimeoutException) {
            false
        } catch (_: Throwable) {
            true
        } finally {
            runCatching { client.soTimeout = previous }
        }
    }

    fun reply(request: String): String {
        val command = CamdCommands.parse(request) ?: return "ERR bad_command"
        return when (command) {
            is CamdCommand.Open -> windows?.let { "OK " + it.open(command) } ?: "ERR no_windows"
            is CamdCommand.Close -> windows?.let { "OK " + it.close(command.inputId) } ?: "ERR no_windows"
            CamdCommand.CloseAll -> windows?.let { "OK " + it.closeAll() } ?: "ERR no_windows"
            is CamdCommand.SetKeepAvm -> windows?.let { "OK " + it.setKeepAvmStopped(command.keep) } ?: "ERR no_windows"
            is CamdCommand.SetRecorderEnabled ->
                recorder?.let { "OK " + it.applyEnabledFromApi(command.enabled) } ?: "ERR no_recorder"
            CamdCommand.RecorderEmergencySave ->
                recorder?.let { "OK " + it.requestEmergencySave() } ?: "ERR no_recorder"
            CamdCommand.Status -> {
                val base = (windows?.status() ?: engine.status()).ifBlank { "state=unknown" }
                val rec = recorder?.statusFlags().orEmpty()
                "OK " + if (rec.isEmpty()) base else "$base $rec"
            }
            CamdCommand.ListPresets -> windows?.let { "OK " + it.presetsListing() } ?: "ERR no_windows"
            is CamdCommand.Snap -> snaps?.snap(command) ?: "ERR no_windows"
            is CamdCommand.SnapFree -> {
                snaps?.free(command.req)
                if (snaps != null) "OK state=freed req=${command.req}" else "ERR no_windows"
            }
        }
    }

    private companion object {
        const val TAG = "CamdApi"
        const val CLIENT_TIMEOUT_MS = 5_000
    }
}
