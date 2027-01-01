package vad.dashing.tbox.newyear

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowWindowManagerImpl

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class NewYearGreetingOverlayControllerTest {
    private class RecordingSounds : NewYearGreetingSounds {
        val played = mutableListOf<NewYearGreetingSound>()
        var released = 0
        override fun play(sound: NewYearGreetingSound, pan: Float) {
            check(released == 0)
            played += sound
        }
        override fun release() {
            released++
        }
    }

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val sounds = RecordingSounds()

    @Before
    fun allowOverlays() = ShadowSettings.setCanDrawOverlays(true)

    @After
    fun tearDown() = NewYearGreetingOverlayController.hide("test finished")

    private fun show(): Boolean =
        runBlocking { NewYearGreetingOverlayController.show(context, 2027, sounds) }

    private fun views(): List<View> =
        Shadow.extract<ShadowWindowManagerImpl>(windowManager).views

    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun tap(view: View): Boolean {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        return view.dispatchTouchEvent(event).also { event.recycle() }
    }

    @Test
    fun window_isTouchableButNeverFocusable() {
        assertTrue(show())
        val params = views().single().layoutParams as WindowManager.LayoutParams
        assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, params.type)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertEquals(0, params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
    }

    @Test
    fun window_isRemovedAfterEightSecondsWithAllSoundsPlayed() {
        assertTrue(show())
        advance(7_900)
        assertTrue(NewYearGreetingOverlayController.isShown)
        advance(200)
        assertFalse(NewYearGreetingOverlayController.isShown)
        assertTrue(views().isEmpty())
        assertEquals(NewYearGreetingScene("", 2027).cues.map { it.sound }, sounds.played)
        assertEquals(1, sounds.released)
    }

    @Test
    fun touch_isConsumedAndClosesOnce() {
        assertTrue(show())
        advance(1_000)
        val view = views().single()
        val playedBefore = sounds.played.size
        assertTrue(tap(view))
        assertTrue(views().isEmpty())
        assertTrue(tap(view))
        assertEquals(1, sounds.released)
        advance(10_000)
        assertEquals(playedBefore, sounds.played.size)
    }

    @Test
    fun ensureOnTop_keepsTheViewAndDoesNotRestartTheTimeline() {
        assertTrue(show())
        val view = views().single()
        advance(4_000)
        val panel = View(context)
        windowManager.addView(panel, WindowManager.LayoutParams())
        NewYearGreetingOverlayController.ensureOnTop()
        assertSame(view, views().last())
        advance(4_100)
        assertEquals(listOf(panel), views())
        windowManager.removeViewImmediate(panel)
    }

    @Test
    fun withoutPermission_nothingIsShownAndSoundsStayWithTheCaller() {
        ShadowSettings.setCanDrawOverlays(false)
        assertFalse(NewYearGreetingOverlayController.canShow(context))
        assertFalse(show())
        assertTrue(views().isEmpty())
        assertEquals(0, sounds.released)
    }

    @Test
    fun serviceStoppedOnTheWayToTheMainThread_addsNoWindow() {
        val shown = runBlocking {
            NewYearGreetingOverlayController.show(context, 2027, sounds, isWanted = { false })
        }
        assertFalse(shown)
        assertTrue(views().isEmpty())
    }

    @Test
    fun crashHandler_removesTheWindow() {
        assertTrue(show())
        NewYearGreetingOverlayController.failClosedFromCrash("test")
        assertTrue(views().isEmpty())
        assertEquals(1, sounds.released)
    }

    @Test
    fun accessibilityHostLoss_doesNotCloseTheApplicationWindow() {
        assertTrue(show())
        NewYearGreetingOverlayController.onAccessibilityHostDisconnected()
        assertTrue(NewYearGreetingOverlayController.isShown)
    }
}
