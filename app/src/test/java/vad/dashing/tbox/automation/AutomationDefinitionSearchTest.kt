package vad.dashing.tbox.automation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.mbcan.MbCanKnownVehiclePropertyId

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
        // System-event label still searchable.
        assertTrue(AutomationDefinitionSearch.matches("фоновая служба", rule))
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
