package vad.dashing.tbox.newyear

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.phone.PhoneCallState

class NewYearGreetingPolicyTest {
    private val fresh = NewYearGreetingState()

    private fun decideAt(text: String, state: NewYearGreetingState = fresh) =
        NewYearGreetingPolicy.decide(LocalDateTime.parse(text).toLocalDate(), state)

    @Test
    fun window_isJanuaryFirstToTenthInclusive() {
        assertEquals(NewYearGreetingDecision.OUTSIDE_WINDOW, decideAt("2027-12-31T23:59:59"))
        assertEquals(NewYearGreetingDecision.PLAY, decideAt("2028-01-01T00:00:00"))
        assertEquals(NewYearGreetingDecision.PLAY, decideAt("2027-01-10T23:59:59"))
        assertEquals(NewYearGreetingDecision.OUTSIDE_WINDOW, decideAt("2027-01-11T00:00:00"))
    }

    @Test
    fun clockStuckInThePast_isNotANewYear() {
        assertEquals(NewYearGreetingDecision.CLOCK_UNSET, decideAt("2021-01-01T00:00:10"))
        assertEquals(NewYearGreetingDecision.CLOCK_UNSET, decideAt("2026-01-05T12:00:00"))
    }

    @Test
    fun timeZone_decidesTheLocalDate() {
        val instant = Instant.parse("2026-12-31T18:00:00Z")
        fun decideIn(zone: String) = NewYearGreetingPolicy.decide(
            instant.atZone(ZoneId.of(zone)).toLocalDate(),
            fresh,
        )
        assertEquals(NewYearGreetingDecision.PLAY, decideIn("Asia/Shanghai"))
        assertEquals(NewYearGreetingDecision.CLOCK_UNSET, decideIn("Europe/Moscow"))
    }

    @Test
    fun seasonYear_isTheUpcomingNewYearOutsideTheWindow() {
        assertEquals(2027, NewYearGreetingPolicy.seasonYear(LocalDate.of(2027, 1, 10)))
        assertEquals(2028, NewYearGreetingPolicy.seasonYear(LocalDate.of(2027, 1, 11)))
        assertEquals(2028, NewYearGreetingPolicy.seasonYear(LocalDate.of(2027, 12, 31)))
        assertEquals(2027, NewYearGreetingPolicy.seasonYear(LocalDate.of(2021, 1, 1)))
    }

    @Test
    fun flags_followTheWholeSeason() {
        assertEquals(NewYearGreetingStatus.ONCE, NewYearGreetingPolicy.status(fresh, 2027))

        val shown = NewYearGreetingPolicy.afterShown(fresh, 2027)
        assertEquals(NewYearGreetingState(2027, 2027), shown)
        assertEquals(NewYearGreetingStatus.ALREADY_SHOWN, NewYearGreetingPolicy.status(shown, 2027))
        assertEquals(NewYearGreetingDecision.SWITCHED_OFF, decideAt("2027-01-02T08:00:00", shown))

        val again = NewYearGreetingPolicy.withEnabled(shown, 2027, enabled = true)
        assertEquals(NewYearGreetingState(2027, 0), again)
        assertEquals(NewYearGreetingStatus.EVERY_START, NewYearGreetingPolicy.status(again, 2027))
        assertEquals(NewYearGreetingDecision.PLAY, decideAt("2027-01-02T08:00:00", again))
        assertEquals(again, NewYearGreetingPolicy.afterShown(again, 2027))

        val off = NewYearGreetingPolicy.withEnabled(again, 2027, enabled = false)
        assertEquals(NewYearGreetingState(2027, 2027), off)
    }

    @Test
    fun nextYear_isShownOnceAgain() {
        listOf(NewYearGreetingState(2027, 2027), NewYearGreetingState(2027, 0)).forEach { old ->
            assertEquals(NewYearGreetingStatus.ONCE, NewYearGreetingPolicy.status(old, 2028))
            assertEquals(NewYearGreetingDecision.PLAY, decideAt("2028-01-01T09:00:00", old))
            assertEquals(
                NewYearGreetingState(2028, 2028),
                NewYearGreetingPolicy.afterShown(old, 2028),
            )
        }
    }

    @Test
    fun switchedOffInAdvance_skipsOnlyTheUpcomingSeason() {
        val season = NewYearGreetingPolicy.seasonYear(LocalDate.of(2027, 11, 5))
        val skipped = NewYearGreetingPolicy.withEnabled(fresh, season, enabled = false)
        assertEquals(NewYearGreetingStatus.SKIPPED, NewYearGreetingPolicy.status(skipped, season))
        assertEquals(NewYearGreetingDecision.SWITCHED_OFF, decideAt("2028-01-03T09:00:00", skipped))
        assertEquals(NewYearGreetingDecision.PLAY, decideAt("2029-01-03T09:00:00", skipped))
    }

    @Test
    fun wrongFutureYear_doesNotBlockRealSeasons() {
        val wrong = NewYearGreetingPolicy.afterShown(fresh, 2099)
        assertEquals(NewYearGreetingDecision.PLAY, decideAt("2027-01-03T09:00:00", wrong))
    }

    @Test
    fun bootMark_matchesOnlyTheSameBoot() {
        assertTrue(isSameBootMark(5, 5, "a", "a"))
        assertFalse("uuid wins over a lagging counter", isSameBootMark(5, 5, "a", "b"))
        assertTrue(isSameBootMark(5, 5, "", ""))
        assertFalse(isSameBootMark(5, 6, "", ""))
        assertFalse("nothing stored", isSameBootMark(0, 5, "", "a"))
    }

    @Test
    fun sound_isMutedWheneverACallExists() {
        val muted = PhoneCallState.entries.filter(::isNewYearGreetingMutedByCall).toSet()
        assertEquals(
            setOf(
                PhoneCallState.DIALING,
                PhoneCallState.ACTIVE,
                PhoneCallState.INCOMING,
                PhoneCallState.HELD,
            ),
            muted,
        )
    }
}
