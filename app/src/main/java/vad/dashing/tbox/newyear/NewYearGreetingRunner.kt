package vad.dashing.tbox.newyear

import java.time.LocalDate
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One greeting attempt per service start: wait, check the date and the flags, show, remember.
 *
 * @param clockChanges emits once on subscription (the receiver is registered) and then on every
 *   clock or time-zone change.
 * @param show must add no window once `isWanted` returns false: the service may stop while the
 *   call is on its way to the main thread.
 */
internal class NewYearGreetingRunner(
    private val today: () -> LocalDate,
    private val readState: suspend () -> NewYearGreetingState,
    private val markYearShown: suspend (year: Int) -> Unit,
    private val bootStore: NewYearGreetingBootStore,
    private val clockChanges: Flow<Unit>,
    private val prepareSounds: () -> NewYearGreetingSounds,
    private val canShow: suspend () -> Boolean,
    private val show: suspend (
        year: Int,
        sounds: NewYearGreetingSounds,
        isWanted: () -> Boolean,
    ) -> Boolean,
    private val log: (level: String, message: String) -> Unit,
) {
    suspend fun run() {
        if (bootStore.isShownThisBoot()) return
        var sounds: NewYearGreetingSounds? = null
        var handedOver = false
        try {
            if (decide() == NewYearGreetingDecision.PLAY) sounds = prepareSounds()
            delay(NewYearGreetingPolicy.START_DELAY_MS)
            if (!awaitPlayDecision()) return
            if (!canShow()) {
                log("WARN", "not shown: no overlay permission and no accessibility service")
                return
            }
            val year = today().year
            val readySounds = sounds ?: prepareSounds().also { sounds = it }
            bootStore.markShown()
            val job = currentCoroutineContext().job
            // The window and its flag must not be separated by a service stop.
            withContext(NonCancellable) {
                handedOver = show(year, readySounds) { job.isActive }
                if (handedOver) markYearShown(year) else bootStore.clear()
            }
        } finally {
            if (!handedOver) sounds?.release()
        }
    }

    private suspend fun decide(): NewYearGreetingDecision =
        NewYearGreetingPolicy.decide(today(), readState())

    /** A wrong date may be corrected shortly after boot; a switched-off greeting is final. */
    private suspend fun awaitPlayDecision(): Boolean {
        val decision = decide()
        if (!decision.mayChangeWithClock()) return decision == NewYearGreetingDecision.PLAY
        val remainingMs =
            NewYearGreetingPolicy.CLOCK_RECHECK_WINDOW_MS - NewYearGreetingPolicy.START_DELAY_MS
        var last = decision
        withTimeoutOrNull(remainingMs) {
            clockChanges.first {
                last = decide()
                !last.mayChangeWithClock()
            }
        }
        if (last == NewYearGreetingDecision.CLOCK_UNSET) log("INFO", "not shown: clock is not set")
        return last == NewYearGreetingDecision.PLAY
    }

    private fun NewYearGreetingDecision.mayChangeWithClock(): Boolean = when (this) {
        NewYearGreetingDecision.CLOCK_UNSET, NewYearGreetingDecision.OUTSIDE_WINDOW -> true
        NewYearGreetingDecision.PLAY, NewYearGreetingDecision.SWITCHED_OFF -> false
    }
}
