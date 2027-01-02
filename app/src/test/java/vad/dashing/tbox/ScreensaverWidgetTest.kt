package vad.dashing.tbox

import android.view.WindowManager
import androidx.compose.ui.platform.ViewCompositionStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.ui.ControlAppearanceKind
import vad.dashing.tbox.ui.UiIconCatalog
import vad.dashing.tbox.ui.controlAppearanceKindForDataKey

class ScreensaverWidgetTest {

    @Test
    fun dataKey_andCatalog() {
        assertTrue(isScreensaverWidgetDataKey(SCREENSAVER_WIDGET_DATA_KEY))
        assertFalse(isScreensaverWidgetDataKey(ANDROID_NAV_HOME_WIDGET_DATA_KEY))
        assertEquals(WidgetTypeSectionId.System, WidgetTypeSections.sectionFor(SCREENSAVER_WIDGET_DATA_KEY))
        assertTrue(WidgetsRepository.isOfferedOnMainDashboardTab(SCREENSAVER_WIDGET_DATA_KEY))
        assertNotNull(WidgetsRepository.getDescriptionResForDataKey(SCREENSAVER_WIDGET_DATA_KEY))
        assertNotNull(WidgetsRepository.getActionsDescriptionResForDataKey(SCREENSAVER_WIDGET_DATA_KEY))
        assertEquals(
            ControlAppearanceKind.Climate,
            controlAppearanceKindForDataKey(SCREENSAVER_WIDGET_DATA_KEY),
        )
        assertEquals(
            R.drawable.ic_widget_screensaver,
            UiIconCatalog.entry("dashboard.system.screensaver")?.drawableRes,
        )
        assertEquals(
            "dashboard.system.screensaver",
            UiIconCatalog.keyForDrawable(R.drawable.ic_widget_screensaver),
        )
    }

    @Test
    fun snapshot_defaultsAndFromConfig() {
        val defaults = screensaverDisplaySnapshotDefaults()
        assertEquals(SCREENSAVER_BG_COLOR_DEFAULT, defaults.bgColor)
        assertEquals(ScreensaverClockMode.DIGITAL, defaults.clockMode)
        assertEquals(ScreensaverDismissMode.SINGLE, defaults.dismissMode)

        val cfg = FloatingDashboardWidgetConfig(
            dataKey = SCREENSAVER_WIDGET_DATA_KEY,
            screensaverBgColor = 0xFF010203.toInt(),
            screensaverClockMode = ScreensaverClockMode.NONE,
            screensaverDismissMode = ScreensaverDismissMode.DOUBLE,
            screensaverClockSizeScale = 0.5f,
        )
        val snap = screensaverDisplaySnapshotOf(cfg)
        assertEquals(0xFF010203.toInt(), snap.bgColor)
        assertEquals(ScreensaverClockMode.NONE, snap.clockMode)
        assertEquals(ScreensaverDismissMode.DOUBLE, snap.dismissMode)
        assertEquals(0.5f, snap.clockSizeScale, 0.001f)
    }

    @Test
    fun resolve_prefersFirstScreensaverTile() {
        val dash = FloatingDashboardWidgetConfig(
            dataKey = SCREENSAVER_WIDGET_DATA_KEY,
            screensaverClockMode = ScreensaverClockMode.ANALOG,
        )
        val other = FloatingDashboardWidgetConfig(dataKey = APP_LIST_WIDGET_DATA_KEY)
        val snap = resolveScreensaverDisplaySnapshot(
            dashboardWidgets = listOf(other, dash),
            floatingPanels = emptyList(),
            mainScreenPanels = emptyList(),
        )
        assertEquals(ScreensaverClockMode.ANALOG, snap.clockMode)
    }

    @Test
    fun resolve_prefersCustomizedOverDefaultDashboardTile() {
        val defaultDash = FloatingDashboardWidgetConfig(
            dataKey = SCREENSAVER_WIDGET_DATA_KEY,
        )
        val customMain = FloatingDashboardWidgetConfig(
            dataKey = SCREENSAVER_WIDGET_DATA_KEY,
            screensaverClockMode = ScreensaverClockMode.ANALOG,
            screensaverBgColor = 0xFF112233.toInt(),
        )
        val snap = resolveScreensaverDisplaySnapshot(
            dashboardWidgets = listOf(defaultDash),
            floatingPanels = emptyList(),
            mainScreenPanels = listOf(
                MainScreenPanelConfig(
                    id = "main-1",
                    name = "Main",
                    enabled = true,
                    widgetsConfig = listOf(customMain),
                    rows = 1,
                    cols = 1,
                    relX = 0f,
                    relY = 0f,
                    relWidth = 0.5f,
                    relHeight = 0.5f,
                    background = false,
                    clickAction = false,
                ),
            ),
        )
        assertEquals(ScreensaverClockMode.ANALOG, snap.clockMode)
        assertEquals(0xFF112233.toInt(), snap.bgColor)
    }

    @Test
    fun onHostDisconnected_clearsShownState() {
        assertFalse(ScreensaverOverlayController.isShown.value)
        ScreensaverOverlayController.onHostDisconnected()
        assertFalse(ScreensaverOverlayController.isShown.value)
    }

    @Test
    fun normalize_modesAndScale() {
        assertEquals(ScreensaverClockMode.DIGITAL, normalizeScreensaverClockMode(""))
        assertEquals(ScreensaverClockMode.ANALOG, normalizeScreensaverClockMode("analog"))
        assertEquals(ScreensaverDismissMode.SINGLE, normalizeScreensaverDismissMode("long_press"))
        assertEquals(ScreensaverDismissMode.DOUBLE, normalizeScreensaverDismissMode("double"))
        assertEquals(ScreensaverDismissMode.SINGLE, normalizeScreensaverDismissMode(""))
        assertEquals(2.0f, normalizeScreensaverClockSizeScale(9f), 0.001f)
        assertEquals(0.1f, normalizeScreensaverClockSizeScale(0.01f), 0.001f)
    }

    @Test
    fun ensureOnTop_noopWhenNotShown() {
        assertFalse(ScreensaverOverlayController.isShown.value)
        // Must not throw when no overlay is mounted (panel remount / sync path).
        ScreensaverOverlayController.ensureOnTop()
        assertFalse(ScreensaverOverlayController.isShown.value)
    }

    @Test
    fun chooseOverlaySize_prefersRealMetricsOverMatchParent() {
        // A10: real 1920×1080 vs app 1920×960 (CarNavigationBar 960..1080).
        assertEquals(1920 to 1080, chooseScreensaverOverlaySizePx(1920, 1080))
        assertEquals(
            WindowManager.LayoutParams.MATCH_PARENT to WindowManager.LayoutParams.MATCH_PARENT,
            chooseScreensaverOverlaySizePx(0, 1080),
        )
        assertEquals(
            WindowManager.LayoutParams.MATCH_PARENT to WindowManager.LayoutParams.MATCH_PARENT,
            chooseScreensaverOverlaySizePx(1920, 0),
        )
    }

    @Test
    fun compositionStrategy_rebuildsAfterEnsureOnTopDetach() {
        assertSame(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
            screensaverOverlayCompositionStrategy(),
        )
    }

    @Test
    fun hideRemove_retriesImmediateAndReportsStillAttached() {
        var attached = true
        var attempts = 0
        val outcome = removeScreensaverOverlayWindowImmediate(
            isAttached = { attached },
            removeImmediate = {
                attempts += 1
                if (attempts >= 2) attached = false
            },
        )
        assertEquals(ScreensaverOverlayRemoveResult.Removed, outcome)
        assertEquals(2, attempts)
        assertTrue(screensaverHideMayDisposeAndClear(outcome))
    }

    @Test
    fun hideRemove_stillAttachedDoesNotAllowDisposeOrClear() {
        var attempts = 0
        val outcome = removeScreensaverOverlayWindowImmediate(
            isAttached = { true },
            removeImmediate = {
                attempts += 1
                throw IllegalStateException("oem remove failed")
            },
        )
        assertEquals(ScreensaverOverlayRemoveResult.StillAttached, outcome)
        assertEquals(2, attempts)
        assertFalse(screensaverHideMayDisposeAndClear(outcome))
    }

    @Test
    fun hideRemove_alreadyDetachedSkipsRemove() {
        var attempts = 0
        val outcome = removeScreensaverOverlayWindowImmediate(
            isAttached = { false },
            removeImmediate = { attempts += 1 },
        )
        assertEquals(ScreensaverOverlayRemoveResult.NotAttached, outcome)
        assertEquals(0, attempts)
        assertTrue(screensaverHideMayDisposeAndClear(outcome))
    }

    @Test
    fun ensureOnTop_hidesWhenRemoveSucceededAndAddFailed() {
        assertTrue(screensaverEnsureOnTopShouldHideAfterFailure(removed = true, added = false))
        assertFalse(screensaverEnsureOnTopShouldHideAfterFailure(removed = true, added = true))
        assertFalse(screensaverEnsureOnTopShouldHideAfterFailure(removed = false, added = false))
    }

    @Test
    fun leftoverWindow_matchesScreensaverTitleOnly() {
        // android.jar stubs do not implement LayoutParams.title; match the title string.
        assertTrue(isScreensaverOverlayWindowTitle(ScreensaverOverlayController.WINDOW_TITLE))
        assertTrue(isScreensaverOverlayWindowTitle("TBox Screensaver"))
        assertFalse(isScreensaverOverlayWindowTitle("TBox Ambient Effect"))
        assertFalse(isScreensaverOverlayWindowTitle(null))
        assertFalse(isScreensaverOverlayWindowTitle(""))
    }

    @Test
    fun failClosed_closesWhenRemoveSucceeds() {
        var attached = true
        var untouchableCalls = 0
        val result = failClosedTouchCapturingWindow(
            isAttached = { attached },
            removeImmediate = { attached = false },
            makeUntouchable = {
                untouchableCalls += 1
                true
            },
        )
        assertEquals(TouchCapturingFailClosedResult.Closed, result)
        assertEquals(0, untouchableCalls)
        assertFalse(attached)
    }

    @Test
    fun failClosed_makesUntouchableWhenRemoveFails() {
        val result = failClosedTouchCapturingWindow(
            isAttached = { true },
            removeImmediate = { throw IllegalStateException("oem remove failed") },
            makeUntouchable = { true },
        )
        assertEquals(TouchCapturingFailClosedResult.MadeUntouchable, result)
        assertFalse(screensaverHideMayDisposeAndClear(ScreensaverOverlayRemoveResult.StillAttached))
    }

    @Test
    fun failClosed_stillBlockingIfUntouchableAlsoFails() {
        val result = failClosedTouchCapturingWindow(
            isAttached = { true },
            removeImmediate = { },
            makeUntouchable = { false },
        )
        assertEquals(TouchCapturingFailClosedResult.StillBlocking, result)
    }

    @Test
    fun failClosedFlags_addNotTouchableWithoutDroppingLayoutFlags() {
        val base = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        val closed = touchCapturingOverlayFailClosedFlags(base)
        assertTrue(closed and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertTrue(closed and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertTrue(closed and WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN != 0)
        assertTrue(closed and WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS != 0)
    }

    @Test
    fun ambientFlags_remainNotTouchable() {
        val flags = ambientEffectOverlayWindowFlags()
        assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
    }
}
