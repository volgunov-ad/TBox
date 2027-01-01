package vad.dashing.tbox.newyear

import java.time.LocalDate
import java.time.Month

/**
 * Persisted greeting flags. Years are compared for equality only, so a year written while the
 * head-unit clock was wrong never blocks later seasons.
 */
data class NewYearGreetingState(
    /** Season in which the greeting was already shown; 0 = never. */
    val playedYear: Int = 0,
    /** Season in which the greeting must not be shown; 0 = none. */
    val suppressedYear: Int = 0,
)

enum class NewYearGreetingDecision {
    PLAY,
    /** The head-unit clock shows a year before this feature existed. */
    CLOCK_UNSET,
    OUTSIDE_WINDOW,
    SWITCHED_OFF,
}

/** What the settings switch explains to the user. */
enum class NewYearGreetingStatus(val enabled: Boolean) {
    ONCE(true),
    EVERY_START(true),
    ALREADY_SHOWN(false),
    SKIPPED(false),
}

object NewYearGreetingPolicy {
    const val START_DELAY_MS = 10_000L

    /** How long after the service start a clock correction may still trigger the greeting. */
    const val CLOCK_RECHECK_WINDOW_MS = 120_000L

    /** A10 clocks were seen stuck at 2021-01-01, which is inside the date window. */
    const val MIN_PLAUSIBLE_YEAR = 2027

    const val LAST_DAY_OF_JANUARY_WINDOW = 10

    fun isInWindow(date: LocalDate): Boolean =
        date.month == Month.JANUARY && date.dayOfMonth <= LAST_DAY_OF_JANUARY_WINDOW

    /** New Year the flags refer to: the current one during the window, else the upcoming one. */
    fun seasonYear(date: LocalDate): Int =
        (if (isInWindow(date)) date.year else date.year + 1).coerceAtLeast(MIN_PLAUSIBLE_YEAR)

    fun decide(date: LocalDate, state: NewYearGreetingState): NewYearGreetingDecision = when {
        date.year < MIN_PLAUSIBLE_YEAR -> NewYearGreetingDecision.CLOCK_UNSET
        !isInWindow(date) -> NewYearGreetingDecision.OUTSIDE_WINDOW
        state.suppressedYear == date.year -> NewYearGreetingDecision.SWITCHED_OFF
        else -> NewYearGreetingDecision.PLAY
    }

    /** The first show of a season switches the greeting off; later shows change nothing. */
    fun afterShown(state: NewYearGreetingState, year: Int): NewYearGreetingState =
        if (state.playedYear == year) state else NewYearGreetingState(year, year)

    fun withEnabled(
        state: NewYearGreetingState,
        season: Int,
        enabled: Boolean,
    ): NewYearGreetingState = state.copy(suppressedYear = if (enabled) 0 else season)

    fun status(state: NewYearGreetingState, season: Int): NewYearGreetingStatus {
        val played = state.playedYear == season
        return if (state.suppressedYear == season) {
            if (played) NewYearGreetingStatus.ALREADY_SHOWN else NewYearGreetingStatus.SKIPPED
        } else {
            if (played) NewYearGreetingStatus.EVERY_START else NewYearGreetingStatus.ONCE
        }
    }
}
