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

class AmbientEffectWidgetTest {

    @Test
    fun dataKey_andCatalog() {
        assertTrue(isAmbientEffectWidgetDataKey(AMBIENT_EFFECT_WIDGET_DATA_KEY))
        assertFalse(isAmbientEffectWidgetDataKey(SCREENSAVER_WIDGET_DATA_KEY))
        assertEquals(WidgetTypeSectionId.System, WidgetTypeSections.sectionFor(AMBIENT_EFFECT_WIDGET_DATA_KEY))
        assertTrue(WidgetsRepository.isOfferedOnMainDashboardTab(AMBIENT_EFFECT_WIDGET_DATA_KEY))
        assertNotNull(WidgetsRepository.getDescriptionResForDataKey(AMBIENT_EFFECT_WIDGET_DATA_KEY))
        assertNotNull(WidgetsRepository.getActionsDescriptionResForDataKey(AMBIENT_EFFECT_WIDGET_DATA_KEY))
        assertEquals(
            ControlAppearanceKind.Climate,
            controlAppearanceKindForDataKey(AMBIENT_EFFECT_WIDGET_DATA_KEY),
        )
        assertEquals(
            R.drawable.ic_widget_ambient_effect,
            UiIconCatalog.entry("dashboard.system.ambient_effect")?.drawableRes,
        )
        assertEquals(
            "dashboard.system.ambient_effect",
            UiIconCatalog.keyForDrawable(R.drawable.ic_widget_ambient_effect),
        )
        assertEquals(11, AmbientEffectKind.entries.size)
    }

    @Test
    fun snapshot_defaultsAndFromConfig() {
        val defaults = ambientEffectDisplaySnapshotDefaults()
        assertEquals(AmbientEffectKind.SNOW, defaults.effect)
        assertEquals(AMBIENT_EFFECT_OPACITY_DEFAULT, defaults.opacity, 0.001f)
        assertEquals(AMBIENT_EFFECT_DENSITY_DEFAULT, defaults.densityPercent)
        assertEquals(AMBIENT_EFFECT_FPS_DEFAULT, defaults.fps)
        assertEquals(AMBIENT_EFFECT_SPEED_DEFAULT, defaults.speedPercent)
        assertEquals(AMBIENT_EFFECT_SIZE_DEFAULT, defaults.sizePercent)

        val cfg = FloatingDashboardWidgetConfig(
            dataKey = AMBIENT_EFFECT_WIDGET_DATA_KEY,
            ambientEffectKind = AmbientEffectKind.HEARTS,
            ambientEffectOpacity = 0.4f,
            ambientEffectDensity = 100,
            ambientEffectFps = 20,
            ambientEffectSpeed = 70,
            ambientEffectSize = 130,
        )
        val snap = ambientEffectDisplaySnapshotOf(cfg)
        assertEquals(AmbientEffectKind.HEARTS, snap.effect)
        assertEquals(0.4f, snap.opacity, 0.001f)
        assertEquals(100, snap.densityPercent)
        assertEquals(20, snap.fps)
        assertEquals(70, snap.speedPercent)
        assertEquals(130, snap.sizePercent)
    }

    @Test
    fun resolve_prefersCustomizedTile() {
        val defaultDash = FloatingDashboardWidgetConfig(dataKey = AMBIENT_EFFECT_WIDGET_DATA_KEY)
        val custom = FloatingDashboardWidgetConfig(
            dataKey = AMBIENT_EFFECT_WIDGET_DATA_KEY,
            ambientEffectKind = AmbientEffectKind.RAIN,
            ambientEffectOpacity = 0.5f,
        )
        val snap = resolveAmbientEffectDisplaySnapshot(
            dashboardWidgets = listOf(defaultDash),
            floatingPanels = emptyList(),
            mainScreenPanels = listOf(
                MainScreenPanelConfig(
                    id = "main-1",
                    name = "Main",
                    enabled = true,
                    widgetsConfig = listOf(custom),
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
        assertEquals(AmbientEffectKind.RAIN, snap.effect)
        assertEquals(0.5f, snap.opacity, 0.001f)
    }

    @Test
    fun tapDecision_sameTileHides_otherTileShows() {
        val tileA = ambientEffectTileSourceKey("dash", 1)
        val tileB = ambientEffectTileSourceKey("dash", 2)
        assertEquals(
            AmbientEffectTapDecision.Show,
            ambientEffectTapDecision(shown = false, activeSourceKey = null, tapSourceKey = tileA),
        )
        assertEquals(
            AmbientEffectTapDecision.Hide,
            ambientEffectTapDecision(shown = true, activeSourceKey = tileA, tapSourceKey = tileA),
        )
        assertEquals(
            AmbientEffectTapDecision.Show,
            ambientEffectTapDecision(shown = true, activeSourceKey = tileA, tapSourceKey = tileB),
        )
        assertEquals(
            AmbientEffectTapDecision.Show,
            ambientEffectTapDecision(
                shown = true,
                activeSourceKey = AMBIENT_EFFECT_AUTOMATION_SOURCE,
                tapSourceKey = tileA,
            ),
        )
    }

    @Test
    fun screensaverGate_suppressStashesOnlyWhenShown() {
        val snap = AmbientEffectDisplaySnapshot(
            effect = AmbientEffectKind.RAIN,
            opacity = 0.5f,
            densityPercent = 90,
            fps = 20,
            speedPercent = 110,
            sizePercent = 120,
        )
        val key = ambientEffectTileSourceKey("dash", 0)
        assertEquals(
            AmbientEffectScreensaverRestore(snap, key),
            ambientEffectSuppressForScreensaver(shown = true, snapshot = snap, sourceKey = key),
        )
        assertEquals(
            null,
            ambientEffectSuppressForScreensaver(shown = false, snapshot = snap, sourceKey = key),
        )
        assertEquals(
            null,
            ambientEffectSuppressForScreensaver(shown = true, snapshot = snap, sourceKey = null),
        )
        assertEquals(
            null,
            ambientEffectSuppressForScreensaver(shown = true, snapshot = snap, sourceKey = "  "),
        )
        assertEquals(
            null,
            ambientEffectSuppressForScreensaver(shown = true, snapshot = null, sourceKey = key),
        )
    }

    @Test
    fun screensaverGate_deferAndRestorePolicy() {
        assertTrue(ambientEffectShouldDeferShowForScreensaver(screensaverShown = true))
        assertFalse(ambientEffectShouldDeferShowForScreensaver(screensaverShown = false))

        val pending = AmbientEffectScreensaverRestore(
            snapshot = ambientEffectDisplaySnapshotDefaults(),
            sourceKey = AMBIENT_EFFECT_AUTOMATION_SOURCE,
        )
        assertEquals(pending, ambientEffectRestoreAfterScreensaver(pending))
        assertEquals(null, ambientEffectRestoreAfterScreensaver(null))
        assertEquals(
            null,
            ambientEffectRestoreAfterScreensaver(
                AmbientEffectScreensaverRestore(
                    snapshot = ambientEffectDisplaySnapshotDefaults(),
                    sourceKey = "  ",
                ),
            ),
        )
    }

    @Test
    fun overlayFlags_areNotTouchable() {
        val flags = ambientEffectOverlayWindowFlags()
        assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertEquals(
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            ambientEffectOverlayWindowType(useAccessibilityOverlay = false),
        )
        assertEquals(
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            ambientEffectOverlayWindowType(useAccessibilityOverlay = true),
        )
    }

    @Test
    fun usesAccessibilityOverlay_onlyWhenPanelsAboveBarsAndServiceConnected() {
        assertFalse(ambientEffectUsesAccessibilityOverlay(false, false))
        assertFalse(ambientEffectUsesAccessibilityOverlay(false, true))
        assertFalse(ambientEffectUsesAccessibilityOverlay(true, false))
        assertTrue(ambientEffectUsesAccessibilityOverlay(true, true))
    }

    @Test
    fun onAccessibilityHostDisconnected_noopWhenNotShown() {
        assertFalse(AmbientEffectOverlayController.isShown.value)
        AmbientEffectOverlayController.onAccessibilityHostDisconnected()
        assertFalse(AmbientEffectOverlayController.isShown.value)
    }

    @Test
    fun normalize_kindOpacityAndTransparency() {
        assertEquals(AmbientEffectKind.SNOW, normalizeAmbientEffectKind(""))
        assertEquals(AmbientEffectKind.FOG, normalizeAmbientEffectKind("fog"))
        assertEquals(0.15f, normalizeAmbientEffectOpacity(0.01f), 0.001f)
        assertEquals(1.0f, normalizeAmbientEffectOpacity(9f), 0.001f)
        assertEquals(AMBIENT_EFFECT_OPACITY_DEFAULT, normalizeAmbientEffectOpacity(Float.NaN), 0.001f)
        assertEquals(25, ambientEffectTransparencyPercent(0.75f))
        assertEquals(0.75f, ambientEffectOpacityFromTransparencyPercent(25), 0.001f)
    }

    @Test
    fun densityAndFps_areLimitedAndScaleParticleCount() {
        assertEquals(AMBIENT_EFFECT_DENSITY_DEFAULT, normalizeAmbientEffectDensity(80))
        assertEquals(AMBIENT_EFFECT_DENSITY_MIN, normalizeAmbientEffectDensity(10))
        assertEquals(AMBIENT_EFFECT_DENSITY_MAX, normalizeAmbientEffectDensity(200))
        assertEquals(50, normalizeAmbientEffectDensity(46))
        assertEquals(AMBIENT_EFFECT_FPS_DEFAULT, normalizeAmbientEffectFps(0))
        assertEquals(15, normalizeAmbientEffectFps(15))
        assertEquals(30, normalizeAmbientEffectFps(60))
        assertEquals(listOf(10, 15, 20, 30), AMBIENT_EFFECT_FPS_OPTIONS)
        assertEquals(66_666_666L, ambientEffectFrameIntervalNs(15))
        AmbientEffectKind.entries.forEach { kind ->
            val base = ambientEffectBaseParticleCount(kind)
            assertEquals((base * 80 + 50) / 100, ambientEffectParticleCount(kind, 80))
            assertTrue(ambientEffectParticleCount(kind, AMBIENT_EFFECT_DENSITY_MAX) <= (base * 120 + 50) / 100)
            assertTrue(ambientEffectParticleCount(kind, AMBIENT_EFFECT_DENSITY_MAX) <= 84)
        }
    }

    @Test
    fun speedAndSize_areLimitedAndScaleMotionAndParticles() {
        assertEquals(AMBIENT_EFFECT_SPEED_DEFAULT, normalizeAmbientEffectSpeed(100))
        assertEquals(AMBIENT_EFFECT_SPEED_MIN, normalizeAmbientEffectSpeed(10))
        assertEquals(AMBIENT_EFFECT_SPEED_MAX, normalizeAmbientEffectSpeed(200))
        assertEquals(70, normalizeAmbientEffectSpeed(66))
        assertEquals(AMBIENT_EFFECT_SIZE_DEFAULT, normalizeAmbientEffectSize(100))
        assertEquals(AMBIENT_EFFECT_SIZE_MIN, normalizeAmbientEffectSize(10))
        assertEquals(AMBIENT_EFFECT_SIZE_MAX, normalizeAmbientEffectSize(200))
        assertEquals(80, normalizeAmbientEffectSize(76))
        assertEquals(1.0f, ambientEffectSpeedScale(100), 0.001f)
        assertEquals(0.4f, ambientEffectSpeedScale(40), 0.001f)
        assertEquals(1.6f, ambientEffectSpeedScale(160), 0.001f)
        assertEquals(1.0f, ambientEffectSizeScale(100), 0.001f)
        assertEquals(0.5f, ambientEffectSizeScale(50), 0.001f)
        assertEquals(1.5f, ambientEffectSizeScale(150), 0.001f)
    }

    @Test
    fun fogSizeAndCount_areCappedForHuLoad() {
        assertEquals(6, ambientEffectBaseParticleCount(AmbientEffectKind.FOG))
        assertEquals(5, ambientEffectParticleCount(AmbientEffectKind.FOG, AMBIENT_EFFECT_DENSITY_DEFAULT))
        assertEquals(7, ambientEffectParticleCount(AmbientEffectKind.FOG, AMBIENT_EFFECT_DENSITY_MAX))
        assertEquals(1.0f, ambientEffectFogSizeScale(100), 0.001f)
        assertEquals(0.5f, ambientEffectFogSizeScale(50), 0.001f)
        assertEquals(AMBIENT_EFFECT_FOG_SIZE_SCALE_MAX, ambientEffectFogSizeScale(150), 0.001f)
        assertTrue(ambientEffectFogSizeScale(150) < ambientEffectSizeScale(150))
        val minBase = AMBIENT_EFFECT_FOG_RADIUS_BASE_MIN
        val maxBase = AMBIENT_EFFECT_FOG_RADIUS_BASE_MIN + AMBIENT_EFFECT_FOG_RADIUS_BASE_SPAN
        assertEquals(minBase, ambientEffectFogParticleRadius(minBase, 100), 0.001f)
        assertEquals(maxBase, ambientEffectFogParticleRadius(maxBase, 100), 0.001f)
        assertEquals(minBase * 0.5f, ambientEffectFogParticleRadius(minBase, 50), 0.001f)
        // Size 150% must not exceed the hard radius cap (was ~210–480 before the fog caps).
        assertEquals(
            AMBIENT_EFFECT_FOG_RADIUS_MAX,
            ambientEffectFogParticleRadius(maxBase, 150),
            0.001f,
        )
        assertTrue(ambientEffectFogParticleRadius(maxBase, 150) <= AMBIENT_EFFECT_FOG_RADIUS_MAX)
        assertTrue(ambientEffectFogParticleRadius(maxBase, 150) < maxBase * 1.5f)
    }

    @Test
    fun automationString_roundTripsBehaviorFields() {
        val snap = AmbientEffectDisplaySnapshot(
            effect = AmbientEffectKind.RAIN,
            opacity = 0.4f,
            densityPercent = 110,
            fps = 20,
            speedPercent = 70,
            sizePercent = 130,
        )
        val encoded = formatAmbientEffectAutomationString(snap)
        assertEquals("kind=rain;opacity=0.40;density=110;fps=20;speed=70;size=130", encoded)
        assertEquals(snap, parseAmbientEffectAutomationString(encoded))
        val legacy = parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=80;fps=15")
        assertEquals(AMBIENT_EFFECT_SPEED_DEFAULT, legacy?.speedPercent)
        assertEquals(AMBIENT_EFFECT_SIZE_DEFAULT, legacy?.sizePercent)
        assertEquals(null, parseAmbientEffectAutomationString(""))
        assertEquals(null, parseAmbientEffectAutomationString("kind=nope;opacity=0.75;density=80;fps=15"))
        assertEquals(null, parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=85;fps=15"))
        assertEquals(null, parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=80;fps=60"))
        assertEquals(null, parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=80;fps=15;speed=65;size=100"))
        assertEquals(null, parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=80;fps=15;speed=100;size=200"))
    }

    @Test
    fun automationString_presentKeyWithBadValue_rejectsWholeString() {
        assertEquals(null, parseAmbientEffectAutomationString("kind=snow;opacity=abc;density=80;fps=15"))
        assertEquals(null, parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=abc;fps=15"))
        assertEquals(null, parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=80;fps=abc"))
        assertEquals(null, parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=80;fps=15;speed=abc"))
        assertEquals(null, parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=80;fps=15;size=abc"))
        assertEquals(null, parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=85;fps=15"))
        assertEquals(null, parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=80;fps=15;speed=65"))
        assertEquals(null, parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=80;fps=15;foo=1"))
        assertEquals(null, parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=80;fps=15;kind=rain"))
        // Trailing empty tokens are ignored; still valid when the rest parses.
        assertEquals(
            AmbientEffectKind.SNOW,
            parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=80;fps=15;;")?.effect,
        )
    }

    @Test
    fun startPayload_blankUsesTile_invalidFails_validExplicit() {
        assertEquals(AmbientEffectStartPayload.FromTile, parseAmbientEffectStartPayload(""))
        assertEquals(AmbientEffectStartPayload.FromTile, parseAmbientEffectStartPayload("   "))
        assertEquals(
            AmbientEffectStartPayload.Invalid,
            parseAmbientEffectStartPayload("kind=snow;opacity=abc;density=80;fps=15"),
        )
        assertEquals(
            AmbientEffectStartPayload.Invalid,
            parseAmbientEffectStartPayload("kind=snow;opacity=0.75;density=85;fps=15"),
        )
        val explicit = parseAmbientEffectStartPayload(
            "kind=rain;opacity=0.40;density=110;fps=20;speed=70;size=130",
        )
        assertTrue(explicit is AmbientEffectStartPayload.Explicit)
        explicit as AmbientEffectStartPayload.Explicit
        assertEquals(AmbientEffectKind.RAIN, explicit.snapshot.effect)
        assertEquals(110, explicit.snapshot.densityPercent)
    }

    @Test
    fun startPayload_blankResolve_usesTileSnapshot() {
        val custom = FloatingDashboardWidgetConfig(
            dataKey = AMBIENT_EFFECT_WIDGET_DATA_KEY,
            ambientEffectKind = AmbientEffectKind.FOG,
            ambientEffectOpacity = 0.5f,
            ambientEffectDensity = 100,
            ambientEffectFps = 20,
            ambientEffectSpeed = 120,
            ambientEffectSize = 90,
        )
        assertEquals(AmbientEffectStartPayload.FromTile, parseAmbientEffectStartPayload(""))
        val fromTile = resolveAmbientEffectDisplaySnapshot(
            dashboardWidgets = listOf(custom),
            floatingPanels = emptyList(),
            mainScreenPanels = emptyList(),
        )
        assertEquals(AmbientEffectKind.FOG, fromTile.effect)
        assertEquals(0.5f, fromTile.opacity, 0.001f)
        assertEquals(100, fromTile.densityPercent)
        assertEquals(20, fromTile.fps)
        assertEquals(120, fromTile.speedPercent)
        assertEquals(90, fromTile.sizePercent)
    }

    @Test
    fun tileActive_onlyWhenShownForSameSourceKey() {
        val tileA = ambientEffectTileSourceKey("dash", 1)
        val tileB = ambientEffectTileSourceKey("dash", 2)
        assertFalse(ambientEffectTileIsActive(shown = false, activeSourceKey = tileA, tileSourceKey = tileA))
        assertTrue(ambientEffectTileIsActive(shown = true, activeSourceKey = tileA, tileSourceKey = tileA))
        assertFalse(ambientEffectTileIsActive(shown = true, activeSourceKey = tileA, tileSourceKey = tileB))
        assertFalse(
            ambientEffectTileIsActive(
                shown = true,
                activeSourceKey = AMBIENT_EFFECT_AUTOMATION_SOURCE,
                tileSourceKey = tileA,
            ),
        )
    }

    @Test
    fun onHostDisconnected_clearsShownState() {
        assertFalse(AmbientEffectOverlayController.isShown.value)
        AmbientEffectOverlayController.onHostDisconnected()
        assertFalse(AmbientEffectOverlayController.isShown.value)
        assertEquals(null, AmbientEffectOverlayController.activeSourceKey)
    }

    @Test
    fun ensureOnTop_noopWhenNotShown() {
        assertFalse(AmbientEffectOverlayController.isShown.value)
        // Must not throw when no overlay is mounted (panel remount / sync path).
        AmbientEffectOverlayController.ensureOnTop()
        assertFalse(AmbientEffectOverlayController.isShown.value)
    }

    @Test
    fun compositionStrategy_rebuildsAfterEnsureOnTopDetach() {
        // ensureOnTop removeViewImmediate+addView kills the window recomposer.
        assertSame(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
            ambientEffectOverlayCompositionStrategy(),
        )
    }
}
