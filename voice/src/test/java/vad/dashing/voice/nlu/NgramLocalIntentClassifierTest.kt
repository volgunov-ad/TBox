package vad.dashing.voice.nlu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vad.dashing.voice.api.ApiCatalog
import vad.dashing.voice.api.AutomationSummary
import vad.dashing.voice.api.CatalogAction
import vad.dashing.voice.api.CatalogSignal
import vad.dashing.voice.api.CatalogWriteOption
import vad.dashing.voice.api.CatalogWriteSchema

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class NgramLocalIntentClassifierTest {
    private val classifier = NgramLocalIntentClassifier()

    private val catalog = ApiCatalog(
        catalogVersion = 11,
        signals = listOf(
            CatalogSignal(
                id = "fuel_level_percent",
                label = "Уровень топлива",
                unit = "%",
                valueType = "number",
                sources = listOf("head_unit"),
                voiceAliasesRu = listOf("сколько бензина", "уровень топлива", "бак"),
            ),
            CatalogSignal(
                id = "outside_temperature",
                label = "Температура снаружи",
                unit = "°C",
                valueType = "number",
                sources = listOf("head_unit"),
                voiceAliasesRu = listOf("температура на улице", "на улице"),
            ),
        ),
        actionTypes = listOf(
            CatalogAction(
                type = "builtin",
                actionType = "media_next",
                label = "Следующий трек",
                voiceAliasesRu = listOf("следующий трек", "следующий"),
            ),
            CatalogAction(
                type = "can_command",
                label = "Климат",
                voiceAliasesRu = listOf("включи климат"),
            ),
        ),
    )

    private val automations = listOf(
        AutomationSummary(
            id = "f9c025e4-b8c7-4f72-b593-a2ac0e3b4102",
            name = "климат",
            enabled = true,
        ),
    )

    @Test
    fun classifiesParaphraseFuelQuestion() {
        val intent = classifier.classify(
            "скажи пожалуйста сколько бензина осталось",
            catalog,
            automations,
        )
        assertTrue(intent is VoiceIntent.QuerySignal)
        assertEquals("fuel_level_percent", (intent as VoiceIntent.QuerySignal).signal.id)
    }

    @Test
    fun classifiesMediaNext() {
        val intent = classifier.classify("включи следующий трек", catalog, automations)
        assertTrue(intent is VoiceIntent.InvokeAction)
        assertEquals("media_next", (intent as VoiceIntent.InvokeAction).action.actionType)
    }

    @Test
    fun prefersAutomationWhenRunCue() {
        val intent = classifier.classify("запусти климат", catalog, automations)
        assertTrue(intent is VoiceIntent.RunAutomation)
        assertEquals("климат", (intent as VoiceIntent.RunAutomation).automation.name)
    }

    @Test
    fun skipsCanCommand() {
        val intent = classifier.classify("включи климат контроль полностью", catalog, emptyList())
        // Without automation, should not pick can_command; may be Unknown or weak signal.
        if (intent is VoiceIntent.InvokeAction) {
            assertTrue(intent.action.type != "can_command")
        }
    }

    @Test
    fun unknownNoise() {
        assertEquals(
            VoiceIntent.Unknown,
            classifier.classify("расскажи анекдот про слона", catalog, automations),
        )
    }

    @Test
    fun skipsConfirmUnlessExactAlias() {
        val withRestart = catalog.copy(
            actionTypes = catalog.actionTypes + CatalogAction(
                type = "builtin",
                actionType = "restart_tbox",
                label = "Перезапуск TBox",
                safety = "confirm",
                voiceAliasesRu = listOf("рестарт тбокс"),
            ),
        )
        val loose = classifier.classify("сделай рестарт тбокса пожалуйста", withRestart, emptyList())
        if (loose is VoiceIntent.InvokeAction) {
            assertFalse(loose.action.actionType == "restart_tbox")
        }
        val exact = classifier.classify("рестарт тбокс", withRestart, emptyList())
        assertTrue(exact is VoiceIntent.InvokeAction)
        assertEquals("restart_tbox", (exact as VoiceIntent.InvokeAction).action.actionType)
    }

    @Test
    fun skipsParametricBuiltinWithoutWrite() {
        val withRecorder = catalog.copy(
            actionTypes = catalog.actionTypes + CatalogAction(
                type = "builtin",
                actionType = "camd_recorder",
                label = "Регистратор камер",
                voiceAliasesRu = listOf("регистратор камер"),
            ),
        )
        val intent = classifier.classify("включи регистратор камер", withRecorder, emptyList())
        if (intent is VoiceIntent.InvokeAction) {
            assertFalse(intent.action.actionType == "camd_recorder")
        }
    }

    @Test
    fun skipsDisabledAutomation() {
        val disabled = automations.map { it.copy(enabled = false) }
        val intent = classifier.classify("запусти климат", catalog, disabled)
        assertFalse(intent is VoiceIntent.RunAutomation)
    }

    @Test
    fun commandCue_confirmCanCommandBeatsSameAliasSignal() {
        val heat = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_BINARY,
            options = listOf(
                CatalogWriteOption("off", "off"),
                CatalogWriteOption("on", "on"),
            ),
        )
        val steering = ApiCatalog(
            catalogVersion = 1,
            signals = listOf(
                CatalogSignal(
                    id = "steering_wheel_heat",
                    label = "Обогрев руля",
                    unit = "",
                    valueType = "state",
                    sources = listOf("head_unit"),
                    voiceAliasesRu = listOf("обогрев руля"),
                ),
            ),
            actionTypes = listOf(
                CatalogAction(
                    type = "can_command",
                    bus = "vehicle",
                    propertyId = 55,
                    label = "Обогрев руля",
                    safety = "confirm",
                    voiceAliasesRu = listOf("обогрев руля"),
                    operations = listOf("set"),
                    signalId = "steering_wheel_heat",
                    write = heat,
                ),
            ),
        )
        val on = classifier.classify("включи обогрев руля", steering, emptyList())
        assertTrue(on is VoiceIntent.InvokeAction)
        val onAction = (on as VoiceIntent.InvokeAction).action
        val onPlan = VoiceInvokePlanner.plan("включи обогрев руля", onAction, steering)
        assertTrue(onPlan is VoiceInvokePlanner.Plan.Immediate)
        assertEquals("on", (onPlan as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))

        val off = classifier.classify("выключи обогрев руля", steering, emptyList())
        assertTrue(off is VoiceIntent.InvokeAction)
        val offPlan = VoiceInvokePlanner.plan(
            "выключи обогрев руля",
            (off as VoiceIntent.InvokeAction).action,
            steering,
        )
        assertTrue(offPlan is VoiceInvokePlanner.Plan.Immediate)
        assertEquals("off", (offPlan as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
    }

    @Test
    fun dangerousCanCommand_staysExactEvenWithCommandCue() {
        val heat = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_BINARY,
            options = listOf(
                CatalogWriteOption("off", "off"),
                CatalogWriteOption("on", "on"),
            ),
        )
        val steering = ApiCatalog(
            catalogVersion = 1,
            signals = listOf(
                CatalogSignal(
                    id = "steering_wheel_heat",
                    label = "Обогрев руля",
                    unit = "",
                    valueType = "state",
                    sources = listOf("head_unit"),
                    voiceAliasesRu = listOf("обогрев руля"),
                ),
            ),
            actionTypes = listOf(
                CatalogAction(
                    type = "can_command",
                    bus = "vehicle",
                    propertyId = 55,
                    label = "Обогрев руля",
                    safety = "dangerous",
                    voiceAliasesRu = listOf("обогрев руля"),
                    operations = listOf("set"),
                    write = heat,
                ),
            ),
        )
        val intent = classifier.classify("включи обогрев руля", steering, emptyList())
        assertTrue(intent is VoiceIntent.QuerySignal)
        assertEquals("steering_wheel_heat", (intent as VoiceIntent.QuerySignal).signal.id)
    }

    @Test
    fun commandCue_matchesImperativeNotFuture() {
        assertTrue(NgramLocalIntentClassifier.hasCommandCue("включи обогрев руля"))
        assertTrue(NgramLocalIntentClassifier.hasCommandCue("выключи обогрев"))
        assertTrue(NgramLocalIntentClassifier.hasCommandCue("открой окно"))
        assertTrue(NgramLocalIntentClassifier.hasCommandCue("откройте люк"))
        assertTrue(NgramLocalIntentClassifier.hasCommandCue("включить климат"))
        assertFalse(NgramLocalIntentClassifier.hasCommandCue("когда включится обогрев"))
        assertFalse(NgramLocalIntentClassifier.hasCommandCue("когда выключится обогрев"))
    }

    @Test
    fun cosine_identicalIsOne() {
        val v = NgramLocalIntentClassifier.ngramVector("температура")
        assertEquals(1.0, NgramLocalIntentClassifier.cosine(v, v), 1e-6)
    }
}
