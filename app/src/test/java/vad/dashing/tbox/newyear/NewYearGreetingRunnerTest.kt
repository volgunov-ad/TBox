package vad.dashing.tbox.newyear

import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NewYearGreetingRunnerTest {

    private class FakeSounds : NewYearGreetingSounds {
        var released = 0
        override fun play(sound: NewYearGreetingSound, pan: Float) = Unit
        override fun release() {
            released++
        }
    }

    private class FakeBootStore : NewYearGreetingBootStore {
        var marked = false
        override fun isShownThisBoot() = marked
        override fun markShown() {
            marked = true
        }
        override fun clear() {
            marked = false
        }
    }

    private class Fixture(private val test: TestScope) {
        var date: LocalDate = LocalDate.of(2027, 1, 3)
        var state = NewYearGreetingState()
        var permitted = true
        var windowWorks = true
        var bootMarkedBeforeWindow = false
        val boot = FakeBootStore()
        val clock = MutableSharedFlow<Unit>()
        val sounds = mutableListOf<FakeSounds>()
        val shownAt = mutableListOf<Long>()
        val shownYears = mutableListOf<Int>()

        suspend fun run() = NewYearGreetingRunner(
            today = { date },
            readState = { state },
            markYearShown = { state = NewYearGreetingPolicy.afterShown(state, it) },
            bootStore = boot,
            clockChanges = clock.onStart { emit(Unit) },
            prepareSounds = { FakeSounds().also(sounds::add) },
            canShow = { permitted },
            show = { year, _, _ ->
                bootMarkedBeforeWindow = boot.marked
                if (windowWorks) {
                    shownAt += test.currentTime
                    shownYears += year
                }
                windowWorks
            },
            log = { _, _ -> },
        ).run()
    }

    @Test
    fun showsTenSecondsAfterStart_andSwitchesItselfOff() = runTest {
        val f = Fixture(this)
        f.run()
        assertEquals(listOf(10_000L), f.shownAt)
        assertEquals(listOf(2027), f.shownYears)
        assertEquals(NewYearGreetingState(2027, 2027), f.state)
        assertTrue(f.bootMarkedBeforeWindow)
        assertEquals("the window owns the sounds now", 0, f.sounds.single().released)
    }

    @Test
    fun everyStartMode_showsOncePerBoot() = runTest {
        val f = Fixture(this)
        f.state = NewYearGreetingState(2027, 0)
        f.run()
        f.run()
        assertEquals("service restart", 1, f.shownAt.size)
        f.boot.marked = false
        f.run()
        assertEquals("next power-on", 2, f.shownAt.size)
        assertEquals(NewYearGreetingState(2027, 0), f.state)
    }

    @Test
    fun outsideTheWindow_nothingIsLoadedOrShown() = runTest {
        val f = Fixture(this)
        f.date = LocalDate.of(2027, 1, 11)
        f.run()
        assertEquals(120_000L, currentTime)
        assertTrue(f.shownAt.isEmpty())
        assertTrue(f.sounds.isEmpty())
        assertEquals(NewYearGreetingState(), f.state)
        assertFalse(f.boot.marked)
    }

    @Test
    fun switchedOffDuringTheDelay_isRespected() = runTest {
        val f = Fixture(this)
        val job = launch { f.run() }
        advanceTimeBy(5_000)
        f.state = NewYearGreetingState(0, 2027)
        job.join()
        assertTrue(f.shownAt.isEmpty())
        assertEquals(1, f.sounds.single().released)
    }

    @Test
    fun clockFixedWithinTwoMinutes_showsAtOnce() = runTest {
        val f = Fixture(this)
        f.date = LocalDate.of(2021, 1, 1)
        val job = launch { f.run() }
        advanceTimeBy(60_000)
        runCurrent()
        assertTrue(f.shownAt.isEmpty())
        f.date = LocalDate.of(2027, 1, 2)
        f.clock.emit(Unit)
        job.join()
        assertEquals(listOf(60_000L), f.shownAt)
    }

    @Test
    fun clockFixedLater_waitsForTheNextPowerOn() = runTest {
        val f = Fixture(this)
        f.date = LocalDate.of(2021, 1, 1)
        val job = launch { f.run() }
        advanceTimeBy(120_001)
        assertTrue(job.isCompleted)
        f.date = LocalDate.of(2027, 1, 2)
        f.clock.emit(Unit)
        advanceUntilIdle()
        assertTrue(f.shownAt.isEmpty())
        assertEquals(NewYearGreetingState(), f.state)
    }

    @Test
    fun missingPermission_marksNothing() = runTest {
        val f = Fixture(this)
        f.permitted = false
        f.run()
        assertEquals(NewYearGreetingState(), f.state)
        assertFalse(f.boot.marked)
        assertEquals(1, f.sounds.single().released)
    }

    @Test
    fun failedWindow_marksNothingAndReleasesSounds() = runTest {
        val f = Fixture(this)
        f.windowWorks = false
        f.run()
        assertEquals(NewYearGreetingState(), f.state)
        assertFalse(f.boot.marked)
        assertEquals(1, f.sounds.single().released)
    }

    @Test
    fun serviceStoppedDuringTheDelay_releasesSounds() = runTest {
        val f = Fixture(this)
        val job = launch { f.run() }
        advanceTimeBy(5_000)
        job.cancel()
        advanceUntilIdle()
        assertTrue(f.shownAt.isEmpty())
        assertEquals(1, f.sounds.single().released)
    }
}
