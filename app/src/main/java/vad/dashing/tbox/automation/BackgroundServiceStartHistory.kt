package vad.dashing.tbox.automation

import android.content.Context
import vad.dashing.tbox.AppContextHolder

/**
 * Persists the wall-clock epoch of each successful background-service start
 * (Running / pipeline ready / ServiceReady) and exposes the **previous** start
 * for External API / automations.
 *
 * Clock: [System.currentTimeMillis] wall-clock epoch (not [android.os.SystemClock.elapsedRealtime]).
 * Age across reboots and process deaths is intentional; NTP / user clock jumps can skew minutes.
 *
 * Semantics:
 * - Prefs hold the last successful start epoch.
 * - Before the current session records Ready, that stored value is the previous/last start.
 * - On Ready the stored value becomes the in-memory previous for this session, and prefs
 *   advance to now — so minutes-since stays anchored to the prior start, not the current one.
 */
internal object BackgroundServiceStartHistory {
    const val PREFS = "tbox_background_service_start"
    const val KEY_LAST_START_EPOCH_MS = "last_successful_start_epoch_ms"
    const val SAMPLE_PERIOD_MS = 5_000L

    @Volatile
    private var sessionPreviousEpochMs: Long = -1L

    @Volatile
    private var prefsPeeked: Boolean = false

    @Volatile
    private var rotatedThisSession: Boolean = false

    /** In-memory prefs stand-in for JVM unit tests (null = real SharedPreferences). */
    @Volatile
    private var testEpochMs: Long? = null

    @Volatile
    private var usingTestStore: Boolean = false

    fun recordSuccessfulStart(
        context: Context? = AppContextHolder.appContextOrNull,
        nowEpochMs: Long = System.currentTimeMillis(),
    ) {
        val previous = readStoredEpochMs(context)
        sessionPreviousEpochMs = previous
        prefsPeeked = true
        rotatedThisSession = true
        writeStoredEpochMs(context, nowEpochMs.coerceAtLeast(0L))
    }

    /**
     * Wall-clock epoch ms of the previous successful start, or null when none is known
     * (first-ever start / cleared prefs).
     */
    fun previousStartEpochMs(context: Context? = AppContextHolder.appContextOrNull): Long? {
        ensurePeeked(context)
        return sessionPreviousEpochMs.takeIf { it > 0L }
    }

    /** Whole minutes from [previousStartEpochMs] to [nowEpochMs], or null when unknown. */
    fun minutesSincePreviousStart(
        context: Context? = AppContextHolder.appContextOrNull,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Double? = minutesSince(previousStartEpochMs(context), nowEpochMs)

    /** Previous start as whole Unix epoch seconds, or null when unknown. */
    fun previousStartEpochSeconds(
        context: Context? = AppContextHolder.appContextOrNull,
    ): Double? = epochSeconds(previousStartEpochMs(context))

    fun minutesSince(previousEpochMs: Long?, nowEpochMs: Long): Double? {
        val previous = previousEpochMs ?: return null
        if (previous <= 0L) return null
        return ((nowEpochMs - previous).coerceAtLeast(0L) / 60_000L).toDouble()
    }

    fun epochSeconds(previousEpochMs: Long?): Double? {
        val previous = previousEpochMs ?: return null
        if (previous <= 0L) return null
        return (previous / 1000L).toDouble()
    }

    internal fun useInMemoryStoreForTests(storedEpochMs: Long = -1L) {
        usingTestStore = true
        testEpochMs = storedEpochMs.takeIf { it > 0L }
        sessionPreviousEpochMs = -1L
        prefsPeeked = false
        rotatedThisSession = false
    }

    internal fun resetForTests() {
        usingTestStore = false
        testEpochMs = null
        sessionPreviousEpochMs = -1L
        prefsPeeked = false
        rotatedThisSession = false
    }

    private fun ensurePeeked(context: Context?) {
        if (prefsPeeked || rotatedThisSession) return
        sessionPreviousEpochMs = readStoredEpochMs(context)
        prefsPeeked = true
    }

    private fun readStoredEpochMs(context: Context?): Long {
        if (usingTestStore) return testEpochMs ?: -1L
        val app = context?.applicationContext ?: return -1L
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_START_EPOCH_MS, -1L)
    }

    private fun writeStoredEpochMs(context: Context?, epochMs: Long) {
        if (usingTestStore) {
            testEpochMs = epochMs
            return
        }
        val app = context?.applicationContext ?: return
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_START_EPOCH_MS, epochMs)
            .apply()
    }
}
