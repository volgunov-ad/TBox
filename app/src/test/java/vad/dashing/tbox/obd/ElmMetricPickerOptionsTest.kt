package vad.dashing.tbox.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ElmMetricPickerOptionsTest {

    @Test
    fun filter_emptyQuery_returnsFullList() {
        val rows = sampleRows()
        assertEquals(rows, ElmMetricPickerOptions.filter(rows, ""))
        assertEquals(rows, ElmMetricPickerOptions.filter(rows, "   "))
    }

    @Test
    fun filter_matchesLabelSubstringWords() {
        val rows = sampleRows()
        val filtered = ElmMetricPickerOptions.filter(rows, "coolant")
        assertEquals(listOf("coolant_temp"), filtered.map { it.id })
    }

    @Test
    fun filter_matchesJetourHdrKeyword() {
        ElmMetricCatalog.resetForTests()
        ElmMetricCatalog.loadForTests(
            """[{"HDR":"7E0","CMD":"220108","NM":"Engine Speed","BCM":"1001","UN":6}]""",
        )
        val rows = ElmMetricPickerOptions.build(
            metrics = ElmMetricCatalog.all(),
            labelOf = { metric ->
                when (metric) {
                    is ElmMetric.Mode01 -> metric.id
                    is ElmMetric.JetourUds -> metric.pid.name
                }
            },
            mode01Group = "Mode 01 / ATRV",
            jetourGroup = "Jetour UDS",
        )
        val filtered = ElmMetricPickerOptions.filter(rows, "7E0")
        assertEquals(listOf("uds:7E0:220108"), filtered.map { it.id })
        ElmMetricCatalog.resetForTests()
    }

    @Test
    fun filter_noMatch_returnsEmpty() {
        val rows = sampleRows()
        assertTrue(ElmMetricPickerOptions.filter(rows, "климат").isEmpty())
    }

    @Test
    fun build_marksUnsupportedMode01AndGroupsContiguously() {
        ElmMetricCatalog.resetForTests()
        ElmMetricCatalog.loadForTests(
            """[{"HDR":"7E0","CMD":"220108","NM":"Engine Speed","BCM":"1001","UN":6}]""",
        )
        val metrics = ElmMetricCatalog.all()
        val rows = ElmMetricPickerOptions.build(
            metrics = metrics,
            labelOf = { metric ->
                when (metric) {
                    is ElmMetric.Mode01 -> metric.id
                    is ElmMetric.JetourUds -> metric.pid.name
                }
            },
            mode01Group = "Mode 01 / ATRV",
            jetourGroup = "Jetour UDS",
            unsupportedMode01Pids = setOf(0x0C),
            unsupportedHint = "not in ECU",
        )
        val rpm = rows.first { it.id == "rpm" }
        assertTrue(rpm.label.contains("not in ECU"))
        assertEquals("Mode 01 / ATRV", rpm.group)

        val firstJetour = rows.indexOfFirst { it.group == "Jetour UDS" }
        assertTrue(firstJetour > 0)
        assertTrue(rows.take(firstJetour).all { it.group == "Mode 01 / ATRV" })
        assertTrue(rows.drop(firstJetour).all { it.group == "Jetour UDS" })

        val uds = rows.first { it.id == "uds:7E0:220108" }
        assertEquals("Engine Speed", uds.label)
        ElmMetricCatalog.resetForTests()
    }

    @Test
    fun closedFieldSelectedId_holdsUdsBeforeCatalogResolve() {
        val uds = "uds:7E0:220108"
        assertEquals(
            uds,
            ElmMetricPickerOptions.closedFieldSelectedId(
                elmPidId = uds,
                resolvedId = null,
                firstOptionId = "rpm",
            ),
        )
        assertEquals(
            uds,
            ElmMetricPickerOptions.closedFieldSelectedId(
                elmPidId = "  $uds  ",
                resolvedId = null,
                firstOptionId = "rpm",
            ),
        )
    }

    @Test
    fun closedFieldSelectedId_usesResolvedWhenPresent() {
        assertEquals(
            "uds:7E0:220108",
            ElmMetricPickerOptions.closedFieldSelectedId(
                elmPidId = "uds:7E0:220108",
                resolvedId = "uds:7E0:220108",
                firstOptionId = "rpm",
            ),
        )
    }

    @Test
    fun closedFieldSelectedId_blankFallsBackToFirstOption() {
        assertEquals(
            "rpm",
            ElmMetricPickerOptions.closedFieldSelectedId(
                elmPidId = "  ",
                resolvedId = null,
                firstOptionId = "rpm",
            ),
        )
    }

    @Test
    fun closedFieldLabel_prefersOptionElseHoldsId() {
        assertEquals(
            "Engine Speed",
            ElmMetricPickerOptions.closedFieldLabel("uds:7E0:220108", "Engine Speed"),
        )
        assertEquals(
            "uds:7E0:220108",
            ElmMetricPickerOptions.closedFieldLabel("uds:7E0:220108", null),
        )
        assertEquals(
            "uds:7E0:220108",
            ElmMetricPickerOptions.closedFieldLabel("uds:7E0:220108", "  "),
        )
    }

    private fun sampleRows(): List<ElmMetricPickerRow> = listOf(
        ElmMetricPickerRow(
            id = "rpm",
            label = "Engine RPM",
            supportingText = "rpm",
            group = "Mode 01 / ATRV",
            keywords = listOf("rpm"),
        ),
        ElmMetricPickerRow(
            id = "coolant_temp",
            label = "Coolant temperature",
            supportingText = "coolant_temp",
            group = "Mode 01 / ATRV",
            keywords = listOf("coolant_temp"),
        ),
        ElmMetricPickerRow(
            id = "uds:7E0:220108",
            label = "Engine Speed",
            supportingText = "uds:7E0:220108",
            group = "Jetour UDS",
            keywords = listOf("uds:7E0:220108", "Engine Speed"),
        ),
    )
}
