package vad.dashing.tbox.esp

import android.content.Context
import androidx.core.content.edit
import vad.dashing.tbox.AppContextHolder

/**
 * Persists the last live BLE roster across process death / HU reboot.
 * Isolated SharedPreferences — not part of settings DataStore backup.
 */
object EspBleRosterStore {
    const val PREFS = "tbox_esp_ble_roster"
    private const val KEY_JSON = "roster_json"

    @Volatile
    private var loaded = false

    @Volatile
    private var usingTestStore = false

    private var testJson: String = ""

    @Volatile
    private var cached: EspBleRosterSnapshot = EspBleRosterSnapshot()

    fun load(context: Context? = AppContextHolder.appContextOrNull): EspBleRosterSnapshot {
        ensureLoaded(context)
        return cached
    }

    fun save(
        snapshot: EspBleRosterSnapshot,
        context: Context? = AppContextHolder.appContextOrNull,
    ) {
        ensureLoaded(context)
        cached = snapshot
        val encoded = EspBleRosterCodec.encode(snapshot)
        if (usingTestStore) {
            testJson = encoded
            return
        }
        val app = context?.applicationContext ?: AppContextHolder.appContextOrNull ?: return
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit { putString(KEY_JSON, encoded) }
    }

    fun clear(context: Context? = AppContextHolder.appContextOrNull) {
        save(EspBleRosterSnapshot(), context)
    }

    /** Unit tests: in-memory prefs stand-in. */
    fun useTestStore(initial: EspBleRosterSnapshot = EspBleRosterSnapshot()) {
        usingTestStore = true
        loaded = true
        cached = initial
        testJson = EspBleRosterCodec.encode(initial)
    }

    fun resetTestStore() {
        usingTestStore = false
        loaded = false
        testJson = ""
        cached = EspBleRosterSnapshot()
    }

    private fun ensureLoaded(context: Context?) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            if (usingTestStore) {
                cached = EspBleRosterCodec.decode(testJson)
                loaded = true
                return
            }
            val app = context?.applicationContext ?: AppContextHolder.appContextOrNull
            cached = if (app == null) {
                EspBleRosterSnapshot()
            } else {
                val raw = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(KEY_JSON, "")
                    .orEmpty()
                EspBleRosterCodec.decode(raw)
            }
            loaded = true
        }
    }
}
