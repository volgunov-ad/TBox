package vad.dashing.tbox.radio

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Parcel
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A9 FM/AM client for the stock system service `com.tinnove.radioservice`
 * (`IWTRadioService`). Band ids: 0 AM / 1 FM. Frequency is kHz
 * (FM 87500…108000, AM 531…1629). Play/pause is [setRadioMute].
 *
 * The A9 bench HU is a stripped unit without a radio tuner, so bind/init
 * there is not evidence for a car.
 */
internal class A9RadioServiceClient(
    context: Context,
) {
    data class Snapshot(
        val available: Boolean,
        val band: RadioBand,
        val frequencyRaw: Int,
        val muted: Boolean,
        val stationName: String?,
        val bandConfirmed: Boolean,
    )

    private val appContext = context.applicationContext
    private val lock = Any()
    private var binder: IBinder? = null
    private var bound = false
    private var connectLatch: CountDownLatch? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            synchronized(lock) {
                binder = service
                connectLatch?.countDown()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            synchronized(lock) {
                binder = null
            }
        }
    }

    fun snapshot(): Snapshot {
        if (!ensureBound()) {
            return Snapshot(false, RadioBand.FM, 0, true, null, false)
        }
        val initialized = transactBool(TXN_IS_INITIALIZED) == true
        if (!initialized) {
            return Snapshot(false, RadioBand.FM, 0, true, null, false)
        }
        val bandValue = transactInt(TXN_GET_RADIO_BAND)
        val band = when (bandValue) {
            BAND_AM -> RadioBand.AM
            BAND_FM -> RadioBand.FM
            else -> RadioBand.FM
        }
        val frequency = transactIntArg(TXN_GET_FREQUENCY, if (band == RadioBand.AM) BAND_AM else BAND_FM) ?: 0
        val muted = transactBool(TXN_IS_RADIO_MUTED) ?: true
        val name = transactStringArg(TXN_GET_STATION_NAME, frequency)?.trim()?.takeIf { it.isNotEmpty() }
        return Snapshot(
            available = true,
            band = band,
            frequencyRaw = frequency,
            muted = muted,
            stationName = name,
            bandConfirmed = bandValue == BAND_AM || bandValue == BAND_FM,
        )
    }

    fun setMuted(muted: Boolean): Boolean {
        if (!ensureBound()) return false
        if (!muted) {
            transactVoid(TXN_REQUEST_FOCUS)
        }
        return transactBoolArg(TXN_SET_RADIO_MUTE, muted) != null
    }

    fun seek(next: Boolean): Boolean {
        if (!ensureBound()) return false
        transactVoidInt(TXN_SEEK_UP_DOWN, if (next) SEEK_UP else SEEK_DOWN)
        return true
    }

    fun switchBand(target: RadioBand): Boolean {
        if (target == RadioBand.DAB || !ensureBound()) return false
        transactVoidInt(TXN_SWITCH_BAND, if (target == RadioBand.AM) BAND_AM else BAND_FM)
        return true
    }

    fun close() {
        synchronized(lock) {
            if (bound) {
                runCatching { appContext.unbindService(connection) }
            }
            bound = false
            binder = null
            connectLatch = null
        }
    }

    private fun ensureBound(): Boolean {
        synchronized(lock) {
            if (binder?.isBinderAlive == true) return true
            if (!bound) {
                val intent = Intent(ACTION).setPackage(PACKAGE)
                val latch = CountDownLatch(1)
                connectLatch = latch
                bound = runCatching {
                    appContext.bindService(intent, connection, Context.BIND_AUTO_CREATE)
                }.getOrDefault(false)
                if (!bound) return false
            }
        }
        connectLatch?.await(BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        synchronized(lock) {
            return binder?.isBinderAlive == true
        }
    }

    private fun transactBool(code: Int): Boolean? = transact(code) { it.readInt() != 0 }

    private fun transactInt(code: Int): Int? = transact(code) { it.readInt() }

    private fun transactIntArg(code: Int, value: Int): Int? =
        transact(code, write = { it.writeInt(value) }) { it.readInt() }

    private fun transactStringArg(code: Int, value: Int): String? =
        transact(code, write = { it.writeInt(value) }) { it.readString() }

    private fun transactBoolArg(code: Int, value: Boolean): Boolean? =
        transact(code, write = { it.writeInt(if (value) 1 else 0) }) { it.readInt() != 0 }

    private fun transactVoid(code: Int) {
        transact(code) { Unit }
    }

    private fun transactVoidInt(code: Int, value: Int) {
        transact(code, write = { it.writeInt(value) }) { Unit }
    }

    private fun <T> transact(
        code: Int,
        write: (Parcel) -> Unit = {},
        read: (Parcel) -> T,
    ): T? {
        val remote = synchronized(lock) { binder } ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            write(data)
            remote.transact(code, data, reply, 0)
            reply.readException()
            read(reply)
        } catch (_: Throwable) {
            synchronized(lock) { binder = null }
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    companion object {
        private const val PACKAGE = "com.tinnove.radioservice"
        private const val ACTION = "com.tinnove.radioservice.action.WTRadioService"
        private const val DESCRIPTOR = "com.tinnove.radioservice.IWTRadioService"
        private const val BIND_TIMEOUT_MS = 2_500L
        private const val TXN_IS_INITIALIZED = 2
        private const val TXN_SWITCH_BAND = 3
        private const val TXN_GET_RADIO_BAND = 4
        private const val TXN_SEEK_UP_DOWN = 7
        private const val TXN_GET_FREQUENCY = 14
        private const val TXN_GET_STATION_NAME = 18
        private const val TXN_REQUEST_FOCUS = 28
        private const val TXN_SET_RADIO_MUTE = 31
        private const val TXN_IS_RADIO_MUTED = 32
        private const val BAND_AM = 0
        private const val BAND_FM = 1
        private const val SEEK_DOWN = 0
        private const val SEEK_UP = 1
    }
}
