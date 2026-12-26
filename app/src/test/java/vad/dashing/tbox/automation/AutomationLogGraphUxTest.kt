package vad.dashing.tbox.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vad.dashing.tbox.obd.ElmMetricCatalog
import vad.dashing.tbox.obd.JetourUdsNameCatalog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AutomationLogGraphUxTest {
    @Test
    fun ellipsize_keepsEndpointsAndOmitsMiddle() {
        val samples = (0 until 5).map { i ->
            AutomationLastRunWaitSample(
                elapsedFromWaitStartMs = i * 100L,
                summary = "s$i",
                ready = false,
            )
        }
        val items = ellipsizeAutomationCheckSequence(samples)
        assertEquals(3, items.size)
        assertTrue(items[0] is EllipsizedCheckItem.Value)
        assertEquals(0L, (items[0] as EllipsizedCheckItem.Value).value.elapsedFromWaitStartMs)
        assertEquals(EllipsizedCheckItem.Ellipsis, items[1])
        assertEquals(400L, (items[2] as EllipsizedCheckItem.Value).value.elapsedFromWaitStartMs)
    }

    @Test
    fun ellipsize_shortSequencesUnchanged() {
        assertEquals(0, ellipsizeAutomationCheckSequence<Int>(emptyList()).size)
        assertEquals(1, ellipsizeAutomationCheckSequence(listOf(1)).size)
        val two = ellipsizeAutomationCheckSequence(listOf("a", "b"))
        assertEquals(2, two.size)
        assertTrue(two.none { it is EllipsizedCheckItem.Ellipsis })
    }

    @Test
    fun displayFormat_canCommandSetSummaryIncludesDriveModeValue() {
        val eco6dct = AutomationAction.CanCommand(
            bus = AutomationCanBus.VEHICLE,
            propertyId = vad.dashing.tbox.mbcan.MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE_6DCT_WET,
            operation = AutomationCanOperation.SET,
            value = 1,
        )
        val summary = AutomationDisplayFormat.actionSummary(eco6dct)
        assertTrue(summary.contains("ECO"))
        assertTrue(summary.contains("установить") || summary.contains("set"))
        assertFalse(
            summary.trimEnd().endsWith("установить") || summary.trimEnd().endsWith("set"),
        )

        val toggle = AutomationAction.CanCommand(
            bus = AutomationCanBus.VEHICLE,
            propertyId = vad.dashing.tbox.mbcan.MbCanKnownVehiclePropertyId.ESP_OFF_SWITCH,
            operation = AutomationCanOperation.TOGGLE,
        )
        val toggleSummary = AutomationDisplayFormat.actionSummary(toggle)
        assertTrue(toggleSummary.contains("переключить") || toggleSummary.contains("toggle"))
        assertFalse(toggleSummary.contains(" · установить · ") || toggleSummary.contains(" · set · "))
    }

    @Test
    fun displayFormat_numericConditionUsesSignalAndComparatorSymbols() {
        val condition = AutomationCondition.Numeric(
            signal = AutomationSignalId.ENGINE_RPM,
            source = AutomationSignalSource.TBOX,
            comparison = AutomationComparison.ABOVE,
            expectedValue = 2_000.0,
        )
        val summary = AutomationDisplayFormat.conditionSummary(condition)
        assertFalse(summary.contains("engine_rpm"))
        assertFalse(summary.contains("above"))
        assertTrue(summary.contains(">"))
        assertTrue(summary.contains("2000"))
        val label = AutomationDisplayFormat.signalLabel(AutomationSignalId.ENGINE_RPM)
        assertTrue(summary.startsWith(label))
        assertEquals(">", AutomationDisplayFormat.comparisonLabel(AutomationComparison.ABOVE))
    }

    @Test
    fun displayFormat_stateConditionUsesEqualsAndNotEquals() {
        val equals = AutomationCondition.State(
            signal = AutomationSignalId.GEAR_MODE,
            source = AutomationSignalSource.HEAD_UNIT,
            expectedState = "P",
            negate = false,
        )
        val notEquals = equals.copy(negate = true)
        assertTrue(AutomationDisplayFormat.conditionSummary(equals).contains(" = "))
        assertTrue(AutomationDisplayFormat.conditionSummary(notEquals).contains(" ≠ "))
    }

    @Test
    fun displayFormat_elmJetourUdsUsesLocalizedPidName_notRawId() {
        ElmMetricCatalog.resetForTests()
        val udsId = "uds:7E0:220108"
        val localized = "[ECM] Скорость (высокое разрешение)"
        JetourUdsNameCatalog.loadForTests(sequenceOf("$udsId\t$localized"))
        ElmMetricCatalog.loadForTestsWithNameOverlay(
            """[{"HDR":"7E0","CMD":"220108","NM":"Vehicle speed (high res)","BCM":"1001","UN":1}]""",
        )

        assertEquals(localized, AutomationDisplayFormat.elmMetricLabel(udsId))

        val condition = AutomationCondition.Numeric(
            signal = AutomationSignalId.ELM327_METRIC,
            source = AutomationSignalSource.APP,
            comparison = AutomationComparison.ABOVE,
            expectedValue = 80.0,
            elmPidId = udsId,
        )
        val conditionSummary = AutomationDisplayFormat.conditionSummary(condition)
        assertTrue(conditionSummary.contains(localized))
        assertFalse(conditionSummary.contains(udsId))

        val trigger = AutomationTrigger.NumericThreshold(
            signal = AutomationSignalId.ELM327_METRIC,
            source = AutomationSignalSource.APP,
            direction = AutomationThresholdDirection.ABOVE,
            threshold = 80.0,
            elmPidId = udsId,
        )
        val triggerLabel = AutomationDisplayFormat.triggerConfiguredLabel(trigger)
        assertTrue(triggerLabel.contains(localized))
        assertFalse(triggerLabel.contains(udsId))

        val ifSummary = AutomationDisplayFormat.actionSummary(
            AutomationAction.IfThenElse(
                condition = condition,
                thenActions = listOf(AutomationAction.Delay(1)),
            ),
        )
        assertTrue(ifSummary.contains(localized))
        assertFalse(ifSummary.contains(udsId))

        ElmMetricCatalog.resetForTests()
    }

    @Test
    fun displayFormat_elmJetourUdsFallsBackToJsonNmWithoutOverlay() {
        ElmMetricCatalog.resetForTests()
        val udsId = "uds:7E0:220108"
        ElmMetricCatalog.loadForTests(
            """[{"HDR":"7E0","CMD":"220108","NM":"Vehicle speed (high res)","BCM":"1001","UN":1}]""",
        )
        assertEquals(
            "Vehicle speed (high res)",
            AutomationDisplayFormat.elmMetricLabel(udsId),
        )
        val summary = AutomationDisplayFormat.conditionSummary(
            AutomationCondition.Numeric(
                signal = AutomationSignalId.ELM327_METRIC,
                source = AutomationSignalSource.APP,
                comparison = AutomationComparison.BELOW,
                expectedValue = 10.0,
                elmPidId = udsId,
            ),
        )
        assertTrue(summary.contains("Vehicle speed (high res)"))
        assertFalse(summary.contains(udsId))
        ElmMetricCatalog.resetForTests()
    }

    @Test
    fun displayFormat_elmUnknownUdsKeepsRawIdUntilCatalogLoads() {
        ElmMetricCatalog.resetForTests()
        val udsId = "uds:7E0:220108"
        assertEquals(udsId, AutomationDisplayFormat.elmMetricLabel(udsId))
        ElmMetricCatalog.resetForTests()
    }

    @Test
    fun graphModel_splitsThenAndElseAsSiblingBranches() {
        val nestedIf = AutomationAction.IfThenElse(
            condition = AutomationCondition.Always,
            thenActions = listOf(AutomationAction.Delay(10)),
            elseActions = listOf(AutomationAction.Delay(20)),
        )
        val root = AutomationAction.IfThenElse(
            condition = AutomationCondition.Numeric(
                signal = AutomationSignalId.CAR_SPEED,
                source = AutomationSignalSource.TBOX,
                comparison = AutomationComparison.ABOVE,
                expectedValue = 60.0,
            ),
            thenActions = listOf(
                AutomationAction.Delay(1),
                nestedIf,
            ),
            elseActions = listOf(AutomationAction.Delay(2)),
        )
        val nodes = buildAutomationGraphActions(listOf(root))
        assertEquals(1, nodes.size)
        val ifNode = nodes.first() as AutomationGraphActionNode.IfBranch
        assertEquals(2, ifNode.thenBranch.size)
        assertEquals(1, ifNode.elseBranch.size)
        val nested = ifNode.thenBranch[1] as AutomationGraphActionNode.IfBranch
        assertEquals(1, nested.thenBranch.size)
        assertEquals(1, nested.elseBranch.size)
        assertTrue(ifNode.conditionBody.contains(">"))
        assertFalse(ifNode.conditionBody.contains("car_speed"))
    }

    @Test
    fun formatLastRun_waitSamplesShowEllipsis() {
        val trace = AutomationLastRunTrace(
            automationId = "a",
            runId = "r",
            startedAtEpochMs = 1L,
            finishedAtEpochMs = 2L,
            outcome = AutomationLastRunOutcome.CONDITION_WAIT_TIMEOUT,
            conditionWait = AutomationLastRunConditionWaitTrace(
                waitMillis = 1_000L,
                timedOut = true,
                samples = listOf(
                    AutomationLastRunWaitSample(0L, "first", false),
                    AutomationLastRunWaitSample(300L, "mid", false),
                    AutomationLastRunWaitSample(600L, "mid2", false),
                    AutomationLastRunWaitSample(900L, "last", false),
                ),
            ),
        )
        val text = formatAutomationLastRunTrace(trace)
        assertTrue(text.contains("first"))
        assertTrue(text.contains("last"))
        assertTrue(text.contains("…"))
        assertFalse(text.contains("mid2"))
        assertFalse(text.contains("+300"))
    }
}
