package vad.dashing.tbox

import androidx.annotation.StringRes
import org.json.JSONArray
import org.json.JSONObject
import vad.dashing.tbox.R

/** Expanded left sidebar width. Collapsed icon strip stays 64 dp and is not this setting. */
const val DEFAULT_LEFT_MENU_WIDTH_DP = 330
const val MIN_LEFT_MENU_WIDTH_DP = 200
const val MAX_LEFT_MENU_WIDTH_DP = 480
const val LEFT_MENU_WIDTH_STEP_DP = 10

/** Clamps to 200–480 dp and snaps to the nearest 10 dp step. */
fun normalizeLeftMenuWidthDp(raw: Int): Int {
    val clamped = raw.coerceIn(MIN_LEFT_MENU_WIDTH_DP, MAX_LEFT_MENU_WIDTH_DP)
    val step = LEFT_MENU_WIDTH_STEP_DP
    val snapped = ((clamped + step / 2) / step) * step
    return snapped.coerceIn(MIN_LEFT_MENU_WIDTH_DP, MAX_LEFT_MENU_WIDTH_DP)
}

/**
 * Identifiers for configurable left-sidebar menu tabs.
 * [id] is persisted in settings JSON.
 */
enum class LeftMenuTabField(
    val id: String,
    @StringRes val labelRes: Int,
    val locked: Boolean = false,
) {
    MODEM("modem", R.string.tab_modem),
    AT_COMMANDS("at_commands", R.string.tab_at_commands),
    ADB("adb", R.string.tab_adb),
    GEOPOSITION("geoposition", R.string.tab_geoposition),
    ESP_COMPANION("esp_companion", R.string.tab_esp_companion),
    ELM327("elm327", R.string.tab_elm327),
    CAR_DATA("car_data", R.string.tab_car_data),
    TRIPS("trips", R.string.tab_trips),
    REFUELS("refuels", R.string.tab_refuels),
    AUTOMATIONS("automations", R.string.tab_automations),
    SETTINGS("settings", R.string.tab_settings, locked = true),
    FLOATING_PANELS_SETTINGS("floating_panels_settings", R.string.tab_floating_panels_settings),
    THEMES("themes", R.string.tab_themes),
    LOGS("logs", R.string.tab_logs),
    INFO("info", R.string.tab_info),
    CAN("can", R.string.tab_can),
    WIDGETS("widgets", R.string.tab_widgets),
    MAIN_SCREEN_SETTINGS("main_screen_settings", R.string.tab_main_screen_settings, locked = true),
    FLOATING_SCREENS_SETTINGS("floating_screens_settings", R.string.tab_floating_screens_settings),
    CAR_SETTINGS("car_settings", R.string.tab_car_settings),
    EXPERIMENTS("experiments", R.string.tab_experiments),
    ;

    val iconKey: String
        get() = "menu.tab.$id"

    companion object {
        private val byId: Map<String, LeftMenuTabField> = entries.associateBy { it.id }

        fun fromId(id: String): LeftMenuTabField? = byId[id]

        fun defaultOrder(): List<LeftMenuTabField> = listOf(
            MODEM,
            AT_COMMANDS,
            ADB,
            GEOPOSITION,
            ESP_COMPANION,
            ELM327,
            CAR_DATA,
            TRIPS,
            REFUELS,
            AUTOMATIONS,
            SETTINGS,
            FLOATING_PANELS_SETTINGS,
            THEMES,
            MAIN_SCREEN_SETTINGS,
            FLOATING_SCREENS_SETTINGS,
            CAR_SETTINGS,
            LOGS,
            INFO,
            CAN,
            WIDGETS,
            EXPERIMENTS,
        )
    }
}

data class LeftMenuLayout(
    val rows: List<Row>,
) {
    data class Row(
        val field: LeftMenuTabField,
        val enabled: Boolean,
    )

    companion object {
        fun defaultEnabled(field: LeftMenuTabField): Boolean =
            field.locked ||
                field == LeftMenuTabField.FLOATING_PANELS_SETTINGS ||
                field == LeftMenuTabField.FLOATING_SCREENS_SETTINGS ||
                field == LeftMenuTabField.THEMES

        fun default(): LeftMenuLayout =
            LeftMenuLayout(
                defaultOrder().map { field ->
                    Row(field, enabled = defaultEnabled(field))
                },
            )

        fun parse(raw: String): LeftMenuLayout {
            if (raw.isBlank()) return default()
            return try {
                val root = JSONObject(raw)
                val arr = root.getJSONArray("rows")
                val seen = mutableSetOf<String>()
                val parsed = mutableListOf<Row>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    val field = LeftMenuTabField.fromId(id) ?: continue
                    if (id in seen) continue
                    seen.add(id)
                    parsed.add(Row(field, o.optBoolean("enabled", defaultEnabled(field))))
                }
                for (field in defaultOrder()) {
                    if (field.id !in seen) {
                        parsed.add(Row(field, enabled = defaultEnabled(field)))
                    }
                }
                LeftMenuLayout(enforceLocked(parsed))
            } catch (_: Exception) {
                default()
            }
        }

        fun serialize(layout: LeftMenuLayout): String {
            val arr = JSONArray()
            for (r in layout.rows) {
                arr.put(
                    JSONObject()
                        .put("id", r.field.id)
                        .put("enabled", r.enabled),
                )
            }
            return JSONObject().put("rows", arr).toString()
        }

        fun enabledTabKeys(layout: LeftMenuLayout): List<String> =
            layout.rows.filter { it.enabled }.map { it.field.id }

        fun firstVisibleTabKey(layout: LeftMenuLayout): String =
            enabledTabKeys(layout).firstOrNull() ?: LeftMenuTabField.SETTINGS.id

        fun enforceLocked(rows: List<Row>): List<Row> =
            rows.map { row ->
                if (row.field.locked) row.copy(enabled = true) else row
            }

        /** Tabs that must stay off while «Не подключаться к TBox» is enabled. */
        fun isDisabledByNoTboxConnect(field: LeftMenuTabField): Boolean =
                field == LeftMenuTabField.AT_COMMANDS ||
                field == LeftMenuTabField.CAN ||
                field == LeftMenuTabField.CAR_DATA

        /**
         * Disables AT/CAN/car_data tabs and enables [LeftMenuTabField.MODEM] (Wi‑Fi modem
         * works without TBox). Does not re-enable AT/CAN/car_data when [noTboxConnect] is false.
         */
        fun applyNoTboxConnectDisable(layout: LeftMenuLayout): LeftMenuLayout =
            LeftMenuLayout(
                enforceLocked(
                    layout.rows.map { row ->
                        when {
                            isDisabledByNoTboxConnect(row.field) -> row.copy(enabled = false)
                            row.field == LeftMenuTabField.MODEM -> row.copy(enabled = true)
                            else -> row
                        }
                    },
                ),
            )

        private fun defaultOrder(): List<LeftMenuTabField> = LeftMenuTabField.defaultOrder()

        fun parseSelectedTabKey(raw: String?): String {
            if (raw.isNullOrBlank()) return SettingsManager.MAIN_SCREEN_TAB_KEY
            if (raw == SettingsManager.MAIN_SCREEN_TAB_KEY) return raw
            if (raw == SettingsManager.UPDATE_TAB_KEY) return raw
            return if (LeftMenuTabField.fromId(raw) != null) raw else SettingsManager.MAIN_SCREEN_TAB_KEY
        }

        fun resolveSelectedTab(rawKey: String, layout: LeftMenuLayout): String {
            val key = parseSelectedTabKey(rawKey)
            if (key == SettingsManager.MAIN_SCREEN_TAB_KEY || key == SettingsManager.UPDATE_TAB_KEY) {
                return key
            }
            return if (key in enabledTabKeys(layout)) key else firstVisibleTabKey(layout)
        }

        fun isSidebarTabEnabled(tabKey: String, layout: LeftMenuLayout): Boolean =
            tabKey == SettingsManager.UPDATE_TAB_KEY ||
                (tabKey != SettingsManager.MAIN_SCREEN_TAB_KEY && tabKey in enabledTabKeys(layout))

        /**
         * Fallback tab when [selectedTab] is a sidebar entry disabled in [layout].
         *
         * Returns `null` when [layout] is still unknown (DataStore not emitted yet) so callers
         * must not rewrite [selectedTab] against [LeftMenuLayout.default] — that default has
         * [LeftMenuTabField.LOGS] off and would clobber a persisted «Журнал» selection on a fresh
         * ViewModel before the real layout arrives.
         */
        fun disabledSelectedTabFallback(selectedTab: String, layout: LeftMenuLayout?): String? {
            if (layout == null) return null
            if (selectedTab == SettingsManager.MAIN_SCREEN_TAB_KEY) return null
            if (isSidebarTabEnabled(selectedTab, layout)) return null
            return firstVisibleTabKey(layout)
        }

        /**
         * Tab to open when leaving Main Screen for the left-menu console.
         * Prefers [lastMenuTabKey] when that sidebar tab is still enabled/visible;
         * otherwise [firstVisibleTabKey].
         */
        fun resolveOpenConsoleTab(lastMenuTabKey: String?, layout: LeftMenuLayout): String {
            val key = parseSelectedTabKey(lastMenuTabKey)
            if (key == SettingsManager.MAIN_SCREEN_TAB_KEY) {
                return firstVisibleTabKey(layout)
            }
            return if (isSidebarTabEnabled(key, layout)) key else firstVisibleTabKey(layout)
        }
    }
}
