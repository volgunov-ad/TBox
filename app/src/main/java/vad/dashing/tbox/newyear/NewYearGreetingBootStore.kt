package vad.dashing.tbox.newyear

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import vad.dashing.tbox.automation.BackgroundServiceStartHistory

/** Remembers that the greeting was already shown since the head unit was switched on. */
internal interface NewYearGreetingBootStore {
    fun isShownThisBoot(): Boolean
    fun markShown()
    fun clear()
}

/** Not part of the settings backup: the mark is meaningless on another boot or device. */
internal class PrefsNewYearGreetingBootStore(context: Context) : NewYearGreetingBootStore {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun isShownThisBoot(): Boolean = isSameBootMark(
        savedBootId = prefs.getLong(KEY_BOOT_ID, 0L),
        nowBootId = currentBootId(),
        savedBootUuid = prefs.getString(KEY_BOOT_UUID, "").orEmpty(),
        nowBootUuid = BackgroundServiceStartHistory.currentBootUuid(),
    )

    /** Synchronous, so a crash while drawing cannot replay the greeting on every sticky restart. */
    override fun markShown() {
        prefs.edit(commit = true) {
            putLong(KEY_BOOT_ID, currentBootId())
            putString(KEY_BOOT_UUID, BackgroundServiceStartHistory.currentBootUuid())
        }
    }

    override fun clear() {
        prefs.edit(commit = true) { clear() }
    }

    private fun currentBootId(): Long = BackgroundServiceStartHistory.currentBootId(
        appContext,
        System.currentTimeMillis(),
        SystemClock.elapsedRealtime(),
    )

    private companion object {
        const val PREFS = "new_year_greeting"
        const val KEY_BOOT_ID = "shown_boot_id"
        const val KEY_BOOT_UUID = "shown_boot_uuid"
    }
}

/** Kernel uuids decide when both are known: a boot counter may lag early after power-on. */
internal fun isSameBootMark(
    savedBootId: Long,
    nowBootId: Long,
    savedBootUuid: String,
    nowBootUuid: String,
): Boolean =
    if (savedBootUuid.isNotBlank() && nowBootUuid.isNotBlank()) {
        savedBootUuid.trim() == nowBootUuid.trim()
    } else {
        BackgroundServiceStartHistory.sameBoot(savedBootId, nowBootId)
    }
