package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.SettingsManager

class LeftMenuLayoutTest {

    @Test
    fun default_enablesLockedAndFloatingPanelsSettings() {
        val layout = LeftMenuLayout.default()
        val enabled = LeftMenuLayout.enabledTabKeys(layout).toSet()
        assertEquals(
            setOf(
                LeftMenuTabField.SETTINGS.id,
                LeftMenuTabField.FLOATING_PANELS_SETTINGS.id,
                LeftMenuTabField.THEMES.id,
                LeftMenuTabField.MAIN_SCREEN_SETTINGS.id,
                LeftMenuTabField.FLOATING_SCREENS_SETTINGS.id,
            ),
            enabled,
        )
        assertFalse(
            layout.rows.first { it.field == LeftMenuTabField.AUTOMATIONS }.enabled,
        )
        assertEquals(LeftMenuTabField.defaultOrder().size, layout.rows.size)
    }

    @Test
    fun parse_blank_returnsDefault() {
        assertEquals(LeftMenuLayout.default(), LeftMenuLayout.parse(""))
    }

    @Test
    fun parse_corrupt_returnsDefault() {
        assertEquals(LeftMenuLayout.default(), LeftMenuLayout.parse("{not json"))
    }

    @Test
    fun parse_legacyLayout_appendsAutomationsDisabled() {
        val parsed = LeftMenuLayout.parse(
            """{"rows":[{"id":"settings","enabled":true}]}""",
        )

        val row = parsed.rows.first { it.field == LeftMenuTabField.AUTOMATIONS }
        assertFalse(row.enabled)
    }

    @Test
    fun parse_legacyLayout_appendsFloatingScreensSettingsEnabled() {
        val old = LeftMenuLayout(
            LeftMenuLayout.default().rows.filter { it.field != LeftMenuTabField.FLOATING_SCREENS_SETTINGS },
        )
        val parsed = LeftMenuLayout.parse(LeftMenuLayout.serialize(old))

        assertEquals(old.rows, parsed.rows.dropLast(1))
        assertEquals(LeftMenuLayout.Row(LeftMenuTabField.FLOATING_SCREENS_SETTINGS, true), parsed.rows.last())
    }

    @Test
    fun enforceLocked_keepsSettingsEnabled() {
        val rows = LeftMenuLayout.default().rows.map { row ->
            if (row.field == LeftMenuTabField.SETTINGS) row.copy(enabled = false) else row
        }
        val enforced = LeftMenuLayout.enforceLocked(rows)
        val settingsRow = enforced.first { it.field == LeftMenuTabField.SETTINGS }
        assertTrue(settingsRow.enabled)
    }

    @Test
    fun firstVisibleTabKey_returnsFirstEnabledInOrder() {
        val layout = LeftMenuLayout.default()
        assertEquals(LeftMenuTabField.SETTINGS.id, LeftMenuLayout.firstVisibleTabKey(layout))
    }

    @Test
    fun firstVisibleTabKey_skipsDisabledModemWhenSettingsFirst() {
        val layout = LeftMenuLayout(
            LeftMenuTabField.defaultOrder().map { field ->
                LeftMenuLayout.Row(
                    field,
                    enabled = field == LeftMenuTabField.SETTINGS,
                )
            },
        )
        assertEquals(LeftMenuTabField.SETTINGS.id, LeftMenuLayout.firstVisibleTabKey(layout))
    }

    @Test
    fun resolveSelectedTab_disabledTab_fallsBackToFirstVisible() {
        val layout = LeftMenuLayout.default()
        assertEquals(
            LeftMenuTabField.SETTINGS.id,
            LeftMenuLayout.resolveSelectedTab(LeftMenuTabField.TRIPS.id, layout),
        )
    }

    @Test
    fun resolveSelectedTab_mainScreen_unchanged() {
        val layout = LeftMenuLayout.default()
        assertEquals(SettingsManager.MAIN_SCREEN_TAB_KEY, LeftMenuLayout.resolveSelectedTab(SettingsManager.MAIN_SCREEN_TAB_KEY, layout))
    }

    @Test
    fun parseSelectedTabKey_rejectsLegacyNumericValues() {
        assertEquals(SettingsManager.MAIN_SCREEN_TAB_KEY, LeftMenuLayout.parseSelectedTabKey("4"))
        assertEquals(SettingsManager.MAIN_SCREEN_TAB_KEY, LeftMenuLayout.parseSelectedTabKey("100"))
        assertEquals(SettingsManager.MAIN_SCREEN_TAB_KEY, LeftMenuLayout.parseSelectedTabKey("unknown"))
    }

    @Test
    fun parseSelectedTabKey_acceptsValidKeys() {
        assertEquals(LeftMenuTabField.TRIPS.id, LeftMenuLayout.parseSelectedTabKey("trips"))
        assertEquals(LeftMenuTabField.AUTOMATIONS.id, LeftMenuLayout.parseSelectedTabKey("automations"))
        assertEquals(SettingsManager.MAIN_SCREEN_TAB_KEY, LeftMenuLayout.parseSelectedTabKey(SettingsManager.MAIN_SCREEN_TAB_KEY))
        assertEquals(SettingsManager.UPDATE_TAB_KEY, LeftMenuLayout.parseSelectedTabKey(SettingsManager.UPDATE_TAB_KEY))
    }

    @Test
    fun isSidebarTabEnabled_respectsLayout() {
        val layout = LeftMenuLayout.default()
        assertFalse(LeftMenuLayout.isSidebarTabEnabled(LeftMenuTabField.TRIPS.id, layout))
        assertTrue(LeftMenuLayout.isSidebarTabEnabled(LeftMenuTabField.SETTINGS.id, layout))
        assertFalse(LeftMenuLayout.isSidebarTabEnabled(SettingsManager.MAIN_SCREEN_TAB_KEY, layout))
        assertTrue(LeftMenuLayout.isSidebarTabEnabled(SettingsManager.UPDATE_TAB_KEY, layout))
    }

    @Test
    fun disabledSelectedTabFallback_nullLayout_doesNotRewrite() {
        // Race window: selected_tab already loaded as logs, layout still unknown.
        assertEquals(
            null,
            LeftMenuLayout.disabledSelectedTabFallback(LeftMenuTabField.LOGS.id, layout = null),
        )
    }

    @Test
    fun disabledSelectedTabFallback_defaultLayout_wouldClobberLogs() {
        // Documents why null-layout must short-circuit: default has logs off.
        assertEquals(
            LeftMenuTabField.SETTINGS.id,
            LeftMenuLayout.disabledSelectedTabFallback(
                LeftMenuTabField.LOGS.id,
                LeftMenuLayout.default(),
            ),
        )
    }

    @Test
    fun disabledSelectedTabFallback_logsEnabled_keepsLogs() {
        val layout = LeftMenuLayout(
            LeftMenuTabField.defaultOrder().map { field ->
                LeftMenuLayout.Row(
                    field,
                    enabled = LeftMenuLayout.defaultEnabled(field) ||
                        field == LeftMenuTabField.LOGS,
                )
            },
        )
        assertEquals(
            null,
            LeftMenuLayout.disabledSelectedTabFallback(LeftMenuTabField.LOGS.id, layout),
        )
    }

    @Test
    fun disabledSelectedTabFallback_mainScreen_unchanged() {
        assertEquals(
            null,
            LeftMenuLayout.disabledSelectedTabFallback(
                SettingsManager.MAIN_SCREEN_TAB_KEY,
                LeftMenuLayout.default(),
            ),
        )
    }

    @Test
    fun resolveOpenConsoleTab_restoresEnabledLastMenuTab() {
        val layout = LeftMenuLayout(
            LeftMenuTabField.defaultOrder().map { field ->
                LeftMenuLayout.Row(
                    field,
                    enabled = field == LeftMenuTabField.SETTINGS ||
                        field == LeftMenuTabField.THEMES ||
                        field == LeftMenuTabField.MAIN_SCREEN_SETTINGS ||
                        field == LeftMenuTabField.FLOATING_PANELS_SETTINGS,
                )
            },
        )
        assertEquals(
            LeftMenuTabField.THEMES.id,
            LeftMenuLayout.resolveOpenConsoleTab(LeftMenuTabField.THEMES.id, layout),
        )
    }

    @Test
    fun resolveOpenConsoleTab_disabledLastMenuTab_fallsBackToFirstVisible() {
        val layout = LeftMenuLayout.default()
        assertEquals(
            LeftMenuTabField.SETTINGS.id,
            LeftMenuLayout.resolveOpenConsoleTab(LeftMenuTabField.TRIPS.id, layout),
        )
    }

    @Test
    fun resolveOpenConsoleTab_blankOrMain_fallsBackToFirstVisible() {
        val layout = LeftMenuLayout.default()
        assertEquals(
            LeftMenuTabField.SETTINGS.id,
            LeftMenuLayout.resolveOpenConsoleTab(null, layout),
        )
        assertEquals(
            LeftMenuTabField.SETTINGS.id,
            LeftMenuLayout.resolveOpenConsoleTab("", layout),
        )
        assertEquals(
            LeftMenuTabField.SETTINGS.id,
            LeftMenuLayout.resolveOpenConsoleTab(SettingsManager.MAIN_SCREEN_TAB_KEY, layout),
        )
    }

    @Test
    fun resolveOpenConsoleTab_updateTab_alwaysRestorable() {
        val layout = LeftMenuLayout.default()
        assertEquals(
            SettingsManager.UPDATE_TAB_KEY,
            LeftMenuLayout.resolveOpenConsoleTab(SettingsManager.UPDATE_TAB_KEY, layout),
        )
    }

    @Test
    fun applyNoTboxConnectDisable_disablesAtCanCarDataAndEnablesModem() {
        val withModemOff = LeftMenuLayout(
            LeftMenuTabField.defaultOrder().map { field ->
                LeftMenuLayout.Row(
                    field,
                    enabled = field != LeftMenuTabField.MODEM,
                )
            },
        )
        assertFalse(withModemOff.rows.first { it.field == LeftMenuTabField.MODEM }.enabled)
        val disabled = LeftMenuLayout.applyNoTboxConnectDisable(withModemOff)
        for (field in listOf(
            LeftMenuTabField.AT_COMMANDS,
            LeftMenuTabField.CAN,
            LeftMenuTabField.CAR_DATA,
        )) {
            assertFalse(disabled.rows.first { it.field == field }.enabled)
            assertTrue(LeftMenuLayout.isDisabledByNoTboxConnect(field))
        }
        assertTrue(disabled.rows.first { it.field == LeftMenuTabField.MODEM }.enabled)
        assertFalse(LeftMenuLayout.isDisabledByNoTboxConnect(LeftMenuTabField.MODEM))
        assertTrue(disabled.rows.first { it.field == LeftMenuTabField.SETTINGS }.enabled)
        assertTrue(disabled.rows.first { it.field == LeftMenuTabField.TRIPS }.enabled)
    }

    @Test
    fun normalizeLeftMenuWidthDp_clampsAndSnapsToStep() {
        assertEquals(DEFAULT_LEFT_MENU_WIDTH_DP, normalizeLeftMenuWidthDp(330))
        assertEquals(MIN_LEFT_MENU_WIDTH_DP, normalizeLeftMenuWidthDp(0))
        assertEquals(MIN_LEFT_MENU_WIDTH_DP, normalizeLeftMenuWidthDp(204))
        assertEquals(210, normalizeLeftMenuWidthDp(205))
        assertEquals(MAX_LEFT_MENU_WIDTH_DP, normalizeLeftMenuWidthDp(10_000))
        assertEquals(MAX_LEFT_MENU_WIDTH_DP, normalizeLeftMenuWidthDp(479))
    }
}
