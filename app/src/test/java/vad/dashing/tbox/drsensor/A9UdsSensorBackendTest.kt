package vad.dashing.tbox.drsensor

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class A9UdsSensorBackendTest {

    @Test
    fun blockingRead_publishesGyroAndAccelWithoutPollingAvailable() {
        val connections = CopyOnWriteArrayList<FakeUdsConnection>()
        val backend = newBackend(connections)
        val snapshots = CopyOnWriteArrayList<DrSensorSnapshot>()
        try {
            backend.start { snapshots += it }
            val conn = awaitConnection(connections, 1)
            conn.send(GYRO_LINE)
            awaitTrue { snapshots.any { it.gyroYaw == -0.02f } }
            val gyro = snapshots.last { it.gyroYaw != null }
            assertEquals(36.1f, gyro.gyroTemp)
            assertEquals(0.01f, gyro.gyroPitch)
            assertEquals(-0.02f, gyro.gyroYaw)
            assertEquals(0.03f, gyro.gyroRoll)
            conn.send(ACCEL_LINE)
            awaitTrue { snapshots.any { it.accelX == 1.1f } }
            val accel = snapshots.last { it.accelX != null }
            assertEquals(1.1f, accel.accelX)
            assertEquals(2.2f, accel.accelY)
            assertEquals(3.3f, accel.accelZ)
            assertEquals("ok", snapshots.last().statusText)
            assertEquals(0, conn.availableCalls.get())
        } finally {
            backend.stop()
        }
    }

    @Test
    fun clockCommand_sentOnceAfterFirstRead() {
        val connections = CopyOnWriteArrayList<FakeUdsConnection>()
        val backend = newBackend(connections)
        try {
            backend.start { }
            val conn = awaitConnection(connections, 1)
            Thread.sleep(80)
            assertEquals(0, conn.written.size())
            conn.send(GYRO_LINE)
            awaitTrue { conn.written.size() > 0 }
            assertArrayEquals(A9UdsSensorBackend.CLOCK_CMD, conn.written.toByteArray())
            conn.send(GYRO_LINE_2)
            Thread.sleep(80)
            assertArrayEquals(A9UdsSensorBackend.CLOCK_CMD, conn.written.toByteArray())
        } finally {
            backend.stop()
        }
    }

    @Test
    fun stop_unblocksReadAndDoesNotReconnect() {
        val connections = CopyOnWriteArrayList<FakeUdsConnection>()
        val backend = newBackend(connections, reconnectDelayMs = 40L)
        try {
            backend.start { }
            val conn = awaitConnection(connections, 1)
            awaitTrue { conn.readWaiting }
            backend.stop()
            assertTrue(conn.closed.await(2, TimeUnit.SECONDS))
            Thread.sleep(120)
            assertEquals(1, connections.size)
            assertTrue(workerThreads().none { it.name == "a9-uds-sensor" && it.isAlive })
        } finally {
            backend.stop()
        }
    }

    @Test
    fun readTimeout_isPauseAndKeepsClockAndValues() {
        val connections = CopyOnWriteArrayList<FakeUdsConnection>()
        val backend = newBackend(connections, reconnectDelayMs = 40L)
        val snapshots = CopyOnWriteArrayList<DrSensorSnapshot>()
        try {
            backend.start { snapshots += it }
            val conn = awaitConnection(connections, 1)
            conn.send(GYRO_LINE)
            awaitTrue { snapshots.any { it.gyroYaw == -0.02f } }
            awaitTrue { conn.written.size() > 0 }
            awaitTrue { conn.readWaiting }
            conn.throwTimeouts(2)
            awaitTrue { conn.timeoutsThrown.get() >= 2 }
            Thread.sleep(120)
            assertEquals(1, connections.size)
            assertEquals(-0.02f, snapshots.last { it.gyroYaw != null }.gyroYaw)
            conn.send(GYRO_LINE_2)
            awaitTrue { snapshots.any { it.gyroYaw == 1.5f } }
            assertArrayEquals(A9UdsSensorBackend.CLOCK_CMD, conn.written.toByteArray())
        } finally {
            backend.stop()
        }
    }

    @Test
    fun reconnect_opensNewConnectionAndSendsClockAgain() {
        val connections = CopyOnWriteArrayList<FakeUdsConnection>()
        val backend = newBackend(connections, reconnectDelayMs = 40L)
        val snapshots = CopyOnWriteArrayList<DrSensorSnapshot>()
        try {
            backend.start { snapshots += it }
            val first = awaitConnection(connections, 1)
            first.send(GYRO_LINE)
            awaitTrue { first.written.size() > 0 }
            first.eof()
            val second = awaitConnection(connections, 2)
            second.send(GYRO_LINE_2)
            awaitTrue { snapshots.any { it.gyroYaw == 1.5f } }
            awaitTrue { second.written.size() > 0 }
            assertArrayEquals(A9UdsSensorBackend.CLOCK_CMD, second.written.toByteArray())
        } finally {
            backend.stop()
        }
    }

    private fun newBackend(
        connections: CopyOnWriteArrayList<FakeUdsConnection>,
        reconnectDelayMs: Long = 2_000L,
    ): A9UdsSensorBackend = A9UdsSensorBackend(
        openConnection = {
            FakeUdsConnection().also { connections += it }
        },
        reconnectDelayMs = reconnectDelayMs,
        elapsedRealtimeMs = { 1L },
    )

    private fun awaitConnection(
        connections: CopyOnWriteArrayList<FakeUdsConnection>,
        count: Int,
    ): FakeUdsConnection {
        awaitTrue { connections.size >= count }
        return connections[count - 1]
    }

    private fun awaitTrue(timeoutMs: Long = 2_000L, pred: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (pred()) return
            Thread.sleep(10)
        }
        throw AssertionError("condition not met within ${timeoutMs}ms")
    }

    private fun workerThreads(): List<Thread> =
        Thread.getAllStackTraces().keys.toList()

    private class FakeUdsConnection : UdsSensorConnection {
        private val lock = Object()
        private val chunks = ArrayDeque<ByteArray>()
        private var leftover: ByteArray? = null
        private var leftoverOff = 0
        private var ended = false
        val written = ByteArrayOutputStream()
        val closed = CountDownLatch(1)
        val availableCalls = AtomicInteger(0)
        val timeoutsThrown = AtomicInteger(0)
        private val pendingTimeouts = AtomicInteger(0)

        @Volatile
        var readWaiting: Boolean = false
            private set

        override val input: InputStream = object : InputStream() {
            override fun read(): Int {
                val one = ByteArray(1)
                val n = read(one, 0, 1)
                return if (n <= 0) n else one[0].toInt() and 0xFF
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                synchronized(lock) {
                    while (true) {
                        if (pendingTimeouts.get() > 0) {
                            pendingTimeouts.decrementAndGet()
                            timeoutsThrown.incrementAndGet()
                            // Android 9 LocalSocket throws IOException, not SocketTimeoutException.
                            throw IOException("Try again")
                        }
                        val n = copyAvailable(b, off, len)
                        if (n > 0) return n
                        if (ended) return -1
                        readWaiting = true
                        try {
                            lock.wait()
                        } catch (e: InterruptedException) {
                            Thread.currentThread().interrupt()
                            throw IOException("interrupted", e)
                        } finally {
                            readWaiting = false
                        }
                    }
                }
            }

            override fun available(): Int {
                availableCalls.incrementAndGet()
                synchronized(lock) {
                    leftover?.let { return it.size - leftoverOff }
                    return chunks.sumOf { it.size }
                }
            }

            override fun close() {
                eof()
            }
        }

        override val output: OutputStream = written

        override fun close() {
            eof()
            closed.countDown()
        }

        fun send(text: String) {
            synchronized(lock) {
                chunks.addLast(text.toByteArray(Charsets.UTF_8))
                lock.notifyAll()
            }
        }

        fun eof() {
            synchronized(lock) {
                ended = true
                lock.notifyAll()
            }
        }

        fun throwTimeouts(count: Int) {
            pendingTimeouts.set(count)
            synchronized(lock) {
                lock.notifyAll()
            }
        }

        private fun copyAvailable(b: ByteArray, off: Int, len: Int): Int {
            if (len <= 0) return 0
            val src = leftover ?: chunks.removeFirstOrNull()?.also {
                leftover = it
                leftoverOff = 0
            } ?: return 0
            val n = minOf(len, src.size - leftoverOff)
            System.arraycopy(src, leftoverOff, b, off, n)
            leftoverOff += n
            if (leftoverOff >= src.size) {
                leftover = null
                leftoverOff = 0
            }
            return n
        }
    }

    companion object {
        private const val GYRO_LINE = "\$GYR,123.5,36.1,0.01,-0.02,0.03\r\n"
        private const val GYRO_LINE_2 = "\$GYR,124.0,36.2,0.10,1.50,0.20\r\n"
        private const val ACCEL_LINE = "\$A3D,124.0,1.1,2.2,3.3\r\n"
    }
}
