package vad.dashing.tbox

import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

        val cfg = FloatingDashboardWidgetConfig(
            dataKey = AMBIENT_EFFECT_WIDGET_DATA_KEY,
            ambientEffectKind = AmbientEffectKind.HEARTS,
            ambientEffectOpacity = 0.4f,
            ambientEffectDensity = 100,
            ambientEffectFps = 20,
        )
        val snap = ambientEffectDisplaySnapshotOf(cfg)
        assertEquals(AmbientEffectKind.HEARTS, snap.effect)
        assertEquals(0.4f, snap.opacity, 0.001f)
        assertEquals(100, snap.densityPercent)
        assertEquals(20, snap.fps)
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
    fun overlayFlags_areNotTouchable() {
        val flags = ambientEffectOverlayWindowFlags()
        assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertEquals(
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            ambientEffectOverlayWindowType(),
        )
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
    fun automationString_roundTripsBehaviorFields() {
        val snap = AmbientEffectDisplaySnapshot(
            effect = AmbientEffectKind.RAIN,
            opacity = 0.4f,
            densityPercent = 110,
            fps = 20,
        )
        val encoded = formatAmbientEffectAutomationString(snap)
        assertEquals("kind=rain;opacity=0.40;density=110;fps=20", encoded)
        assertEquals(snap, parseAmbientEffectAutomationString(encoded))
        assertEquals(null, parseAmbientEffectAutomationString(""))
        assertEquals(null, parseAmbientEffectAutomationString("kind=nope;opacity=0.75;density=80;fps=15"))
        assertEquals(null, parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=85;fps=15"))
        assertEquals(null, parseAmbientEffectAutomationString("kind=snow;opacity=0.75;density=80;fps=60"))
    }

    @Test
    fun onHostDisconnected_clearsShownState() {
        assertFalse(AmbientEffectOverlayController.isShown.value)
        AmbientEffectOverlayController.onHostDisconnected()
        assertFalse(AmbientEffectOverlayController.isShown.value)
    }
}
