package vad.dashing.tbox.newyear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import java.time.LocalDate
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import vad.dashing.tbox.SettingsManager
import vad.dashing.tbox.TboxRepository

private const val TAG = "NewYearGreeting"

/** Runs one greeting attempt; cancel the calling job to abandon it before the window appears. */
internal suspend fun runNewYearGreeting(context: Context, settingsManager: SettingsManager) {
    val appContext = context.applicationContext
    NewYearGreetingRunner(
        today = LocalDate::now,
        readState = { settingsManager.newYearGreetingStateFlow.first() },
        markYearShown = settingsManager::markNewYearGreetingShown,
        bootStore = PrefsNewYearGreetingBootStore(appContext),
        clockChanges = clockChanges(appContext),
        prepareSounds = {
            try {
                SoundPoolNewYearGreetingSounds(appContext)
            } catch (e: Exception) {
                TboxRepository.addLog("WARN", TAG, "no sound: ${e.message}")
                SilentNewYearGreetingSounds
            }
        },
        canShow = { NewYearGreetingOverlayController.canShow(appContext) },
        show = { year, sounds, isWanted ->
            NewYearGreetingOverlayController.show(appContext, year, sounds, isWanted)
        },
        log = { level, message -> TboxRepository.addLog(level, TAG, message) },
    ).run()
}

private fun clockChanges(context: Context): Flow<Unit> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            trySend(Unit)
        }
    }
    val filter = IntentFilter().apply {
        addAction(Intent.ACTION_TIME_CHANGED)
        addAction(Intent.ACTION_TIMEZONE_CHANGED)
    }
    ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    // The clock may have changed between the previous check and the registration.
    trySend(Unit)
    awaitClose { context.unregisterReceiver(receiver) }
}
