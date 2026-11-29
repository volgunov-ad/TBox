package vad.dashing.tbox

import android.accessibilityservice.AccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.ui.ControlAppearanceKind
import vad.dashing.tbox.ui.UiIconCatalog
import vad.dashing.tbox.ui.controlAppearanceKindForDataKey

class AndroidNavWidgetTest {

    @Test
    fun globalAction_mapsBackAndHome() {
        assertEquals(
            AccessibilityService.GLOBAL_ACTION_BACK,
            globalActionForAndroidNavWidget(ANDROID_NAV_BACK_WIDGET_DATA_KEY),
        )
        assertEquals(
            AccessibilityService.GLOBAL_ACTION_HOME,
            globalActionForAndroidNavWidget(ANDROID_NAV_HOME_WIDGET_DATA_KEY),
        )
        assertNull(globalActionForAndroidNavWidget("appListWidget"))
        assertNull(globalActionForAndroidNavWidget(""))
    }

    @Test
    fun dataKeys_areNavTiles() {
        assertTrue(isAndroidNavWidgetDataKey(ANDROID_NAV_BACK_WIDGET_DATA_KEY))
        assertTrue(isAndroidNavWidgetDataKey(ANDROID_NAV_HOME_WIDGET_DATA_KEY))
        assertFalse(isAndroidNavWidgetDataKey(APP_LIST_WIDGET_DATA_KEY))
    }

    @Test
    fun ensureEnabled_doesNotTreatAbsentTilesAsOff() {
        assertTrue(overlayAccessibilityEnsureEnabled(navWidgetsPresent = true, panelsAboveSystemBars = false))
        assertTrue(overlayAccessibilityEnsureEnabled(navWidgetsPresent = false, panelsAboveSystemBars = true))
        assertTrue(overlayAccessibilityEnsureEnabled(navWidgetsPresent = true, panelsAboveSystemBars = true))
        assertFalse(overlayAccessibilityEnsureEnabled(navWidgetsPresent = false, panelsAboveSystemBars = false))
    }

    @Test
    fun presence_scansTilesTabAndBothPanelLists() {
        val back = FloatingDashboardWidgetConfig(dataKey = ANDROID_NAV_BACK_WIDGET_DATA_KEY)
        val home = FloatingDashboardWidgetConfig(dataKey = ANDROID_NAV_HOME_WIDGET_DATA_KEY)
        val other = FloatingDashboardWidgetConfig(dataKey = APP_LIST_WIDGET_DATA_KEY)
        assertFalse(
            AndroidNavWidgetPresence.isPresent(listOf(other), emptyList(), emptyList()),
        )
        assertTrue(
            AndroidNavWidgetPresence.isPresent(listOf(back), emptyList(), emptyList()),
        )
        assertTrue(
            AndroidNavWidgetPresence.isPresent(
                emptyList(),
                listOf(floatingPanel(enabled = false, widgets = listOf(home))),
                emptyList(),
            ),
        )
        assertTrue(
            AndroidNavWidgetPresence.isPresent(
                emptyList(),
                emptyList(),
                listOf(mainPanel(widgets = listOf(back))),
            ),
        )
    }

    @Test
    fun catalog_offersSystemTilesWithInactiveChrome() {
        assertEquals(WidgetTypeSectionId.System, WidgetTypeSections.sectionFor(ANDROID_NAV_BACK_WIDGET_DATA_KEY))
        assertEquals(WidgetTypeSectionId.System, WidgetTypeSections.sectionFor(ANDROID_NAV_HOME_WIDGET_DATA_KEY))
        assertTrue(WidgetsRepository.isOfferedOnMainDashboardTab(ANDROID_NAV_BACK_WIDGET_DATA_KEY))
        assertTrue(WidgetsRepository.isOfferedOnMainDashboardTab(ANDROID_NAV_HOME_WIDGET_DATA_KEY))
        assertNotNull(WidgetsRepository.getDescriptionResForDataKey(ANDROID_NAV_BACK_WIDGET_DATA_KEY))
        assertNotNull(WidgetsRepository.getActionsDescriptionResForDataKey(ANDROID_NAV_HOME_WIDGET_DATA_KEY))
        assertFalse(WidgetsRepository.supportsShowUnit(ANDROID_NAV_BACK_WIDGET_DATA_KEY))
        assertFalse(WidgetsRepository.supportsValueAccuracy(ANDROID_NAV_HOME_WIDGET_DATA_KEY))
        assertEquals(
            ControlAppearanceKind.Climate,
            controlAppearanceKindForDataKey(ANDROID_NAV_BACK_WIDGET_DATA_KEY),
        )
        assertEquals(
            ControlAppearanceKind.Climate,
            controlAppearanceKindForDataKey(ANDROID_NAV_HOME_WIDGET_DATA_KEY),
        )
        assertEquals(
            R.drawable.ic_widget_nav_back,
            UiIconCatalog.entry("dashboard.system.nav_back")?.drawableRes,
        )
        assertEquals(
            "dashboard.system.nav_back",
            UiIconCatalog.keyForDrawable(R.drawable.ic_widget_nav_back),
        )
        assertEquals(
            R.drawable.ic_widget_nav_home,
            UiIconCatalog.entry("dashboard.system.nav_home")?.drawableRes,
        )
        assertEquals(
            "dashboard.system.nav_home",
            UiIconCatalog.keyForDrawable(R.drawable.ic_widget_nav_home),
        )
    }

    private fun floatingPanel(
        enabled: Boolean,
        widgets: List<FloatingDashboardWidgetConfig>,
    ) = FloatingDashboardConfig(
        id = "f1",
        name = "Float",
        enabled = enabled,
        widgetsConfig = widgets,
        rows = 1,
        cols = 1,
        width = 100,
        height = 100,
        startX = 0,
        startY = 0,
        background = false,
        clickAction = false,
    )

    private fun mainPanel(
        widgets: List<FloatingDashboardWidgetConfig>,
    ) = MainScreenPanelConfig(
        id = "p1",
        name = "Main",
        enabled = true,
        widgetsConfig = widgets,
        rows = 1,
        cols = 1,
        relX = 0f,
        relY = 0f,
        relWidth = 0.5f,
        relHeight = 0.5f,
        background = false,
        clickAction = false,
    )
}
