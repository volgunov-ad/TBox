package vad.dashing.tbox.obd

import vad.dashing.tbox.automation.AutomationPickerSearch

/**
 * One ELM metric row for the searchable picker (widget settings + automations).
 * UI maps this to [vad.dashing.tbox.ui.AutomationPickerOption].
 */
data class ElmMetricPickerRow(
    val id: String,
    val label: String,
    /** Second line (usually the stable id). */
    val supportingText: String,
    val group: String,
    val keywords: List<String> = emptyList(),
)

/**
 * Pure helpers for the searchable ELM metric picker.
 * Matching rules reuse [AutomationPickerSearch] (same as the automation action picker).
 */
object ElmMetricPickerOptions {

    /**
     * Build picker rows for [metrics]. [labelOf] supplies the primary display string
     * (localized Mode 01 name or Jetour NM). [unsupportedHint] is appended to Mode 01
     * labels whose [ObdPid.mode01Pid] is in [unsupportedMode01Pids] (widget discovery mark).
     *
     * Groups are contiguous: Mode 01 / ATRV first (catalog order), then Jetour UDS.
     */
    fun build(
        metrics: List<ElmMetric>,
        labelOf: (ElmMetric) -> String,
        mode01Group: String,
        jetourGroup: String,
        unsupportedMode01Pids: Set<Int> = emptySet(),
        unsupportedHint: String = "",
    ): List<ElmMetricPickerRow> {
        val mode01 = ArrayList<ElmMetricPickerRow>()
        val jetour = ArrayList<ElmMetricPickerRow>()
        for (metric in metrics) {
            val baseLabel = labelOf(metric)
            val marked = when (metric) {
                is ElmMetric.Mode01 -> {
                    val modePid = metric.pid.mode01Pid
                    if (
                        unsupportedHint.isNotEmpty() &&
                        modePid != null &&
                        modePid in unsupportedMode01Pids
                    ) {
                        "$baseLabel — $unsupportedHint"
                    } else {
                        baseLabel
                    }
                }
                is ElmMetric.JetourUds -> baseLabel
            }
            val extraKeywords = when (metric) {
                is ElmMetric.Mode01 -> listOfNotNull(
                    metric.id.replace('_', ' '),
                    baseLabel.takeIf { it != marked },
                )
                is ElmMetric.JetourUds -> listOfNotNull(
                    metric.pid.name.takeIf { it != marked },
                    metric.pid.hdr,
                    metric.pid.cmd,
                    "uds",
                )
            }
            val row = ElmMetricPickerRow(
                id = metric.id,
                label = marked,
                supportingText = metric.id,
                group = when (metric) {
                    is ElmMetric.Mode01 -> mode01Group
                    is ElmMetric.JetourUds -> jetourGroup
                },
                keywords = listOf(metric.id) + extraKeywords,
            )
            when (metric) {
                is ElmMetric.Mode01 -> mode01 += row
                is ElmMetric.JetourUds -> jetour += row
            }
        }
        return mode01 + jetour
    }

    /**
     * Filter picker rows. Empty / blank [query] returns the full list; otherwise
     * every query word must match label / group / keywords / id.
     * Delegates to [AutomationPickerSearch.filterItems] — the same path the
     * searchable dialog uses for ELM (no separate UI filter logic).
     */
    fun filter(
        rows: List<ElmMetricPickerRow>,
        query: String,
    ): List<ElmMetricPickerRow> = AutomationPickerSearch.filterItems(
        items = rows,
        query = query,
        label = { it.label },
        groupLabel = { it.group },
        keywords = { it.keywords },
        storageKey = { it.id },
    )

    /**
     * Closed-field selected id for the searchable ELM picker.
     *
     * Before Jetour assets load, [ElmMetricCatalog.fromId] is null for `uds:…`
     * while state already holds that id. Do **not** fall back to the first Mode 01
     * option (that briefly flashed the wrong label). Hold [elmPidId] until
     * [resolvedId] is non-null after [ElmMetricCatalog.ensureLoaded].
     */
    fun closedFieldSelectedId(
        elmPidId: String,
        resolvedId: String?,
        firstOptionId: String,
    ): String {
        if (resolvedId != null) return resolvedId
        val key = elmPidId.trim()
        if (key.isNotEmpty()) return key
        return firstOptionId
    }

    /**
     * Closed-field display label. Prefer the option label when the id is in the
     * loaded list; otherwise show [selectedId] (held UDS id before asset load).
     */
    fun closedFieldLabel(
        selectedId: String,
        optionLabel: String?,
    ): String = optionLabel?.takeIf { it.isNotBlank() } ?: selectedId
}
