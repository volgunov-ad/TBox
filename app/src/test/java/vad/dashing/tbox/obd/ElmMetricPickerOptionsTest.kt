package vad.dashing.tbox.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Robolectric: [ElmMetricCatalog.loadForTests] uses android `org.json`. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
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

    /** P3-2: case-fold + ё→е on the ElmMetricPickerOptions.filter path. */
    @Test
    fun filter_caseFoldAndYo_matchesLabel() {
        val rows = listOf(
            ElmMetricPickerRow(
                id = "uds:74B:22F001",
                label = "Температура все стёкла",
                supportingText = "uds:74B:22F001",
                group = "Jetour UDS",
                keywords = listOf("uds:74B:22F001", "74B", "22F001"),
            ),
            ElmMetricPickerRow(
                id = "rpm",
                label = "Engine RPM",
                supportingText = "rpm",
                group = "Mode 01 / ATRV",
                keywords = listOf("rpm"),
            ),
        )
        assertEquals(
            listOf("uds:74B:22F001"),
            ElmMetricPickerOptions.filter(rows, "СТЁКЛА").map { it.id },
        )
        assertEquals(
            listOf("uds:74B:22F001"),
            ElmMetricPickerOptions.filter(rows, "стекла").map { it.id },
        )
        assertEquals(
            listOf("uds:74B:22F001"),
            ElmMetricPickerOptions.filter(rows, "Температура").map { it.id },
        )
    }

    /** P3-2: CMD from build() is a searchable keyword via filter. */
    @Test
    fun filter_matchesJetourCmdKeyword_fromBuild() {
        ElmMetricCatalog.resetForTests()
        ElmMetricCatalog.loadForTests(
            """[{"HDR":"7E0","CMD":"22ABCD","NM":"Engine Speed","BCM":"1001","UN":6}]""",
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
        assertEquals(
            listOf("uds:7E0:22ABCD"),
            ElmMetricPickerOptions.filter(rows, "22ABCD").map { it.id },
        )
        // Case-fold on CMD keyword (catalog stores uppercase).
        assertEquals(
            listOf("uds:7E0:22ABCD"),
            ElmMetricPickerOptions.filter(rows, "22abcd").map { it.id },
        )
        ElmMetricCatalog.resetForTests()
    }

    /** P3-2: multi-word query — every word must match on the filter path. */
    @Test
    fun filter_multiWordQuery_requiresAllWords() {
        val rows = listOf(
            ElmMetricPickerRow(
                id = "uds:7E0:220108",
                label = "Engine Speed",
                supportingText = "uds:7E0:220108",
                group = "Jetour UDS",
                keywords = listOf("uds:7E0:220108", "7E0", "220108", "uds"),
            ),
            ElmMetricPickerRow(
                id = "coolant_temp",
                label = "Coolant temperature",
                supportingText = "coolant_temp",
                group = "Mode 01 / ATRV",
                keywords = listOf("coolant_temp"),
            ),
        )
        assertEquals(
            listOf("uds:7E0:220108"),
            ElmMetricPickerOptions.filter(rows, "engine 7E0").map { it.id },
        )
        assertEquals(
            listOf("uds:7E0:220108"),
            ElmMetricPickerOptions.filter(rows, "jetour 220108").map { it.id },
        )
        assertTrue(
            ElmMetricPickerOptions.filter(rows, "engine coolant").isEmpty(),
        )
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
