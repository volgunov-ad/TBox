package vad.dashing.tbox.daynight

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Read-only head-unit day/night: Settings keys → normalized theme (`1` light / `2` dark).
 *
 * Registers the same four URIs as TBM [ThemeObserver] (A9 + Adayo). Debounce 1 s on change.
 * No write path, follow-toggle, or DataStore.
 */
class HeadUnitDayNightReader(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val observedUris = observedSettingUris()

    /**
     * Seeded synchronously in [init] via [readEffectiveTheme] so Compose can paint the first
     * frame with the HU palette (no light flash while waiting for a posted [start] deliver).
     */
    private val _theme: MutableStateFlow<Int>
    val theme: StateFlow<Int>

    private var observeRefCount = 0
    private var observer: ContentObserver? = null
    private var pendingDelivery: Runnable? = null
    private var lastDelivered: Int? = null

    init {
        val normalized = HeadUnitDayNightMapping.normalizeTheme(readEffectiveTheme())
        _theme = MutableStateFlow(normalized)
        theme = _theme.asStateFlow()
        lastDelivered = normalized
    }

    fun readEffectiveTheme(): Int {
        return try {
            when (HeadUnitDayNightMapping.detectSettingsStack(appContext.contentResolver)) {
                HeadUnitDayNightMapping.SettingsStack.Adayo -> {
                    HeadUnitDayNightMapping.effectiveThemeFromA10(readA10Skin())
                }
                HeadUnitDayNightMapping.SettingsStack.A9 -> {
                    HeadUnitDayNightMapping.effectiveThemeFromA9(
                        nightModeAuto = readA9AutoMode(),
                        dayNightStatus = readA9DayNightStatus(),
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Missing READ_SETTINGS; default light", e)
            HeadUnitDayNightMapping.THEME_LIGHT
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read HU day/night", e)
            HeadUnitDayNightMapping.THEME_LIGHT
        }
    }

    /**
     * Start (or retain) ContentObserver. First [start] registers URIs and delivers immediately;
     * matched [stop] calls unregister when the last client leaves.
     */
    fun start() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { start() }
            return
        }
        observeRefCount++
        if (observer != null) {
            deliverCurrent(immediate = true)
            return
        }
        val contentObserver = object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                if (uri == null || uri in observedUris) {
                    deliverCurrent(immediate = false)
                }
            }
        }
        observer = contentObserver
        try {
            val resolver = appContext.contentResolver
            observedUris.forEach { uri ->
                resolver.registerContentObserver(uri, false, contentObserver)
            }
            Log.d(TAG, "Observing HU day/night (${observedUris.size} uris)")
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException registering day/night observer", e)
            observer = null
            observeRefCount = maxOf(0, observeRefCount - 1)
            publishTheme(HeadUnitDayNightMapping.THEME_LIGHT)
            return
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register day/night observer", e)
            observer = null
            observeRefCount = maxOf(0, observeRefCount - 1)
            publishTheme(HeadUnitDayNightMapping.THEME_LIGHT)
            return
        }
        deliverCurrent(immediate = true)
    }

    fun stop() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { stop() }
            return
        }
        if (observeRefCount <= 0) return
        observeRefCount--
        if (observeRefCount > 0) return
        cancelPending()
        observer?.let { registered ->
            try {
                appContext.contentResolver.unregisterContentObserver(registered)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to unregister day/night observer", e)
            }
        }
        observer = null
        lastDelivered = null
    }

    private fun deliverCurrent(immediate: Boolean) {
        cancelPending()
        // Immediate + already on main: publish in-place (same idea as ThemeObserver.resyncFromHeadUnit)
        // so a second client [start] / post-[init] refresh does not wait for another looper pass.
        if (immediate && Looper.myLooper() == Looper.getMainLooper()) {
            publishTheme(readEffectiveTheme())
            return
        }
        val delivery = Runnable {
            pendingDelivery = null
            publishTheme(readEffectiveTheme())
        }
        pendingDelivery = delivery
        if (immediate) {
            mainHandler.post(delivery)
        } else {
            mainHandler.postDelayed(delivery, THEME_CHANGE_DEBOUNCE_MS)
        }
    }

    private fun publishTheme(raw: Int) {
        val normalized = HeadUnitDayNightMapping.normalizeTheme(raw)
        if (lastDelivered == normalized) return
        lastDelivered = normalized
        _theme.value = normalized
    }

    private fun cancelPending() {
        pendingDelivery?.let { mainHandler.removeCallbacks(it) }
        pendingDelivery = null
    }

    private fun readA9AutoMode(): Int {
        return runCatching {
            Settings.Global.getInt(
                appContext.contentResolver,
                HeadUnitDayNightMapping.A9_NIGHT_MODE_AUTO_KEY,
                HeadUnitDayNightMapping.A9_NIGHT_MODE_AUTO,
            )
        }.getOrDefault(HeadUnitDayNightMapping.A9_NIGHT_MODE_AUTO)
    }

    private fun readA9DayNightStatus(): Int {
        return runCatching {
            Settings.System.getInt(
                appContext.contentResolver,
                HeadUnitDayNightMapping.A9_DAY_NIGHT_STATUS_KEY,
                HeadUnitDayNightMapping.THEME_LIGHT,
            )
        }.getOrDefault(HeadUnitDayNightMapping.THEME_LIGHT)
    }

    private fun readA10Skin(): Int {
        return runCatching {
            Settings.Global.getInt(
                appContext.contentResolver,
                HeadUnitDayNightMapping.A10_SKIN_KEY,
                HeadUnitDayNightMapping.A10_SKIN_NIGHT,
            )
        }.getOrDefault(HeadUnitDayNightMapping.A10_SKIN_NIGHT)
    }

    companion object {
        private const val TAG = "HuDayNightReader"
        const val THEME_CHANGE_DEBOUNCE_MS = 1_000L

        fun observedSettingUris(): Set<Uri> = setOf(
            Settings.Global.getUriFor(HeadUnitDayNightMapping.A9_NIGHT_MODE_AUTO_KEY),
            Settings.System.getUriFor(HeadUnitDayNightMapping.A9_DAY_NIGHT_STATUS_KEY),
            Settings.Global.getUriFor(HeadUnitDayNightMapping.A10_SKIN_KEY),
            Settings.Global.getUriFor(HeadUnitDayNightMapping.A10_AUTO_SKIN_KEY),
        )

        /** One reader per process; Compose screens [acquire]/ [release]. */
        @Volatile
        private var shared: HeadUnitDayNightReader? = null

        fun obtain(context: Context): HeadUnitDayNightReader {
            shared?.let { return it }
            synchronized(this) {
                shared?.let { return it }
                return HeadUnitDayNightReader(context).also { shared = it }
            }
        }

        /** Test hook: drop the process-wide instance. */
        fun resetSharedForTests() {
            shared?.forceResetForTests()
            shared = null
            HeadUnitDayNightMapping.settingsStackOverride = null
        }
    }

    private fun forceResetForTests() {
        cancelPending()
        observer?.let { registered ->
            runCatching { appContext.contentResolver.unregisterContentObserver(registered) }
        }
        observer = null
        observeRefCount = 0
        lastDelivered = null
        _theme.value = HeadUnitDayNightMapping.THEME_LIGHT
    }
}

