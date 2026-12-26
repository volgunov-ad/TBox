package vad.dashing.tbox.automation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vad.dashing.tbox.mbcan.MbCanKnownVehiclePropertyId
import vad.dashing.tbox.obd.ElmMetricCatalog
import vad.dashing.tbox.obd.JetourUdsNameCatalog
import vad.dashing.tbox.ruEn

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AutomationDefinitionSearchTest {

    @Test
    fun emptyQuery_matchesEverything() {
        assertTrue(AutomationDefinitionSearch.matches("", namedRule()))
        assertTrue(AutomationDefinitionSearch.matches("   ", namedRule()))
    }

    @Test
    fun nameAndDescription_stillMatch() {
        val rule = namedRule(name = "Утро", description = "Прогрев салона")
        assertTrue(AutomationDefinitionSearch.matches("утро", rule))
        assertTrue(AutomationDefinitionSearch.matches("прогрев", rule))
        assertFalse(AutomationDefinitionSearch.matches("климат", rule))
    }

    @Test
    fun signalTrigger_matchesLabelKeywordsAndStorageKey() {
        val rule = AutomationDefinition(
            name = "Без имени про руль",
            description = "",
            triggers = listOf(
                AutomationTrigger.StateEquals(
                    id = "1",
                    signal = AutomationSignalId.STEERING_WHEEL_HEAT,
                    source = AutomationSignalSource.HEAD_UNIT,
                    expectedState = "on",
                ),
            ),
            actions = listOf(AutomationAction.Delay(1_000L)),
        )
        // Catalog label / synonym path (same as signal picker).
        assertTrue(AutomationDefinitionSearch.matches("обогрев", rule))
        assertTrue(AutomationDefinitionSearch.matches("руль", rule))
        assertTrue(AutomationDefinitionSearch.matches("печка", rule))
        assertTrue(AutomationDefinitionSearch.matches("steering wheel heat", rule))
        assertFalse(AutomationDefinitionSearch.matches("громкость", rule))
    }

    @Test
    fun builtinAction_matchesPickerKeywordsAndStorageKey() {
        val rule = AutomationDefinition(
            name = "Правило без громкости в имени",
            triggers = listOf(
                AutomationTrigger.SystemEvent(
                    id = "1",
                    event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
                ),
            ),
            actions = listOf(
                AutomationAction.Builtin(
                    type = AutomationBuiltinActionType.SET_MEDIA_VOLUME,
                    intValue = 10,
                ),
            ),
        )
        assertTrue(AutomationDefinitionSearch.matches("громкость", rule))
        assertTrue(AutomationDefinitionSearch.matches("set media volume", rule))
        assertTrue(AutomationDefinitionSearch.matches("музыка", rule))
        // System-event picker label still searchable (flavor language).
        assertTrue(
            AutomationDefinitionSearch.matches(
                ruEn("фоновая служба", "background service"),
                rule,
            ),
        )
        assertFalse(AutomationDefinitionSearch.matches("обогрев руля", rule))
    }

    @Test
    fun canAction_matchesCatalogLabelAndKeywords() {
        val rule = AutomationDefinition(
            name = "CAN без имени",
            triggers = listOf(
                AutomationTrigger.Interval(id = "1", intervalMillis = 60_000L),
            ),
            actions = listOf(
                AutomationAction.CanCommand(
                    bus = AutomationCanBus.VEHICLE,
                    propertyId = MbCanKnownVehiclePropertyId.STEERING_WHEEL_HEAT_SWITCH,
                    operation = AutomationCanOperation.SET,
                    value = 1,
                ),
            ),
        )
        assertTrue(AutomationDefinitionSearch.matches("обогрев", rule))
        assertTrue(AutomationDefinitionSearch.matches("руль", rule))
        assertTrue(AutomationDefinitionSearch.matches("печка", rule))
        assertFalse(AutomationDefinitionSearch.matches("wifi", rule))
    }

    @Test
    fun nestedIfThenElse_indexesThenBranchAction() {
        val rule = AutomationDefinition(
            name = "Вложенное",
            triggers = listOf(
                AutomationTrigger.Time(
                    id = "1",
                    at = AutomationTimeOfDay(8, 0),
                ),
            ),
            actions = listOf(
                AutomationAction.IfThenElse(
                    condition = AutomationCondition.Always,
                    thenActions = listOf(
                        AutomationAction.Builtin(
                            type = AutomationBuiltinActionType.ESP_BLE_RELAY_TOGGLE,
                        ),
                    ),
                    elseActions = emptyList(),
                ),
            ),
        )
        assertTrue(AutomationDefinitionSearch.matches("espBleRelay", rule))
        assertTrue(AutomationDefinitionSearch.matches("ble реле", rule))
        assertFalse(AutomationDefinitionSearch.matches("круиз", rule))
    }

    @Test
    fun multiWord_requiresAllPartsAcrossFields() {
        val rule = AutomationDefinition(
            name = "Ночное",
            description = "",
            triggers = listOf(
                AutomationTrigger.StateEquals(
                    id = "1",
                    signal = AutomationSignalId.GEAR_MODE,
                    source = AutomationSignalSource.HEAD_UNIT,
                    expectedState = "P",
                ),
            ),
            actions = listOf(
                AutomationAction.Builtin(type = AutomationBuiltinActionType.SET_MEDIA_VOLUME),
            ),
        )
        // Synonym from gear signal + keyword from media-volume action.
        assertTrue(AutomationDefinitionSearch.matches("парковка громкость", rule))
        assertFalse(AutomationDefinitionSearch.matches("парковка круиз", rule))
    }

    @Test
    fun elmJetourCondition_matchesLocalizedNameAndRawId() {
        ElmMetricCatalog.resetForTests()
        val udsId = "uds:7E0:220108"
        val localized = "[ECM] Скорость (высокое разрешение)"
        JetourUdsNameCatalog.loadForTests(sequenceOf("$udsId\t$localized"))
        ElmMetricCatalog.loadForTestsWithNameOverlay(
            """[{"HDR":"7E0","CMD":"220108","NM":"Vehicle speed (high res)","BCM":"1001","UN":1}]""",
        )
        val rule = AutomationDefinition(
            name = "Правило без ELM в имени",
            description = "",
            triggers = listOf(
                AutomationTrigger.SystemEvent(
                    id = "1",
                    event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
                ),
            ),
            conditions = listOf(
                AutomationCondition.Numeric(
                    signal = AutomationSignalId.ELM327_METRIC,
                    source = AutomationSignalSource.APP,
                    comparison = AutomationComparison.ABOVE,
                    expectedValue = 80.0,
                    elmPidId = udsId,
                ),
            ),
            actions = listOf(AutomationAction.Delay(1L)),
        )
        assertTrue(AutomationDefinitionSearch.matches("Скорость", rule))
        assertTrue(AutomationDefinitionSearch.matches(udsId, rule))
        assertFalse(AutomationDefinitionSearch.matches("круиз", rule))
        ElmMetricCatalog.resetForTests()
    }

    @Test
    fun stateConditionNotEquals_matchesNeRavno() {
        val rule = AutomationDefinition(
            name = "Правило без сравнения в имени",
            description = "",
            triggers = listOf(
                AutomationTrigger.SystemEvent(
                    id = "1",
                    event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
                ),
            ),
            conditions = listOf(
                AutomationCondition.State(
                    signal = AutomationSignalId.GEAR_MODE,
                    source = AutomationSignalSource.HEAD_UNIT,
                    expectedState = "P",
                    negate = true,
                ),
            ),
            actions = listOf(AutomationAction.Delay(1L)),
        )
        assertTrue(AutomationDefinitionSearch.matches("не равно", rule))
        assertTrue(AutomationDefinitionSearch.searchKeywords(rule).any { it.contains("не равно") })
    }

    private fun namedRule(
        name: String = "Обогрев руля",
        description: String = "Утром в холод",
    ): AutomationDefinition = AutomationDefinition(
        name = name,
        description = description,
        triggers = listOf(
            AutomationTrigger.SystemEvent(
                id = "1",
                event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
            ),
        ),
        actions = listOf(AutomationAction.Delay(500L)),
    )
}
