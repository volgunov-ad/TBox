package vad.dashing.tbox.automation

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.FloatingScreenCommandResult
import vad.dashing.tbox.FloatingScreenController
import vad.dashing.tbox.FloatingScreens
import vad.dashing.tbox.errorMessage
import vad.dashing.tbox.externalapi.ExternalApiActionSafetyRules
import vad.dashing.tbox.externalapi.ExternalApiVoiceAliasesRu

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AutomationFloatingScreenActionTest {
    private val type = AutomationBuiltinActionType.SET_FLOATING_SCREEN_VISIBILITY
    private val id = FloatingScreens.idOf(2)

    private fun action(op: Int, screen: String = id) =
        AutomationAction.Builtin(type = type, intValue = op, stringValue = screen)

    private fun definition(action: AutomationAction) = AutomationDefinition(
        id = "fs",
        name = "Floating screen",
        enabled = true,
        triggers = listOf(
            AutomationTrigger.SystemEvent(id = "service", event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED),
        ),
        actions = listOf(action),
    )

    @After
    fun tearDown() = FloatingScreenController.detach()

    @Test
    fun codec_roundTrips() {
        (0..2).forEach { op ->
            val json = AutomationCodec.encodeDefinitionDocument(definition(action(op)))
            assertTrue(json.contains("set_floating_screen_visibility"))
            assertEquals(action(op), AutomationCodec.decodeImport(json).getOrThrow().single().actions.single())
        }
    }

    @Test
    fun documentedExamples_areValid() {
        // Same rules as docs/AUTOMATIONS_AI_JSON_GUIDE_RU.md.
        val json = """{"formatVersion": 1, "automations": [{"id": "5d1c7a52-3f0e-4c1b-9a6d-0b7e2f4a8c11", "name": "Скрыть плавающий экран на заднем ходу", "description": "Скрывает плавающий экран 1 при включении заднего хода", "enabled": false, "triggers": [{"type": "state_equals", "id": "1", "signal": "reverse_gear", "source": "head_unit", "expectedState": "on", "negate": false, "holdMillis": 0, "startupBehavior": "fire_if_matching"}], "conditions": [], "actions": [{"type": "builtin", "actionType": "set_floating_screen_visibility", "intValue": 2, "stringValue": "floating-screen-1", "boolValue": false}], "runMode": "single", "maxRuns": 1, "conditionWaitMillis": 0}, {"id": "5d1c7a52-3f0e-4c1b-9a6d-0b7e2f4a8c12", "name": "Вернуть плавающий экран после заднего хода", "description": "Показывает плавающий экран 1 при выключении заднего хода", "enabled": false, "triggers": [{"type": "state_equals", "id": "1", "signal": "reverse_gear", "source": "head_unit", "expectedState": "off", "negate": false, "holdMillis": 0, "startupBehavior": "initialize_only"}], "conditions": [], "actions": [{"type": "builtin", "actionType": "set_floating_screen_visibility", "intValue": 1, "stringValue": "floating-screen-1", "boolValue": false}], "runMode": "single", "maxRuns": 1, "conditionWaitMillis": 0}, {"id": "5d1c7a52-3f0e-4c1b-9a6d-0b7e2f4a8c13", "name": "Скрыть плавающий экран в навигаторе", "description": "Скрывает плавающий экран 1, когда на экране Яндекс Навигатор", "enabled": false, "triggers": [{"type": "state_equals", "id": "1", "signal": "foreground_app", "source": "app", "expectedState": "ru.yandex.yandexnavi", "negate": false, "holdMillis": 0, "startupBehavior": "initialize_only"}], "conditions": [], "actions": [{"type": "builtin", "actionType": "set_floating_screen_visibility", "intValue": 2, "stringValue": "floating-screen-1", "boolValue": false}], "runMode": "single", "maxRuns": 1, "conditionWaitMillis": 0}]}"""
        val rules = AutomationCodec.decodeImport(json).getOrThrow()
        assertEquals(3, rules.size)
        rules.forEach { assertEquals(emptyList<AutomationValidationIssue>(), AutomationValidator.validate(it)) }
        assertEquals(listOf(2, 1, 2), rules.map { (it.actions.single() as AutomationAction.Builtin).intValue })
    }

    @Test
    fun validation_checksScreenAndOperation() {
        (0..2).forEach { assertTrue(AutomationValidator.validate(definition(action(it))).isEmpty()) }
        assertTrue(AutomationValidator.validate(definition(action(3))).any { it.path.endsWith("intValue") })
        assertTrue(AutomationValidator.validate(definition(action(1, "x"))).any { it.path.endsWith("stringValue") })
    }

    @Test
    fun execute_showsHidesAndToggles() {
        FloatingScreenController.attach { true }
        fun shown() = FloatingScreenController.policy.value.isRequested(id)
        assertTrue(executeFloatingScreenVisibility(action(1)).success)
        assertTrue(shown())
        assertTrue(executeFloatingScreenVisibility(action(0)).success)
        assertFalse(shown())
        executeFloatingScreenVisibility(action(0))
        assertTrue(shown())
        executeFloatingScreenVisibility(action(2))
        assertFalse(shown())
    }

    @Test
    fun execute_reportsErrors() {
        fun expect(result: FloatingScreenCommandResult, a: AutomationAction.Builtin) =
            assertEquals(AutomationActionResult.failure(result.errorMessage()!!), executeFloatingScreenVisibility(a))
        FloatingScreenController.detach()
        expect(FloatingScreenCommandResult.UNKNOWN_SCREEN, action(1, "x"))
        expect(FloatingScreenCommandResult.SERVICE_STOPPED, action(1))
        FloatingScreenController.attach { false }
        expect(FloatingScreenCommandResult.NO_PERMISSION, action(1))
        assertFalse(executeFloatingScreenVisibility(action(7)).success)
    }

    @Test
    fun externalApi_sameSafetyAsFloatingPanels() {
        assertEquals(
            ExternalApiActionSafetyRules.builtinSafety(AutomationBuiltinActionType.TOGGLE_HIDE_FLOATING_PANELS),
            ExternalApiActionSafetyRules.builtinSafety(type),
        )
        assertTrue(ExternalApiVoiceAliasesRu.forBuiltin(type).contains("скрой плавающий экран"))
    }
}
