package vad.dashing.tbox.automation

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import vad.dashing.tbox.AppContextHolder

/**
 * Persists each successful background-service start (Running / pipeline ready / ServiceReady)
 * and exposes the **previous** start for External API / automations.
 *
 * Clocks:
 * - [previous_background_service_start_epoch_s][AutomationSignalId.PREVIOUS_BACKGROUND_SERVICE_START_EPOCH_S]
 *   stays a wall-clock Unix epoch (`System.currentTimeMillis`).
 * - [minutes_since_previous_background_service_start][AutomationSignalId.MINUTES_SINCE_PREVIOUS_BACKGROUND_SERVICE_START]
 *   prefers [SystemClock.elapsedRealtime] while the previous start is still on the **same boot**
 *   ([Settings.Global.BOOT_COUNT], or wall-minus-elapsed fallback when the count is missing),
 *   so NTP / user clock jumps do not false-trigger «≤ N min since previous start».
 * - Across reboot there is no monotonic age; minutes fall back to wall-clock delta
 *   (documented skew risk). Legacy prefs with only an epoch also use wall-clock.
 *
 * Semantics:
 * - Prefs hold the last successful start mark (epoch + elapsed + boot id).
 * - Before the current session records Ready, that stored mark is the previous/last start.
 * - On the **first** Ready in this process the stored mark becomes the in-memory previous
 *   for this session, and prefs advance to now — so minutes-since stays anchored to the
 *   prior start, not the current one.
 * - A second Ready in the same process (stuck relaunch / new [AutomationEngine]) must **not**
 *   rotate again: that would set previous to the prior Ready (~0 minutes). Prefs still refresh
 *   to the latest Ready so a future process sees the newest successful start.
 */
internal object BackgroundServiceStartHistory {
    const val PREFS = "tbox_background_service_start"
    const val KEY_LAST_START_EPOCH_MS = "last_successful_start_epoch_ms"
    const val KEY_LAST_START_ELAPSED_MS = "last_successful_start_elapsed_ms"
    const val KEY_LAST_START_BOOT_ID = "last_successful_start_boot_id"
    const val SAMPLE_PERIOD_MS = 5_000L

    /**
     * Boot-count values stay far below this. Larger ids are the wall-minus-elapsed fallback,
     * which may differ by a few seconds and is compared with a window (same as DclInstall).
     */
    private const val WALL_MARK_MIN = 1_000_000L
    private const val WALL_MARK_SLOP_MS = 15_000L
    private const val UNKNOWN_ELAPSED_MS = -1L
    private const val UNKNOWN_BOOT_ID = 0L

    data class StartMark(
        val epochMs: Long,
        val elapsedMs: Long = UNKNOWN_ELAPSED_MS,
        val bootId: Long = UNKNOWN_BOOT_ID,
    )

    @Volatile
    private var sessionPrevious: StartMark? = null

    @Volatile
    private var prefsPeeked: Boolean = false

    @Volatile
    private var rotatedThisSession: Boolean = false

    /** In-memory prefs stand-in for JVM unit tests (null = real SharedPreferences). */
    @Volatile
    private var testMark: StartMark? = null

    @Volatile
    private var usingTestStore: Boolean = false

    /** Optional boot-id override for JVM tests (null → read [Settings.Global.BOOT_COUNT] / fallback). */
    @Volatile
    private var testBootId: Long? = null

    fun recordSuccessfulStart(
        context: Context? = AppContextHolder.appContextOrNull,
        nowEpochMs: Long = System.currentTimeMillis(),
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
        bootId: Long = currentBootId(context, nowEpochMs, nowElapsedMs),
    ) {
        if (!rotatedThisSession) {
            val previous = readStoredMark(context)
            sessionPrevious = previous.takeIf { it.epochMs > 0L }
            prefsPeeked = true
            rotatedThisSession = true
        }
        // Refresh persisted "last" even on a repeat Ready; do not re-rotate sessionPrevious.
        writeStoredMark(
            context,
            StartMark(
                epochMs = nowEpochMs.coerceAtLeast(0L),
                elapsedMs = nowElapsedMs.coerceAtLeast(0L),
                bootId = bootId,
            ),
        )
    }

    /**
     * Wall-clock epoch ms of the previous successful start, or null when none is known
     * (first-ever start / cleared prefs).
     */
    fun previousStartEpochMs(context: Context? = AppContextHolder.appContextOrNull): Long? =
        previousStartMark(context)?.epochMs

    fun previousStartMark(context: Context? = AppContextHolder.appContextOrNull): StartMark? {
        ensurePeeked(context)
        return sessionPrevious?.takeIf { it.epochMs > 0L }
    }

    /**
     * Whole minutes since the previous successful start, or null when unknown.
     * Same-boot age uses [nowElapsedMs]; otherwise wall-clock [nowEpochMs].
     */
    fun minutesSincePreviousStart(
        context: Context? = AppContextHolder.appContextOrNull,
        nowEpochMs: Long = System.currentTimeMillis(),
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
        bootId: Long = currentBootId(context, nowEpochMs, nowElapsedMs),
    ): Double? = minutesSince(previousStartMark(context), nowEpochMs, nowElapsedMs, bootId)

    /** Previous start as whole Unix epoch seconds, or null when unknown. */
    fun previousStartEpochSeconds(
        context: Context? = AppContextHolder.appContextOrNull,
    ): Double? = epochSeconds(previousStartEpochMs(context))

    fun minutesSince(
        previous: StartMark?,
        nowEpochMs: Long,
        nowElapsedMs: Long = nowEpochMs,
        nowBootId: Long = UNKNOWN_BOOT_ID,
    ): Double? {
        val mark = previous ?: return null
        if (mark.epochMs <= 0L) return null
        if (
            sameBoot(mark.bootId, nowBootId) &&
            mark.elapsedMs >= 0L &&
            nowElapsedMs >= mark.elapsedMs
        ) {
            return ((nowElapsedMs - mark.elapsedMs) / 60_000L).toDouble()
        }
        return ((nowEpochMs - mark.epochMs).coerceAtLeast(0L) / 60_000L).toDouble()
    }

    fun epochSeconds(previousEpochMs: Long?): Double? {
        val previous = previousEpochMs ?: return null
        if (previous <= 0L) return null
        return (previous / 1000L).toDouble()
    }

    fun sameBoot(savedBootId: Long, nowBootId: Long): Boolean {
        if (savedBootId == UNKNOWN_BOOT_ID || nowBootId == UNKNOWN_BOOT_ID) return false
        if (savedBootId == nowBootId) return true
        if (savedBootId < WALL_MARK_MIN || nowBootId < WALL_MARK_MIN) return false
        val delta = kotlin.math.abs(savedBootId - nowBootId)
        return delta < WALL_MARK_SLOP_MS
    }

    fun bootMark(wallMs: Long, elapsedMs: Long): Long = wallMs - elapsedMs

    fun currentBootId(
        context: Context? = AppContextHolder.appContextOrNull,
        nowEpochMs: Long = System.currentTimeMillis(),
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
    ): Long {
        testBootId?.let { return it }
        val app = context?.applicationContext
        if (app != null) {
            try {
                val count = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, 0)
                if (count > 0) return count.toLong()
            } catch (_: Throwable) {
                // Fall through to wall-minus-elapsed.
            }
        }
        return bootMark(nowEpochMs, nowElapsedMs)
    }

    internal fun useInMemoryStoreForTests(
        storedEpochMs: Long = -1L,
        storedElapsedMs: Long = UNKNOWN_ELAPSED_MS,
        storedBootId: Long = UNKNOWN_BOOT_ID,
        bootId: Long? = null,
    ) {
        usingTestStore = true
        testMark = storedEpochMs.takeIf { it > 0L }?.let {
            StartMark(epochMs = it, elapsedMs = storedElapsedMs, bootId = storedBootId)
        }
        testBootId = bootId
        sessionPrevious = null
        prefsPeeked = false
        rotatedThisSession = false
    }

    internal fun resetForTests() {
        usingTestStore = false
        testMark = null
        testBootId = null
        sessionPrevious = null
        prefsPeeked = false
        rotatedThisSession = false
    }

    /** Drop in-memory session rotation so the next peek re-reads the stored mark (tests). */
    internal fun forgetSessionForTests() {
        sessionPrevious = null
        prefsPeeked = false
        rotatedThisSession = false
    }

    private fun ensurePeeked(context: Context?) {
        if (prefsPeeked || rotatedThisSession) return
        sessionPrevious = readStoredMark(context).takeIf { it.epochMs > 0L }
        prefsPeeked = true
    }

    private fun readStoredMark(context: Context?): StartMark {
        if (usingTestStore) {
            return testMark ?: StartMark(epochMs = -1L)
        }
        val app = context?.applicationContext
            ?: return StartMark(epochMs = -1L)
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return StartMark(
            epochMs = prefs.getLong(KEY_LAST_START_EPOCH_MS, -1L),
            elapsedMs = prefs.getLong(KEY_LAST_START_ELAPSED_MS, UNKNOWN_ELAPSED_MS),
            bootId = prefs.getLong(KEY_LAST_START_BOOT_ID, UNKNOWN_BOOT_ID),
        )
    }

    private fun writeStoredMark(context: Context?, mark: StartMark) {
        if (usingTestStore) {
            testMark = mark
            return
        }
        val app = context?.applicationContext ?: return
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_START_EPOCH_MS, mark.epochMs)
            .putLong(KEY_LAST_START_ELAPSED_MS, mark.elapsedMs)
            .putLong(KEY_LAST_START_BOOT_ID, mark.bootId)
            .apply()
    }
}
