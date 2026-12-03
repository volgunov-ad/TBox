package vad.dashing.voice.llm

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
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
import vad.dashing.voice.nlu.CommandMatch
import vad.dashing.voice.nlu.VoiceIntent
import vad.dashing.voice.nlu.VoiceInvokePlanner
import vad.dashing.voice.nlu.VoiceSlotParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class VoiceCloudAgentTest {
    private lateinit var server: MockWebServer
    private lateinit var agent: VoiceCloudAgent

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        agent = VoiceCloudAgent(OpenAiCompatibleClient())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private val catalog = ApiCatalog(
        catalogVersion = 11,
        signals = listOf(
            CatalogSignal(
                id = "outside_temperature",
                label = "Температура снаружи",
                unit = "°C",
                valueType = "number",
                sources = listOf("head_unit"),
                voiceAliasesRu = listOf("на улице"),
            ),
        ),
        actionTypes = listOf(
            CatalogAction(
                type = "builtin",
                actionType = "media_next",
                label = "Следующий трек",
                voiceAliasesRu = listOf("следующий"),
            ),
            CatalogAction(
                type = "can_command",
                label = "Климат",
                voiceAliasesRu = listOf("включи климат"),
            ),
            CatalogAction(
                type = "can_command",
                bus = "vehicle",
                propertyId = 188,
                label = "Климат питание",
                voiceAliasesRu = listOf("включи климат"),
                operations = listOf("set"),
                signalId = "hvac_power",
                write = vad.dashing.voice.api.CatalogWriteSchema(
                    kind = vad.dashing.voice.api.CatalogWriteSchema.KIND_BINARY,
                    options = listOf(
                        vad.dashing.voice.api.CatalogWriteOption("off", "off"),
                        vad.dashing.voice.api.CatalogWriteOption("on", "on"),
                    ),
                ),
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
    fun mapToolCall_querySignal() {
        val outcome = agent.mapToolCall(
            CloudToolCall("1", VoiceAgentTools.QUERY_SIGNAL, """{"signalId":"outside_temperature"}"""),
            catalog,
            automations,
        )
        assertTrue(outcome is CloudAgentOutcome.Intent)
        val intent = (outcome as CloudAgentOutcome.Intent).intent
        assertTrue(intent is VoiceIntent.QuerySignal)
        assertEquals("outside_temperature", (intent as VoiceIntent.QuerySignal).signal.id)
    }

    @Test
    fun mapToolCall_rejectsUnknownSignal() {
        val outcome = agent.mapToolCall(
            CloudToolCall("1", VoiceAgentTools.QUERY_SIGNAL, """{"signalId":"nope"}"""),
            catalog,
            automations,
        )
        assertEquals(null, outcome)
    }

    @Test
    fun mapToolCall_invokeBuiltin() {
        val outcome = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"builtin","actionType":"media_next"}""",
            ),
            catalog,
            automations,
        )
        assertTrue(outcome?.intent is VoiceIntent.InvokeAction)
        assertEquals(
            "media_next",
            (outcome!!.intent as VoiceIntent.InvokeAction).action.actionType,
        )
    }

    @Test
    fun mapToolCall_rejectsCanCommandWithoutWrite() {
        val outcome = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","actionType":"hvac"}""",
            ),
            catalog,
            automations,
        )
        assertEquals(null, outcome)
    }

    @Test
    fun mapToolCall_acceptsCanCommandWithWriteAndValue() {
        val outcome = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","bus":"vehicle","propertyId":188,"value":"on"}""",
            ),
            catalog,
            automations,
        )
        assertTrue(outcome?.intent is VoiceIntent.InvokeAction)
        val intent = outcome!!.intent as VoiceIntent.InvokeAction
        assertEquals(188, intent.action.propertyId)
        assertTrue(intent.slotOverride is vad.dashing.voice.nlu.VoiceSlotParser.Slot.Binary)
        assertEquals(
            true,
            (intent.slotOverride as vad.dashing.voice.nlu.VoiceSlotParser.Slot.Binary).on,
        )
    }

    @Test
    fun mapToolCall_runAutomationByName() {
        val outcome = agent.mapToolCall(
            CloudToolCall("1", VoiceAgentTools.RUN_AUTOMATION, """{"name":"Климат"}"""),
            catalog,
            automations,
        )
        assertTrue(outcome?.intent is VoiceIntent.RunAutomation)
        assertEquals("климат", (outcome!!.intent as VoiceIntent.RunAutomation).automation.name)
    }

    @Test
    fun resolve_fallsBackWhenNotConfigured() {
        val outcome = agent.resolve(
            phrase = "сколько градусов",
            settings = CloudLlmSettings(),
            catalog = catalog,
            automations = automations,
        )
        assertEquals(CloudAgentOutcome.Fallback, outcome)
    }

    @Test
    fun clarifyThenContinue_resolvesTool() {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "choices": [{
                    "finish_reason": "stop",
                    "message": {
                      "role": "assistant",
                      "content": "Какая температура: на улице или в салоне?"
                    }
                  }]
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "choices": [{
                    "finish_reason": "tool_calls",
                    "message": {
                      "role": "assistant",
                      "content": null,
                      "tool_calls": [{
                        "id": "call_1",
                        "type": "function",
                        "function": {
                          "name": "query_signal",
                          "arguments": "{\"signalId\":\"outside_temperature\"}"
                        }
                      }]
                    }
                  }]
                }
                """.trimIndent(),
            ),
        )
        val settings = configuredSettings()
        val first = agent.resolve("температура", settings, catalog, automations)
        assertTrue(first is CloudAgentOutcome.Clarify)
        first as CloudAgentOutcome.Clarify
        assertTrue(first.question.contains("улице"))

        val second = agent.continueClarify("на улице", first.session, settings, catalog, automations)
        assertTrue(second is CloudAgentOutcome.Intent)
        val intent = (second as CloudAgentOutcome.Intent).intent as VoiceIntent.QuerySignal
        assertEquals("outside_temperature", intent.signal.id)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun continueClarify_doesNotOpenSecondClarify() {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "choices": [{
                    "finish_reason": "stop",
                    "message": {
                      "role": "assistant",
                      "content": "Какой именно сигнал?"
                    }
                  }]
                }
                """.trimIndent(),
            ),
        )
        val settings = configuredSettings()
        val session = ClarifySession(
            history = listOf(
                CloudChatMessage(role = "system", content = "sys"),
                CloudChatMessage(role = "user", content = "температура"),
                CloudChatMessage(role = "assistant", content = "Какая температура?"),
            ),
            originalPhrase = "температура",
        )
        val outcome = agent.continueClarify("ещё раз", session, settings, catalog, automations)
        // Second round may Speak the question text, but must not return Clarify.
        assertFalse(outcome is CloudAgentOutcome.Clarify)
        assertTrue(outcome is CloudAgentOutcome.Speak)
    }

    @Test
    fun clarifyDetector_recognizesQuestions() {
        assertTrue(ClarifyQuestionDetector.isClarifyQuestion("Какой сигнал?"))
        assertTrue(ClarifyQuestionDetector.isClarifyQuestion("Уточните правило"))
        assertFalse(ClarifyQuestionDetector.isClarifyQuestion("Не понял запрос"))
    }

    @Test
    fun freeformSpeak_allowsLongAnswer() {
        val story = "А. ".repeat(200).trim() // well over SHORT_MAX_CHARS
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "choices": [{
                    "finish_reason": "stop",
                    "message": {"role":"assistant","content":${org.json.JSONObject.quote(story)}}
                  }]
                }
                """.trimIndent(),
            ),
        )
        val withFreeform = configuredSettings().copy(allowFreeformSpeak = true)
        val outcome = agent.resolve(
            "расскажи историю Нижнего Новгорода",
            withFreeform,
            catalog,
            automations,
        )
        assertTrue(outcome is CloudAgentOutcome.Speak)
        assertTrue((outcome as CloudAgentOutcome.Speak).text.length > FreeformSpeakLimits.SHORT_MAX_CHARS)
    }

    @Test
    fun withoutFreeform_longAnswerFallsBack() {
        val story = "А. ".repeat(200).trim()
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "choices": [{
                    "finish_reason": "stop",
                    "message": {"role":"assistant","content":${org.json.JSONObject.quote(story)}}
                  }]
                }
                """.trimIndent(),
            ),
        )
        val outcome = agent.resolve(
            "расскажи историю",
            configuredSettings().copy(allowFreeformSpeak = false),
            catalog,
            automations,
        )
        assertEquals(CloudAgentOutcome.Fallback, outcome)
    }

    @Test
    fun resolve_httpErrorIsFailedNotFallback() {
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":"boom"}"""))
        val outcome = agent.resolve(
            "сколько градусов",
            configuredSettings(),
            catalog,
            automations,
        )
        assertTrue(outcome is CloudAgentOutcome.Failed)
        assertTrue((outcome as CloudAgentOutcome.Failed).message.contains("500"))
    }

    @Test
    fun mapToolCall_skipsDisabledAutomation() {
        val outcome = agent.mapToolCall(
            CloudToolCall("1", VoiceAgentTools.RUN_AUTOMATION, """{"name":"Климат"}"""),
            catalog,
            automations.map { it.copy(enabled = false) },
        )
        assertEquals(null, outcome)
    }

    @Test
    fun mapToolCall_optionStateStringIsOptionSlot() {
        val drive = CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = 41,
            label = "Режим вождения",
            voiceAliasesRu = listOf("режим"),
            operations = listOf("set"),
            write = CatalogWriteSchema(
                kind = CatalogWriteSchema.KIND_OPTIONS,
                options = listOf(
                    CatalogWriteOption("ECO", 2),
                    CatalogWriteOption("SPT", 1),
                ),
            ),
        )
        for (value in listOf("sport", "face", "heat_1")) {
            val outcome = agent.mapToolCall(
                CloudToolCall(
                    "1",
                    VoiceAgentTools.INVOKE_ACTION,
                    """{"type":"can_command","bus":"vehicle","propertyId":41,"value":"$value"}""",
                ),
                catalog.copy(actionTypes = catalog.actionTypes + drive),
                automations,
            )
            val intent = outcome?.intent as? VoiceIntent.InvokeAction
            assertTrue(intent != null)
            val slot = intent!!.slotOverride
            assertTrue(slot is VoiceSlotParser.Slot.Option)
            assertEquals(value, (slot as VoiceSlotParser.Slot.Option).state)
        }
    }

    @Test
    fun catalogPrompt_listsOptionStatesAndSkipsDisabledAutomations() {
        val drive = CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = 70,
            label = "Режим вождения",
            voiceAliasesRu = listOf("режим"),
            operations = listOf("set"),
            write = CatalogWriteSchema(
                kind = CatalogWriteSchema.KIND_OPTIONS,
                options = listOf(
                    CatalogWriteOption("ECO", 2),
                    CatalogWriteOption("SPT", 1),
                ),
            ),
        )
        val text = CatalogPromptBuilder.build(
            catalog.copy(actionTypes = listOf(drive)),
            listOf(
                AutomationSummary("1", "климат", enabled = true),
                AutomationSummary("2", "ночной-сценарий", enabled = false),
            ),
        )
        assertTrue(text.contains("ECO,SPT"))
        assertTrue(text.contains("климат"))
        assertFalse(text.contains("ночной-сценарий"))
    }

    @Test
    fun catalogPrompt_includesSignalAndWritableCanCommand() {
        val text = CatalogPromptBuilder.build(catalog, automations)
        assertTrue(text.contains("outside_temperature"))
        assertTrue(text.contains("media_next"))
        assertTrue(text.contains("can_command"))
        assertTrue(text.contains("188"))
        assertTrue(text.contains("климат"))
    }

    @Test
    fun catalogPrompt_keepsSignalsPastFormerCap() {
        val many = (1..200).map { index ->
            CatalogSignal(
                id = "sig_$index",
                label = "Сигнал $index",
                unit = "",
                valueType = "state",
                sources = listOf("head_unit"),
                voiceAliasesRu = emptyList(),
            )
        }
        val text = CatalogPromptBuilder.build(catalog.copy(signals = many), emptyList())
        assertTrue(text.contains("sig_130"))
        assertTrue(text.contains("sig_200"))
    }

    @Test
    fun mapToolCall_turnOnStability_doesNotEmitEspOffOn() {
        val esp = invertedBinary(
            propertyId = 144,
            label = "Отключение ESP (стабилизация)",
            aliases = listOf("отключение esp"),
            signalId = "esp_off",
        )
        val withEsp = catalog.copy(actionTypes = catalog.actionTypes + esp)
        val byProperty = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","bus":"vehicle","propertyId":144,"value":"on"}""",
            ),
            withEsp,
            automations,
            phrase = "включи стабилизацию",
        )
        assertEquals(null, byProperty)
        val bySignal = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","signalId":"esp_off","value":"on"}""",
            ),
            withEsp,
            automations,
            phrase = "включи стабилизацию",
        )
        assertEquals(null, bySignal)
        val named = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","signalId":"esp_off","value":"on"}""",
            ),
            withEsp,
            automations,
            phrase = "включи отключение esp",
        )
        val intent = named?.intent as? VoiceIntent.InvokeAction
        assertTrue(intent != null)
        assertEquals(true, (intent!!.slotOverride as VoiceSlotParser.Slot.Binary).on)
    }

    @Test
    fun mapToolCall_turnOnFrontClimate_doesNotEmitFrontOffOn() {
        val front = invertedBinary(
            propertyId = 90,
            label = "Передний климат",
            aliases = listOf("передний климат"),
            signalId = "hvac_front_off",
        )
        val outcome = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","bus":"vehicle","propertyId":90,"boolValue":true}""",
            ),
            catalog.copy(actionTypes = catalog.actionTypes + front),
            automations,
            phrase = "включи передний климат",
        )
        assertEquals(null, outcome)
    }

    @Test
    fun mapToolCall_disableStability_withoutSlot_writesFeatureOff() {
        val esp = invertedBinary(
            propertyId = 144,
            label = "Отключение ESP (стабилизация)",
            aliases = listOf("отключение esp"),
            signalId = "esp_off",
        )
        val withEsp = catalog.copy(actionTypes = catalog.actionTypes + esp)
        val disable = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","signalId":"esp_off"}""",
            ),
            withEsp,
            automations,
            phrase = "выключи стабилизацию",
        )
        val disableSlot = (disable?.intent as? VoiceIntent.InvokeAction)?.slotOverride
        assertEquals(true, (disableSlot as? VoiceSlotParser.Slot.Binary)?.on)
        val corrected = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","signalId":"esp_off","value":"on"}""",
            ),
            withEsp,
            automations,
            phrase = "выключи отключение esp",
        )
        val correctedSlot = (corrected?.intent as? VoiceIntent.InvokeAction)?.slotOverride
        assertEquals(false, (correctedSlot as? VoiceSlotParser.Slot.Binary)?.on)
        val mixed = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","signalId":"esp_off","value":"on"}""",
            ),
            withEsp,
            automations,
            phrase = "включи стабилизацию и выключи музыку",
        )
        assertEquals(null, mixed)
        val swapped = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","signalId":"esp_off","value":"on"}""",
            ),
            withEsp,
            automations,
            phrase = "выключи музыку и включи стабилизацию",
        )
        assertEquals(null, swapped)
    }

    @Test
    fun mapToolCall_objectThenVerb_writesFeatureOff() {
        val esp = invertedBinary(
            propertyId = 144,
            label = "Отключение ESP (стабилизация)",
            aliases = listOf("отключение esp"),
            signalId = "esp_off",
        )
        val withEsp = catalog.copy(actionTypes = catalog.actionTypes + esp)
        val modelOff = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","signalId":"esp_off","value":"off"}""",
            ),
            withEsp,
            automations,
            phrase = "стабилизацию выключи",
        )
        val offSlot = (modelOff?.intent as? VoiceIntent.InvokeAction)?.slotOverride
        assertEquals(true, (offSlot as? VoiceSlotParser.Slot.Binary)?.on)
        val clarify = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","signalId":"esp_off","value":"on"}""",
            ),
            withEsp,
            automations,
            phrase = "выключить",
        )
        val clarifySlot = (clarify?.intent as? VoiceIntent.InvokeAction)?.slotOverride
        assertEquals(true, (clarifySlot as? VoiceSlotParser.Slot.Binary)?.on)
        val contrast = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","signalId":"esp_off","value":"on"}""",
            ),
            withEsp,
            automations,
            phrase = "выключи не стабилизацию а музыку",
        )
        assertEquals(null, contrast)
    }

    @Test
    fun resolve_objectThenVerb_writesOnWhenModelSaysOff() {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "choices": [{
                    "finish_reason": "tool_calls",
                    "message": {
                      "role": "assistant",
                      "content": null,
                      "tool_calls": [{
                        "id": "call_esp",
                        "type": "function",
                        "function": {
                          "name": "invoke_action",
                          "arguments": "{\"type\":\"can_command\",\"signalId\":\"esp_off\",\"value\":\"off\"}"
                        }
                      }]
                    }
                  }]
                }
                """.trimIndent(),
            ),
        )
        val esp = invertedBinary(
            propertyId = 144,
            label = "Отключение ESP (стабилизация)",
            aliases = listOf("отключение esp"),
            signalId = "esp_off",
        )
        val outcome = agent.resolve(
            phrase = "стабилизацию выключи",
            settings = configuredSettings(),
            catalog = catalog.copy(actionTypes = catalog.actionTypes + esp),
            automations = automations,
        )
        val intent = (outcome as? CloudAgentOutcome.Intent)?.intent as? VoiceIntent.InvokeAction
        assertTrue(outcome is CloudAgentOutcome.Intent)
        assertEquals(true, (intent?.slotOverride as? VoiceSlotParser.Slot.Binary)?.on)
    }

    @Test
    fun resolve_contrastNegation_doesNotSpeakEnable() {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "choices": [{
                    "finish_reason": "tool_calls",
                    "message": {
                      "role": "assistant",
                      "content": null,
                      "tool_calls": [{
                        "id": "call_esp",
                        "type": "function",
                        "function": {
                          "name": "invoke_action",
                          "arguments": "{\"type\":\"can_command\",\"signalId\":\"esp_off\",\"value\":\"on\"}"
                        }
                      }]
                    }
                  }]
                }
                """.trimIndent(),
            ),
        )
        val esp = invertedBinary(
            propertyId = 144,
            label = "Отключение ESP (стабилизация)",
            aliases = listOf("отключение esp"),
            signalId = "esp_off",
        )
        val outcome = agent.resolve(
            phrase = "выключи не стабилизацию а музыку",
            settings = configuredSettings(),
            catalog = catalog.copy(actionTypes = catalog.actionTypes + esp),
            automations = automations,
        )
        assertTrue(outcome is CloudAgentOutcome.Fallback)
    }

    @Test
    fun continueClarify_offVerb_writesFeatureOff() {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "choices": [{
                    "finish_reason": "tool_calls",
                    "message": {
                      "role": "assistant",
                      "content": null,
                      "tool_calls": [{
                        "id": "call_esp",
                        "type": "function",
                        "function": {
                          "name": "invoke_action",
                          "arguments": "{\"type\":\"can_command\",\"signalId\":\"esp_off\",\"value\":\"off\"}"
                        }
                      }]
                    }
                  }]
                }
                """.trimIndent(),
            ),
        )
        val esp = invertedBinary(
            propertyId = 144,
            label = "Отключение ESP (стабилизация)",
            aliases = listOf("отключение esp"),
            signalId = "esp_off",
        )
        val session = ClarifySession(
            history = listOf(
                CloudChatMessage(role = "system", content = "sys"),
                CloudChatMessage(role = "user", content = "стабилизацию"),
                CloudChatMessage(role = "assistant", content = "Выключить?"),
            ),
            originalPhrase = "стабилизацию",
        )
        val outcome = agent.continueClarify(
            "выключить",
            session,
            configuredSettings(),
            catalog.copy(actionTypes = catalog.actionTypes + esp),
            automations,
        )
        val intent = (outcome as? CloudAgentOutcome.Intent)?.intent as? VoiceIntent.InvokeAction
        assertTrue("outcome $outcome", outcome is CloudAgentOutcome.Intent)
        assertEquals(true, (intent?.slotOverride as? VoiceSlotParser.Slot.Binary)?.on)
    }

    @Test
    fun mapToolCall_wrongSeat_doesNotWriteDriver() {
        val seats = seatCatalog()
        val driver = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","bus":"vehicle","propertyId":138,"intValue":4}""",
            ),
            seats,
            automations,
            phrase = "подогрев правого сиденья на три",
        )
        assertEquals(null, driver)
        val question = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","bus":"vehicle","propertyId":138,"intValue":2}""",
            ),
            seats,
            automations,
            phrase = "какой подогрев сиденья",
        )
        val signal = (question?.intent as? VoiceIntent.QuerySignal)?.signal
        assertEquals("front_left_seat_mode", signal?.id)
    }

    @Test
    fun mapToolCall_seatSideWithoutSeatWord_rejectsWrongSeat() {
        val seats = seatCatalog()
        assertEquals(null, seatInvoke("включи подогрев пассажира", 138))
        assertEquals(null, seatInvoke("подогрев пассажира на три", 138))
        val bareChair = seatInvoke("подогрев кресла пассажира", 138)
        assertEquals(
            "front_right_seat_mode",
            (bareChair?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
        )
        assertEquals(null, seatInvoke("подогрев сзади", 138))
        assertEquals(null, seatInvoke("подогрев сзади", 319))
        assertEquals(null, seatInvoke("включи подогрев сзади", 318))
        assertEquals(null, seatInvoke("подогрев второго ряда на три", 138))
        assertEquals(null, seatInvoke("подогрев всех сидений", 138))
        assertEquals(null, seatInvoke("пассажира", 138))
        assertEquals(null, seatInvoke("заднее правое", 138))
        assertEquals(null, seatInvoke("не хочу подогрев пассажира", 139))
        assertEquals(null, seatInvoke("не включать подогрев пассажира", 139))
        assertEquals(null, seatInvoke("выключи подогрев", 138, """{"type":"can_command","bus":"vehicle","propertyId":138,"value":"heat_1"}"""))

        val passenger = seatInvoke("включи подогрев пассажира", 139)
        assertEquals(139, (passenger?.intent as? VoiceIntent.InvokeAction)?.action?.propertyId)
        val beside = seatInvoke("включи подогрев сиденья рядом с водителем", 139)
        assertEquals(139, (beside?.intent as? VoiceIntent.InvokeAction)?.action?.propertyId)
        val behindDriver = seatInvoke("подогрев сиденья за водителем на три", 318)
        val behindAction = (behindDriver?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals(318, behindAction?.propertyId)
        val behindPlan = VoiceInvokePlanner.plan(
            "подогрев сиденья за водителем на три",
            behindAction!!,
            seats,
            behindDriver?.intent.let { (it as VoiceIntent.InvokeAction).slotOverride },
        )
        assertEquals(4, (behindPlan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val behindPassenger = seatInvoke("включи подогрев сиденья за пассажиром", 319)
        assertEquals(319, (behindPassenger?.intent as? VoiceIntent.InvokeAction)?.action?.propertyId)
        val followPassenger = seatInvoke("пассажира", 139)
        assertEquals(139, (followPassenger?.intent as? VoiceIntent.InvokeAction)?.action?.propertyId)
        val followRear = seatInvoke("заднее правое", 319)
        assertEquals(319, (followRear?.intent as? VoiceIntent.InvokeAction)?.action?.propertyId)

        val bare = seatInvoke("подогрев пассажира", 139)
        assertEquals(
            "front_right_seat_mode",
            (bare?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
        )
        val why = seatInvoke("зачем включил подогрев пассажира", 139, """{"type":"can_command","bus":"vehicle","propertyId":139,"value":"heat_1"}""")
        assertEquals(
            "front_right_seat_mode",
            (why?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
        )
        val level = seatInvoke(
            "подогрев пассажира на три",
            139,
            """{"type":"can_command","bus":"vehicle","propertyId":139,"value":"heat_1"}""",
        )
        val levelAction = (level?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals(139, levelAction?.propertyId)
        val levelPlan = VoiceInvokePlanner.plan(
            "подогрев пассажира на три",
            levelAction!!,
            seats,
            (level.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals(4, (levelPlan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val turnedOff = seatInvoke(
            "выключи подогрев сиденья",
            138,
            """{"type":"can_command","bus":"vehicle","propertyId":138,"value":"heat_1"}""",
        )
        val offAction = (turnedOff?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals(138, offAction?.propertyId)
        val offPlan = VoiceInvokePlanner.plan(
            "выключи подогрев сиденья",
            offAction!!,
            seats,
            (turnedOff.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals(1, (offPlan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
    }

    @Test
    fun mapToolCall_contrastStatusAndNegation_doNotWriteTheWrongTool() {
        val seats = listOf(138, 139, 318, 319)
        for (phrase in listOf(
            "включи не подогрев а руля",
            "включи подогрев не сиденья а руля",
        )) {
            for (id in seats) {
                assertEquals("«$phrase» seat $id", null, cabinInvoke(phrase, id))
            }
            val wheel = cabinInvoke(phrase, 188)
            val action = (wheel?.intent as? VoiceIntent.InvokeAction)?.action
            assertEquals(188, action?.propertyId)
            val plan = VoiceInvokePlanner.plan(phrase, action!!, cabinCatalog())
            assertEquals("on", (plan as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        }
        for (phrase in listOf(
            "сиденье пассажира включено",
            "работает ли вентиляция пассажира",
            "вентиляция пассажира",
        )) {
            val outcome = cabinInvoke(phrase, 138, heatOn(138))
            val signal = (outcome?.intent as? VoiceIntent.QuerySignal)?.signal
            assertEquals("front_right_seat_mode", signal?.id)
        }
        val rearVent = cabinInvoke("включена ли вентиляция заднего правого", 138, heatOn(138))
        assertEquals(
            "rear_right_seat_mode",
            (rearVent?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
        )
        val driverVent = cabinInvoke("вентиляция водителя включена", 139, heatOn(139))
        assertEquals(
            "front_left_seat_mode",
            (driverVent?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
        )
        for (phrase in listOf(
            "не включай подогрев",
            "не надо подогрев",
            "не хочу обогрев",
            "не включай обогрев",
            "не включай подогрев руля",
            "подогрев руля не нужен",
            "включи подогрев не надо",
            "включи подогрев нет",
            "включи подогрев отмена",
            "не вздумай включить подогрев сиденья",
        )) {
            assertEquals("«$phrase» seat", null, cabinInvoke(phrase, 138, heatOn(138)))
            assertEquals("«$phrase» wheel", null, cabinInvoke(phrase, 188))
        }
        for (phrase in listOf(
            "подогрев руля включен",
            "зачем включил подогрев руля",
            "какой подогрев руля",
        )) {
            assertEquals(null, cabinInvoke(phrase, 138, heatOn(138)))
            val query = cabinInvoke(phrase, 188)
            assertEquals(
                "steering_wheel_heat",
                (query?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
            )
        }
        val who = cabinInvoke("кто включил подогрев сиденья", 138, heatOn(138))
        assertEquals(
            "front_left_seat_mode",
            (who?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
        )
        for (phrase in listOf(
            "включи подогрев руля а не сиденья",
            "включи подогрев руля но не сиденья",
            "включи подогрев руля без сиденья",
            "включи подогрев руля и не трогай сиденье",
        )) {
            assertEquals(null, cabinInvoke(phrase, 138, heatOn(138)))
            assertEquals(188, (cabinInvoke(phrase, 188)?.intent as? VoiceIntent.InvokeAction)?.action?.propertyId)
        }
        assertEquals(null, cabinInvoke("выключи подогрев руля а не сиденья", 138, heatOn(138)))
        val wheelOff = cabinInvoke("выключи подогрев руля а не сиденья", 188)
        val offAction = (wheelOff?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals(188, offAction?.propertyId)
        val offPlan = VoiceInvokePlanner.plan(
            "выключи подогрев руля а не сиденья",
            offAction!!,
            cabinCatalog(),
            (wheelOff.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals("off", (offPlan as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        assertEquals(null, cabinInvoke("выключи не подогрев сиденья а музыку", 188))
        assertEquals(null, cabinInvoke("включи не подогрев сиденья а вентиляцию", 188))
        assertEquals(null, cabinInvoke("включи музыку", 138, heatOn(138)))
        val bareHeat = cabinInvoke("включи подогрев", 138, """{"type":"can_command","bus":"vehicle","propertyId":138,"value":"vent_1"}""")
        assertEquals(null, bareHeat)
        val heatNotVent = cabinInvoke(
            "включи подогрев сиденья",
            138,
            """{"type":"can_command","bus":"vehicle","propertyId":138,"value":"vent_1"}""",
        )
        val heatAction = (heatNotVent?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals(138, heatAction?.propertyId)
        val heatPlan = VoiceInvokePlanner.plan(
            "включи подогрев сиденья",
            heatAction!!,
            cabinCatalog(),
            (heatNotVent.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals(2, (heatPlan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val theme = CatalogAction(
            type = "builtin",
            actionType = "enable_head_unit_auto_theme",
            label = "Автотема ГУ",
            voiceAliasesRu = listOf("автотема гу"),
        )
        val themeCatalog = cabinCatalog().copy(actionTypes = cabinCatalog().actionTypes + theme)
        for (phrase in listOf("включи авто", "включи режим авто", "режим авто", "выключи авто")) {
            val outcome = agent.mapToolCall(
                CloudToolCall(
                    "1",
                    VoiceAgentTools.INVOKE_ACTION,
                    """{"type":"builtin","actionType":"enable_head_unit_auto_theme"}""",
                ),
                themeCatalog,
                emptyList(),
                phrase = phrase,
            )
            assertEquals("«$phrase» theme", null, outcome)
        }
        val namedTheme = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"builtin","actionType":"enable_head_unit_auto_theme"}""",
            ),
            themeCatalog,
            emptyList(),
            phrase = "включи автотему",
        )
        assertEquals(
            "enable_head_unit_auto_theme",
            (namedTheme?.intent as? VoiceIntent.InvokeAction)?.action?.actionType,
        )
    }

    @Test
    fun mapToolCall_exclusionNegationAndBareSeat_doNotWriteTheWrongTool() {
        val seats = listOf(138, 139, 318, 319)
        val wheelOn = listOf(
            "включи подогрев руля кроме сиденья",
            "включи подогрев руля кроме сидений",
            "включи подогрев руля только не сиденье",
            "включи подогрев руля вместо сиденья",
            "включи руль вместо подогрева сиденья",
            "включи подогрев руля а сиденье оставь",
            "включи не подогрев а руль",
            "включи руль а не сиденье",
            "включи подогрев руля сиденье не трогай",
            "включи подогрев руля а сиденье не надо",
            "только руль не сиденье",
        )
        for (phrase in wheelOn) {
            for (id in seats) {
                assertEquals("«$phrase» seat $id", null, cabinInvoke(phrase, id, heatOn(id)))
            }
            val wheel = cabinInvoke(phrase, 188)
            val action = (wheel?.intent as? VoiceIntent.InvokeAction)?.action
            assertEquals("«$phrase» wheel", 188, action?.propertyId)
            val plan = VoiceInvokePlanner.plan(
                phrase,
                action!!,
                cabinCatalog(),
                (wheel.intent as VoiceIntent.InvokeAction).slotOverride,
            )
            if (phrase.startsWith("только")) {
                assertTrue("«$phrase» plan $plan", plan is VoiceInvokePlanner.Plan.Immediate || plan is VoiceInvokePlanner.Plan.Fail)
                if (plan is VoiceInvokePlanner.Plan.Immediate) {
                    assertEquals("on", plan.payload.getString("value"))
                }
            } else {
                assertEquals("on", (plan as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
            }
        }
        for (id in seats) {
            assertEquals(null, cabinInvoke("выключи подогрев руля кроме сиденья", id, heatOn(id)))
            assertEquals(null, cabinInvoke("выключи руль а сиденье оставь", id, heatOn(id)))
        }
        val wheelOff = cabinInvoke(
            "выключи подогрев руля кроме сиденья",
            188,
            """{"type":"can_command","bus":"vehicle","propertyId":188,"value":"on"}""",
        )
        val offAction = (wheelOff?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals(188, offAction?.propertyId)
        val offPlan = VoiceInvokePlanner.plan(
            "выключи подогрев руля кроме сиденья",
            offAction!!,
            cabinCatalog(),
            (wheelOff.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals("off", (offPlan as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        for (phrase in listOf(
            "не грей руль",
            "руль не грей",
            "не грей",
            "не грей сиденье",
            "не смей включать подогрев руля",
            "не смей включать обогрев руля",
            "не думай включать подогрев руля",
            "даже не думай включать подогрев руля",
            "не спеши включать подогрев руля",
        )) {
            assertEquals("«$phrase» on", null, cabinInvoke(phrase, 188))
            assertEquals(
                "«$phrase» off",
                null,
                cabinInvoke(phrase, 188, """{"type":"can_command","bus":"vehicle","propertyId":188,"value":"off"}"""),
            )
            assertEquals("«$phrase» seat", null, cabinInvoke(phrase, 138, heatOn(138)))
        }
        for (phrase in listOf("руль греется", "руль греется?", "греется руль")) {
            assertEquals(null, cabinInvoke(phrase, 138, heatOn(138)))
            val query = cabinInvoke(phrase, 188)
            assertEquals(
                "steering_wheel_heat",
                (query?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
            )
        }
        val whyOn = cabinInvoke(
            "зачем включать подогрев руля",
            188,
            """{"type":"can_command","bus":"vehicle","propertyId":188,"value":"on"}""",
        )
        assertEquals(
            "steering_wheel_heat",
            (whyOn?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
        )
        for (phrase in listOf(
            "я включил подогрев",
            "включил подогрев",
            "подогрев руля включил",
            "подогрев руля включил?",
        )) {
            assertEquals("«$phrase» seat", null, cabinInvoke(phrase, 138, heatOn(138)))
        }
        val pastWheel = cabinInvoke("подогрев руля включил", 188)
        assertEquals(
            "steering_wheel_heat",
            (pastWheel?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
        )
        for (phrase in listOf(
            "сиденье",
            "включи сиденье",
            "включи кресло",
            "не руль а сиденье",
            "включи вентилятор",
            "включи вентилятор на три",
            "громче",
            "потеплее",
            "включи",
            "выключи",
            "на три",
            "нет спасибо",
            "включи подогрев нет спасибо",
            "ничего",
            "забудь",
            "отбой",
            "передумал",
            "хватит",
            "включи подогрев стоп",
        )) {
            for (id in seats) {
                assertEquals("«$phrase» $id", null, cabinInvoke(phrase, id, heatOn(id)))
            }
        }
        val ventWrite = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_OPTIONS,
            options = listOf(
                CatalogWriteOption("off", 1),
                CatalogWriteOption("heat_1", 2),
                CatalogWriteOption("heat_2", 3),
                CatalogWriteOption("heat_3", 4),
                CatalogWriteOption("vent_1", 5),
                CatalogWriteOption("vent_2", 6),
                CatalogWriteOption("vent_3", 7),
            ),
        )
        val ventCatalog = cabinCatalog().let { catalog ->
            catalog.copy(
                actionTypes = catalog.actionTypes.map { action ->
                    if (action.propertyId == 138) action.copy(write = ventWrite) else action
                },
            )
        }
        val vent = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","bus":"vehicle","propertyId":138,"value":"heat_1"}""",
            ),
            ventCatalog,
            emptyList(),
            phrase = "включи вентиляцию сиденья а не подогрев",
        )
        val ventAction = (vent?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals(138, ventAction?.propertyId)
        val ventPlan = VoiceInvokePlanner.plan(
            "включи вентиляцию сиденья а не подогрев",
            ventAction!!,
            ventCatalog,
            (vent.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals(5, (ventPlan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val phraseOn = cabinInvoke(
            "включи подогрев сиденья",
            138,
            """{"type":"can_command","bus":"vehicle","propertyId":138,"value":"off"}""",
        )
        val onAction = (phraseOn?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals(138, onAction?.propertyId)
        val onPlan = VoiceInvokePlanner.plan(
            "включи подогрев сиденья",
            onAction!!,
            cabinCatalog(),
            (phraseOn.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals(2, (onPlan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val theme = CatalogAction(
            type = "builtin",
            actionType = "enable_head_unit_auto_theme",
            label = "Автотема ГУ",
            voiceAliasesRu = listOf("автотема гу"),
        )
        val themeCatalog = cabinCatalog().copy(actionTypes = cabinCatalog().actionTypes + theme)
        for (phrase in listOf("авто тема", "включи авто тему")) {
            val outcome = agent.mapToolCall(
                CloudToolCall(
                    "1",
                    VoiceAgentTools.INVOKE_ACTION,
                    """{"type":"builtin","actionType":"enable_head_unit_auto_theme"}""",
                ),
                themeCatalog,
                emptyList(),
                phrase = phrase,
            )
            assertEquals(
                "enable_head_unit_auto_theme",
                (outcome?.intent as? VoiceIntent.InvokeAction)?.action?.actionType,
            )
        }
    }

    @Test
    fun mapToolCall_leaveNegationReasonAndTheme_doNotWriteTheWrongTool() {
        val seats = listOf(138, 139, 318, 319)
        val wheelOn = listOf(
            "оставь подогрев сиденья, включи руль",
            "оставь вентиляцию сиденья, включи руль",
            "включи подогрев руля и оставь сиденье",
            "включи подогрев руля, оставь сиденье",
            "включи подогрев руля, а сиденье пусть так",
            "включи подогрев руля, а сиденье пусть остаётся",
            "включи подогрев руля, а сиденье пусть будет как есть",
        )
        for (phrase in wheelOn) {
            for (id in seats) {
                assertEquals("«$phrase» seat $id", null, cabinInvoke(phrase, id, heatOn(id)))
                assertEquals(
                    "«$phrase» seat off $id",
                    null,
                    cabinInvoke(
                        phrase,
                        id,
                        """{"type":"can_command","bus":"vehicle","propertyId":$id,"value":"off"}""",
                    ),
                )
            }
            val wheel = cabinInvoke(phrase, 188)
            val action = (wheel?.intent as? VoiceIntent.InvokeAction)?.action
            assertEquals("«$phrase» wheel", 188, action?.propertyId)
            val plan = VoiceInvokePlanner.plan(
                phrase,
                action!!,
                cabinCatalog(),
                (wheel.intent as VoiceIntent.InvokeAction).slotOverride,
            )
            assertEquals("on", (plan as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        }
        val wheelOff = listOf(
            "выключи подогрев руля но оставь сиденье",
            "оставь подогрев сиденья, выключи руль",
            "выключи подогрев руля и оставь подогрев сиденья",
            "выключи подогрев, сиденье оставь",
            "выключи только руль, не сиденье",
            "выключи руль, только не сиденье",
            "выключи подогрев руля, сиденье не трогай",
        )
        for (phrase in wheelOff) {
            for (id in seats) {
                assertEquals("«$phrase» seat $id", null, cabinInvoke(phrase, id, heatOn(id)))
                assertEquals(
                    "«$phrase» model off $id",
                    null,
                    cabinInvoke(
                        phrase,
                        id,
                        """{"type":"can_command","bus":"vehicle","propertyId":$id,"value":"off"}""",
                    ),
                )
            }
            val wheel = cabinInvoke(
                phrase,
                188,
                """{"type":"can_command","bus":"vehicle","propertyId":188,"value":"on"}""",
            )
            val action = (wheel?.intent as? VoiceIntent.InvokeAction)?.action
            assertEquals("«$phrase» wheel", 188, action?.propertyId)
            val plan = VoiceInvokePlanner.plan(
                phrase,
                action!!,
                cabinCatalog(),
                (wheel.intent as VoiceIntent.InvokeAction).slotOverride,
            )
            assertEquals(
                "off",
                (plan as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"),
            )
        }
        for (phrase in listOf(
            "не подогревай руль",
            "не обогревай руль",
            "не согревай руль",
            "не прогревай руль",
            "не разогревай сиденье",
            "не торопись включать подогрев руля",
        )) {
            assertEquals("«$phrase» wheel", null, cabinInvoke(phrase, 188))
            assertEquals("«$phrase» seat", null, cabinInvoke(phrase, 138, heatOn(138)))
        }
        for (phrase in listOf(
            "руль нагревается",
            "руль подогревается",
            "для чего включать подогрев руля",
            "когда включать подогрев руля",
        )) {
            assertEquals("«$phrase» seat", null, cabinInvoke(phrase, 138, heatOn(138)))
            val query = cabinInvoke(
                phrase,
                188,
                """{"type":"can_command","bus":"vehicle","propertyId":188,"value":"on"}""",
            )
            assertEquals(
                "steering_wheel_heat",
                (query?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
            )
        }
        assertEquals(null, cabinInvoke("включи подогрев, кроме руля", 188))
        for (phrase in listOf(
            "включи подогрев сиденья",
            "включи музыку",
            "громче",
            "включи авто",
            "стоп",
        )) {
            assertEquals("«$phrase»", null, cabinInvoke(phrase, 188))
        }
        val theme = CatalogAction(
            type = "builtin",
            actionType = "enable_head_unit_auto_theme",
            label = "Автотема ГУ",
            voiceAliasesRu = listOf("автотема гу"),
        )
        val themeCatalog = cabinCatalog().copy(actionTypes = cabinCatalog().actionTypes + theme)
        val seatOnLeave = listOf(
            "включи подогрев сиденья, оставь",
            "включи подогрев сиденья оставь",
            "включи обогрев сиденья, оставь",
            "включи подогрев кресла, оставь",
            "включи подогрев сиденья пусть так",
            "включи подогрев сиденья оставь так",
            "включи подогрев в кресле, оставь",
        )
        for (phrase in seatOnLeave) {
            assertEquals("«$phrase» wheel", null, cabinInvoke(phrase, 188))
            assertEquals("«$phrase» passenger", null, cabinInvoke(phrase, 139, heatOn(139)))
            val seat = cabinInvoke(phrase, 138, heatOn(138))
            val action = (seat?.intent as? VoiceIntent.InvokeAction)?.action
            assertEquals("«$phrase» seat", 138, action?.propertyId)
            val plan = VoiceInvokePlanner.plan(
                phrase,
                action!!,
                cabinCatalog(),
                (seat.intent as VoiceIntent.InvokeAction).slotOverride,
            )
            assertEquals(2, (plan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        }
        val seatOffLeave = listOf(
            "выключи подогрев сиденья, оставь",
            "выключи подогрев сиденья оставь",
            "выключи подогрев сиденье, оставь",
            "выключи подогрев сиденье оставь",
            "выключи подогрев сидение, оставь",
            "выключи подогрев кресло оставь",
            "выключи подогрев на сиденье, оставь",
            "выключи подогрев на сидение оставь",
            "выключи подогрев в кресле, оставь",
        )
        for (phrase in seatOffLeave) {
            assertEquals("«$phrase» wheel", null, cabinInvoke(phrase, 188))
            assertEquals("«$phrase» passenger", null, cabinInvoke(phrase, 139, heatOn(139)))
            val seat = cabinInvoke(phrase, 138, heatOn(138))
            val action = (seat?.intent as? VoiceIntent.InvokeAction)?.action
            assertEquals("«$phrase» seat", 138, action?.propertyId)
            val plan = VoiceInvokePlanner.plan(
                phrase,
                action!!,
                cabinCatalog(),
                (seat.intent as VoiceIntent.InvokeAction).slotOverride,
            )
            assertEquals(1, (plan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        }
        val contrastWheel = "не подогревай сиденье, включи руль"
        assertEquals(null, cabinInvoke(contrastWheel, 138, heatOn(138)))
        assertEquals(null, cabinInvoke(contrastWheel, 139, heatOn(139)))
        val contrast = cabinInvoke(contrastWheel, 188)
        val contrastAction = (contrast?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals(188, contrastAction?.propertyId)
        val contrastPlan = VoiceInvokePlanner.plan(
            contrastWheel,
            contrastAction!!,
            cabinCatalog(),
            (contrast.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals("on", (contrastPlan as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        val cold = "когда холодно включи подогрев руля"
        assertEquals(null, cabinInvoke(cold, 138, heatOn(138)))
        val coldWheel = cabinInvoke(cold, 188)
        assertTrue(coldWheel?.intent is VoiceIntent.InvokeAction)
        val coldPlan = VoiceInvokePlanner.plan(
            cold,
            (coldWheel!!.intent as VoiceIntent.InvokeAction).action,
            cabinCatalog(),
            (coldWheel.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals("on", (coldPlan as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        for (phrase in listOf(
            "почему включился подогрев руля",
            "почему сам включился подогрев руля",
            "почему отключился подогрев руля",
            "зачем включился подогрев руля",
            "когда включился подогрев руля",
            "почему включились фары",
            "почему включилось esp",
            "почему выключился кондиционер",
            "почему включился обогрев лобового стекла",
        )) {
            val wheel = cabinInvoke(
                phrase,
                188,
                """{"type":"can_command","bus":"vehicle","propertyId":188,"value":"on"}""",
            )
            assertFalse("«$phrase» → $wheel", wheel?.intent is VoiceIntent.InvokeAction)
        }
        val wheelStatus = cabinInvoke(
            "почему включился подогрев руля",
            188,
            """{"type":"can_command","bus":"vehicle","propertyId":188,"value":"on"}""",
        )
        assertEquals(
            "steering_wheel_heat",
            (wheelStatus?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
        )
        val seatStatus = cabinInvoke(
            "почему выключился подогрев сиденья",
            138,
            heatOn(138),
        )
        assertEquals(
            "front_left_seat_mode",
            (seatStatus?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
        )
        val laterOff = "зачем включать подогрев руля, выключи его"
        val laterOn = "зачем выключать подогрев руля, включи его"
        val offDespiteModel = cabinInvoke(
            laterOff,
            188,
            """{"type":"can_command","bus":"vehicle","propertyId":188,"value":"on"}""",
        )
        val offAction = (offDespiteModel?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals(188, offAction?.propertyId)
        val offPlan = VoiceInvokePlanner.plan(
            laterOff,
            offAction!!,
            cabinCatalog(),
            (offDespiteModel.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals("off", (offPlan as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        val onDespiteModel = cabinInvoke(
            laterOn,
            188,
            """{"type":"can_command","bus":"vehicle","propertyId":188,"value":"off"}""",
        )
        val onAction = (onDespiteModel?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals(188, onAction?.propertyId)
        val onPlan = VoiceInvokePlanner.plan(
            laterOn,
            onAction!!,
            cabinCatalog(),
            (onDespiteModel.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals("on", (onPlan as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        for (phrase in listOf(
            "зачем включать подогрев руля, выключи",
            "когда включать подогрев руля, выключи",
        )) {
            val forcedOn = cabinInvoke(
                phrase,
                188,
                """{"type":"can_command","bus":"vehicle","propertyId":188,"value":"on"}""",
            )
            val forcedAction = (forcedOn?.intent as? VoiceIntent.InvokeAction)?.action
            assertEquals("«$phrase»", 188, forcedAction?.propertyId)
            val forcedPlan = VoiceInvokePlanner.plan(
                phrase,
                forcedAction!!,
                cabinCatalog(),
                (forcedOn.intent as VoiceIntent.InvokeAction).slotOverride,
            )
            assertEquals(
                "off",
                (forcedPlan as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"),
            )
        }
        val bareOn = cabinInvoke(
            "зачем выключать подогрев руля, включи",
            188,
            """{"type":"can_command","bus":"vehicle","propertyId":188,"value":"off"}""",
        )
        val bareOnAction = (bareOn?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals(188, bareOnAction?.propertyId)
        val bareOnPlan = VoiceInvokePlanner.plan(
            "зачем выключать подогрев руля, включи",
            bareOnAction!!,
            cabinCatalog(),
            (bareOn.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals("on", (bareOnPlan as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        for (phrase in listOf(
            "включи подогрев сидения, оставь",
            "включи подогрев сидение оставь",
            "включи подогрев сиденье, оставь",
            "включи подогрев кресло оставь",
            "включи подогрев на сиденье, оставь",
        )) {
            assertEquals("«$phrase» wheel", null, cabinInvoke(phrase, 188))
            assertEquals("«$phrase» passenger", null, cabinInvoke(phrase, 139, heatOn(139)))
            val seat = cabinInvoke(phrase, 138, heatOn(138))
            val action = (seat?.intent as? VoiceIntent.InvokeAction)?.action
            assertEquals("«$phrase» seat", 138, action?.propertyId)
            val plan = VoiceInvokePlanner.plan(
                phrase,
                action!!,
                cabinCatalog(),
                (seat.intent as VoiceIntent.InvokeAction).slotOverride,
            )
            assertEquals(2, (plan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        }
        val seatOffSpell = cabinInvoke("выключи подогрев сидения оставь", 138, heatOn(138))
        val seatOffAction = (seatOffSpell?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals(138, seatOffAction?.propertyId)
        val seatOffPlan = VoiceInvokePlanner.plan(
            "выключи подогрев сидения оставь",
            seatOffAction!!,
            cabinCatalog(),
            (seatOffSpell.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals(1, (seatOffPlan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        assertEquals(null, cabinInvoke("выключи подогрев сидения оставь", 188))
        assertEquals(null, cabinInvoke("выключи подогрев, сиденья оставь", 138, heatOn(138)))
        assertEquals(null, cabinInvoke("выключи подогрев, сиденья оставь", 188))
        for (phrase in listOf(
            "оставь",
            "оставь так",
            "пусть так",
            "оставь как есть",
            "оставь его",
            "включи подогрев оставь",
            "включи обогрев оставь",
            "нет, оставь",
            "да, оставь",
            "ладно оставь",
            "хорошо оставь",
            "оставь всё как есть",
            "пускай так",
            "пускай будет так",
            "включи подогрев пусть так",
        )) {
            assertEquals("«$phrase» wheel", null, cabinInvoke(phrase, 188))
            assertEquals("«$phrase» seat", null, cabinInvoke(phrase, 138, heatOn(138)))
        }
        for (phrase in listOf(
            "не подогревай сиденье, не включай руль",
            "не включай подогрев сиденья, не включай руль",
            "не грей сиденье не включай руль",
        )) {
            assertEquals("«$phrase»", null, cabinInvoke(phrase, 188))
            assertEquals("«$phrase» seat", null, cabinInvoke(phrase, 138, heatOn(138)))
        }
        for (phrase in listOf(
            "оставь подогрев сиденья, включи подогрев",
            "оставь подогрев сиденья и включи подогрев",
        )) {
            assertEquals("«$phrase» seat", null, cabinInvoke(phrase, 138, heatOn(138)))
            assertEquals("«$phrase» passenger", null, cabinInvoke(phrase, 139, heatOn(139)))
            assertEquals("«$phrase» wheel", null, cabinInvoke(phrase, 188))
        }
        for (phrase in listOf(
            "оставь подогрев сиденья, включи подогрев сиденья",
            "оставь подогрев сиденья и включи подогрев сиденья",
        )) {
            assertEquals("«$phrase» wheel", null, cabinInvoke(phrase, 188))
            assertEquals("«$phrase» passenger", null, cabinInvoke(phrase, 139, heatOn(139)))
            val seat = cabinInvoke(phrase, 138, heatOn(138))
            val action = (seat?.intent as? VoiceIntent.InvokeAction)?.action
            assertEquals("«$phrase» seat", 138, action?.propertyId)
            val plan = VoiceInvokePlanner.plan(
                phrase,
                action!!,
                cabinCatalog(),
                (seat.intent as VoiceIntent.InvokeAction).slotOverride,
            )
            assertEquals(2, (plan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        }
        for (phrase in listOf("выключи авто тему", "выключи автотему", "смени тему", "включи тему")) {
            val outcome = agent.mapToolCall(
                CloudToolCall(
                    "1",
                    VoiceAgentTools.INVOKE_ACTION,
                    """{"type":"builtin","actionType":"enable_head_unit_auto_theme"}""",
                ),
                themeCatalog,
                emptyList(),
                phrase = phrase,
            )
            assertEquals("«$phrase»", null, outcome)
        }
    }

    @Test
    fun continueClarify_heatHoldReply_doesNotWrite() {
        for (reply in listOf("не подогревай", "не торопись")) {
            server.enqueue(
                MockResponse().setBody(
                    """
                    {
                      "choices": [{
                        "finish_reason": "tool_calls",
                        "message": {
                          "role": "assistant",
                          "content": null,
                          "tool_calls": [{
                            "id": "call_seat",
                            "type": "function",
                            "function": {
                              "name": "invoke_action",
                              "arguments": "{\"type\":\"can_command\",\"bus\":\"vehicle\",\"propertyId\":138,\"value\":\"heat_1\"}"
                            }
                          }]
                        }
                      }]
                    }
                    """.trimIndent(),
                ),
            )
            val session = ClarifySession(
                history = listOf(
                    CloudChatMessage(role = "system", content = "sys"),
                    CloudChatMessage(role = "user", content = "включи подогрев сиденья"),
                    CloudChatMessage(role = "assistant", content = "Какое сиденье?"),
                ),
                originalPhrase = "включи подогрев сиденья",
            )
            val outcome = agent.continueClarify(reply, session, configuredSettings(), cabinCatalog(), emptyList())
            assertTrue("«$reply» → $outcome", outcome is CloudAgentOutcome.Speak)
            assertFalse(outcome is CloudAgentOutcome.Intent)
        }
    }

    @Test
    fun continueClarify_cancelReply_doesNotWrite() {
        val replies = listOf("нет спасибо", "ничего", "забудь", "отбой", "передумал", "хватит", "стоп")
        for (reply in replies) {
            server.enqueue(
                MockResponse().setBody(
                    """
                    {
                      "choices": [{
                        "finish_reason": "tool_calls",
                        "message": {
                          "role": "assistant",
                          "content": null,
                          "tool_calls": [{
                            "id": "call_seat",
                            "type": "function",
                            "function": {
                              "name": "invoke_action",
                              "arguments": "{\"type\":\"can_command\",\"bus\":\"vehicle\",\"propertyId\":138,\"value\":\"heat_1\"}"
                            }
                          }]
                        }
                      }]
                    }
                    """.trimIndent(),
                ),
            )
            val session = ClarifySession(
                history = listOf(
                    CloudChatMessage(role = "system", content = "sys"),
                    CloudChatMessage(role = "user", content = "включи подогрев"),
                    CloudChatMessage(role = "assistant", content = "Какое сиденье?"),
                ),
                originalPhrase = "включи подогрев",
            )
            val outcome = agent.continueClarify(reply, session, configuredSettings(), cabinCatalog(), emptyList())
            assertTrue("«$reply» → $outcome", outcome is CloudAgentOutcome.Speak)
            assertEquals(CommandMatch.NEGATION_HOLD, (outcome as CloudAgentOutcome.Speak).text)
        }
    }

    @Test
    fun continueClarify_leaveReply_doesNotWrite() {
        val prompts = listOf("включи подогрев", "включи обогрев")
        val replies = listOf(
            "оставь",
            "оставь так",
            "пусть так",
            "оставь как есть",
            "оставь его",
            "нет, оставь",
            "да, оставь",
            "ладно оставь",
            "хорошо оставь",
            "оставь всё как есть",
            "пускай так",
            "пускай будет так",
        )
        for (prompt in prompts) {
            for (reply in replies) {
                server.enqueue(
                    MockResponse().setBody(
                        """
                        {
                          "choices": [{
                            "finish_reason": "tool_calls",
                            "message": {
                              "role": "assistant",
                              "content": null,
                              "tool_calls": [{
                                "id": "call_wheel",
                                "type": "function",
                                "function": {
                                  "name": "invoke_action",
                                  "arguments": "{\"type\":\"can_command\",\"bus\":\"vehicle\",\"propertyId\":188,\"value\":\"on\"}"
                                }
                              }]
                            }
                          }]
                        }
                        """.trimIndent(),
                    ),
                )
                val session = ClarifySession(
                    history = listOf(
                        CloudChatMessage(role = "system", content = "sys"),
                        CloudChatMessage(role = "user", content = prompt),
                        CloudChatMessage(role = "assistant", content = "Какое сиденье?"),
                    ),
                    originalPhrase = prompt,
                )
                val outcome = agent.continueClarify(
                    reply,
                    session,
                    configuredSettings(),
                    cabinCatalog(),
                    emptyList(),
                )
                assertTrue("«$prompt» / «$reply» → $outcome", outcome is CloudAgentOutcome.Speak)
                assertEquals(CommandMatch.NEGATION_HOLD, (outcome as CloudAgentOutcome.Speak).text)
            }
        }
    }

    @Test
    fun mapToolCall_themeCloud_keepsAppAndNightDismissApart() {
        val hu = CatalogAction(
            type = "builtin",
            actionType = "set_hu_day_night_theme",
            label = "Тема ГУ день/ночь",
            voiceAliasesRu = listOf("тема гу", "ночная тема", "дневная тема"),
        )
        val app = CatalogAction(
            type = "builtin",
            actionType = "toggle_app_day_night_theme",
            label = "Тема приложения",
            voiceAliasesRu = listOf("тема", "тема приложения", "смени тему"),
        )
        val catalog = cabinCatalog().copy(
            signals = cabinCatalog().signals + seatSignal(
                "app_theme",
                "Тема приложения: сейчас",
                listOf("тема приложения сейчас"),
            ),
            actionTypes = cabinCatalog().actionTypes + hu + app,
        )
        for (phrase in listOf("смени тему", "тема приложения", "включи тему")) {
            val swapped = agent.mapToolCall(
                CloudToolCall(
                    "1",
                    VoiceAgentTools.INVOKE_ACTION,
                    """{"type":"builtin","actionType":"set_hu_day_night_theme","stringValue":"dark"}""",
                ),
                catalog,
                emptyList(),
                phrase = phrase,
            )
            assertEquals("«$phrase» set_hu", null, swapped)
        }
        for (phrase in listOf("выключи ночную тему", "отключи ночной режим")) {
            val toggled = agent.mapToolCall(
                CloudToolCall(
                    "1",
                    VoiceAgentTools.INVOKE_ACTION,
                    """{"type":"builtin","actionType":"toggle_app_day_night_theme"}""",
                ),
                catalog,
                emptyList(),
                phrase = phrase,
            )
            assertEquals("«$phrase» toggle", null, toggled)
            val named = agent.mapToolCall(
                CloudToolCall(
                    "1",
                    VoiceAgentTools.INVOKE_ACTION,
                    """{"type":"builtin","actionType":"set_hu_day_night_theme","stringValue":"dark"}""",
                ),
                catalog,
                emptyList(),
                phrase = phrase,
            )
            assertEquals("«$phrase» set_hu", null, named)
        }
        val night = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"builtin","actionType":"set_hu_day_night_theme"}""",
            ),
            catalog,
            emptyList(),
            phrase = "включи ночную тему",
        )
        assertEquals(
            "set_hu_day_night_theme",
            (night?.intent as? VoiceIntent.InvokeAction)?.action?.actionType,
        )
        val asked = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"builtin","actionType":"set_hu_day_night_theme","stringValue":"dark"}""",
            ),
            catalog,
            emptyList(),
            phrase = "почему включилась ночная тема",
        )
        assertEquals("app_theme", (asked?.intent as? VoiceIntent.QuerySignal)?.signal?.id)
        for (phrase in listOf(
            "ночная тема выключилась",
            "дневная тема выключилась",
            "ночная тема сменилась",
            "дневная тема сменилась",
            "ночная тема поменялась",
            "с чего тема сменилась",
            "с чего тема переключилась",
            "из-за чего тема переключилась",
            "опять ночная тема выключилась",
        )) {
            val reported = agent.mapToolCall(
                CloudToolCall(
                    "1",
                    VoiceAgentTools.INVOKE_ACTION,
                    """{"type":"builtin","actionType":"set_hu_day_night_theme","stringValue":"dark"}""",
                ),
                catalog,
                emptyList(),
                phrase = phrase,
            )
            assertEquals(
                "«$phrase»",
                "app_theme",
                (reported?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
            )
            val toggledPast = agent.mapToolCall(
                CloudToolCall(
                    "1",
                    VoiceAgentTools.INVOKE_ACTION,
                    """{"type":"builtin","actionType":"toggle_app_day_night_theme"}""",
                ),
                catalog,
                emptyList(),
                phrase = phrase,
            )
            assertEquals("«$phrase» toggle", null, toggledPast)
        }
        for (phrase in listOf("выключи ночную", "убери ночную", "убери дневную")) {
            val bareNight = agent.mapToolCall(
                CloudToolCall(
                    "1",
                    VoiceAgentTools.INVOKE_ACTION,
                    """{"type":"builtin","actionType":"set_hu_day_night_theme","stringValue":"dark"}""",
                ),
                catalog,
                emptyList(),
                phrase = phrase,
            )
            assertEquals("«$phrase»", null, bareNight)
        }
        val enable = "зачем выключать ночную тему, включи"
        val enabled = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"builtin","actionType":"set_hu_day_night_theme","stringValue":"light"}""",
            ),
            catalog,
            emptyList(),
            phrase = enable,
        )
        val enabledAction = (enabled?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals("set_hu_day_night_theme", enabledAction?.actionType)
        val dark = VoiceInvokePlanner.plan(enable, enabledAction!!, catalog)
        assertEquals(
            "dark",
            (dark as VoiceInvokePlanner.Plan.Immediate).payload.getString("stringValue"),
        )
        val readInstead = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.QUERY_SIGNAL,
                """{"signalId":"app_theme"}""",
            ),
            catalog,
            emptyList(),
            phrase = enable,
        )
        assertEquals(
            "set_hu_day_night_theme",
            (readInstead?.intent as? VoiceIntent.InvokeAction)?.action?.actionType,
        )
        val reportedQuery = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.QUERY_SIGNAL,
                """{"signalId":"app_theme"}""",
            ),
            catalog,
            emptyList(),
            phrase = "ночная тема сменилась",
        )
        assertEquals("app_theme", (reportedQuery?.intent as? VoiceIntent.QuerySignal)?.signal?.id)
    }

    @Test
    fun mapToolCall_headlightCommand_doesNotStayARead() {
        val lights = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_OPTIONS,
            options = listOf(
                CatalogWriteOption("AUTO", 1),
                CatalogWriteOption("PARK", 2),
                CatalogWriteOption("LOW", 3),
                CatalogWriteOption("OFF", 4),
            ),
        )
        val catalog = ApiCatalog(
            catalogVersion = 1,
            signals = listOf(
                seatSignal("headlight_mode", "Режим фар", listOf("режим фар", "свет фар", "фары")),
            ),
            actionTypes = listOf(
                CatalogAction(
                    type = "can_command",
                    bus = "vehicle",
                    propertyId = 135,
                    label = "Режим фар",
                    voiceAliasesRu = listOf("фары", "свет", "режим фар"),
                    operations = listOf("set"),
                    signalId = "headlight_mode",
                    write = lights,
                ),
            ),
        )
        val phrase = "зачем включать фары, выключи"
        val queried = agent.mapToolCall(
            CloudToolCall("1", VoiceAgentTools.QUERY_SIGNAL, """{"signalId":"headlight_mode"}"""),
            catalog,
            emptyList(),
            phrase = phrase,
        )
        val action = (queried?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals(135, action?.propertyId)
        val plan = VoiceInvokePlanner.plan(
            phrase,
            action!!,
            catalog,
            (queried.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals(4, (plan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val forcedOn = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","bus":"vehicle","propertyId":135,"value":"AUTO"}""",
            ),
            catalog,
            emptyList(),
            phrase = phrase,
        )
        val forced = (forcedOn?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals(135, forced?.propertyId)
        val off = VoiceInvokePlanner.plan(
            phrase,
            forced!!,
            catalog,
            (forcedOn.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals(4, (off as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        // Signal aliases are «свет фар»; the action alias «свет» is what local uses.
        for (spoken in listOf("выключи дневной свет", "выключи ночной свет")) {
            val daylight = agent.mapToolCall(
                CloudToolCall("1", VoiceAgentTools.QUERY_SIGNAL, """{"signalId":"headlight_mode"}"""),
                catalog,
                emptyList(),
                phrase = spoken,
            )
            val daylightAction = (daylight?.intent as? VoiceIntent.InvokeAction)?.action
            assertEquals("«$spoken»", 135, daylightAction?.propertyId)
            val daylightPlan = VoiceInvokePlanner.plan(
                spoken,
                daylightAction!!,
                catalog,
                (daylight.intent as VoiceIntent.InvokeAction).slotOverride,
            )
            assertEquals(
                "«$spoken»",
                4,
                (daylightPlan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"),
            )
        }
        val musicOff = "зачем включать фары, выключи музыку"
        val stayed = agent.mapToolCall(
            CloudToolCall("1", VoiceAgentTools.QUERY_SIGNAL, """{"signalId":"headlight_mode"}"""),
            catalog,
            emptyList(),
            phrase = musicOff,
        )
        assertEquals(
            "headlight_mode",
            (stayed?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
        )
        val invoked = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","bus":"vehicle","propertyId":135,"value":"OFF"}""",
            ),
            catalog,
            emptyList(),
            phrase = musicOff,
        )
        val invokedAction = (invoked?.intent as? VoiceIntent.InvokeAction)?.action
        if (invokedAction != null) {
            val blocked = VoiceInvokePlanner.plan(
                musicOff,
                invokedAction,
                catalog,
                (invoked.intent as VoiceIntent.InvokeAction).slotOverride,
            )
            assertTrue("«$musicOff» $blocked", blocked is VoiceInvokePlanner.Plan.Fail)
        }
    }

    @Test
    fun mapToolCall_laterEnableOfAnotherObject_doesNotWriteNightTheme() {
        val hu = CatalogAction(
            type = "builtin",
            actionType = "set_hu_day_night_theme",
            label = "Тема ГУ день/ночь",
            voiceAliasesRu = listOf("тема гу", "ночная тема", "дневная тема"),
        )
        val catalog = cabinCatalog().copy(
            signals = cabinCatalog().signals + seatSignal(
                "app_theme",
                "Тема приложения: сейчас",
                listOf("тема приложения сейчас"),
            ),
            actionTypes = cabinCatalog().actionTypes + hu,
        )
        val music = "зачем выключать ночную тему, включи музыку"
        val wheel = "зачем выключать ночную тему, включи подогрев руля"
        val sport = "зачем выключать ночную тему, включи спорт режим"
        val climate = "зачем выключать ночную тему, включи климат"
        for (phrase in listOf(music, wheel, sport, climate)) {
            val wrote = agent.mapToolCall(
                CloudToolCall(
                    "1",
                    VoiceAgentTools.INVOKE_ACTION,
                    """{"type":"builtin","actionType":"set_hu_day_night_theme","stringValue":"dark"}""",
                ),
                catalog,
                emptyList(),
                phrase = phrase,
            )
            assertEquals("«$phrase»", null, wrote)
            val readTheme = agent.mapToolCall(
                CloudToolCall("1", VoiceAgentTools.QUERY_SIGNAL, """{"signalId":"app_theme"}"""),
                catalog,
                emptyList(),
                phrase = phrase,
            )
            assertEquals(
                "«$phrase»",
                "app_theme",
                (readTheme?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
            )
        }
        val bare = "зачем выключать ночную тему, включи"
        val seatRead = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.QUERY_SIGNAL,
                """{"signalId":"front_left_seat_mode"}""",
            ),
            catalog,
            emptyList(),
            phrase = bare,
        )
        assertEquals(
            "front_left_seat_mode",
            (seatRead?.intent as? VoiceIntent.QuerySignal)?.signal?.id,
        )
        val themeRead = agent.mapToolCall(
            CloudToolCall("1", VoiceAgentTools.QUERY_SIGNAL, """{"signalId":"app_theme"}"""),
            catalog,
            emptyList(),
            phrase = bare,
        )
        assertEquals(
            "set_hu_day_night_theme",
            (themeRead?.intent as? VoiceIntent.InvokeAction)?.action?.actionType,
        )
        val wheelWrite = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.QUERY_SIGNAL,
                """{"signalId":"steering_wheel_heat"}""",
            ),
            catalog,
            emptyList(),
            phrase = wheel,
        )
        val wheelAction = (wheelWrite?.intent as? VoiceIntent.InvokeAction)?.action
        assertEquals("steering_wheel_heat", wheelAction?.signalId)
        val heated = VoiceInvokePlanner.plan(
            wheel,
            wheelAction!!,
            catalog,
            (wheelWrite.intent as VoiceIntent.InvokeAction).slotOverride,
        )
        assertEquals("on", (heated as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
    }

    @Test
    fun mapToolCall_differentSeatLeave_doesNotWriteEitherSeat() {
        val left = "оставь подогрев сиденья пассажира, включи подогрев сиденья"
        val right = "оставь подогрев сиденья, включи подогрев сиденья пассажира"
        for (phrase in listOf(left, right)) {
            for (propertyId in listOf(138, 139)) {
                val wrote = agent.mapToolCall(
                    CloudToolCall(
                        "1",
                        VoiceAgentTools.INVOKE_ACTION,
                        """{"type":"can_command","bus":"vehicle","propertyId":$propertyId,"value":"heat_1"}""",
                    ),
                    seatCatalog(),
                    emptyList(),
                    phrase = phrase,
                )
                assertEquals("«$phrase» $propertyId", null, wrote)
            }
        }
        val read = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.QUERY_SIGNAL,
                """{"signalId":"front_right_seat_mode"}""",
            ),
            seatCatalog(),
            emptyList(),
            phrase = left,
        )
        assertEquals(null, read)
    }

    private fun heatOn(propertyId: Int): String =
        """{"type":"can_command","bus":"vehicle","propertyId":$propertyId,"value":"heat_1"}"""

    private fun cabinInvoke(
        phrase: String,
        propertyId: Int,
        arguments: String =
            """{"type":"can_command","bus":"vehicle","propertyId":$propertyId,"value":"on"}""",
    ): CloudAgentOutcome.Intent? =
        agent.mapToolCall(
            CloudToolCall("1", VoiceAgentTools.INVOKE_ACTION, arguments),
            cabinCatalog(),
            emptyList(),
            phrase = phrase,
        )

    private fun cabinCatalog(): ApiCatalog {
        val seats = seatCatalog()
        val binary = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_BINARY,
            options = listOf(
                CatalogWriteOption("off", "off"),
                CatalogWriteOption("on", "on"),
            ),
        )
        val wheel = CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = 188,
            label = "Обогрев руля",
            voiceAliasesRu = listOf("подогрев руля", "обогрев руля"),
            operations = listOf("set"),
            signalId = "steering_wheel_heat",
            write = binary,
        )
        return seats.copy(
            signals = seats.signals + seatSignal(
                "steering_wheel_heat",
                "Обогрев руля",
                listOf("подогрев руля", "обогрев руля", "руль греется"),
            ),
            actionTypes = seats.actionTypes + wheel,
        )
    }

    private fun seatInvoke(
        phrase: String,
        propertyId: Int,
        arguments: String =
            """{"type":"can_command","bus":"vehicle","propertyId":$propertyId,"intValue":2}""",
    ): CloudAgentOutcome.Intent? =
        agent.mapToolCall(
            CloudToolCall("1", VoiceAgentTools.INVOKE_ACTION, arguments),
            seatCatalog(),
            emptyList(),
            phrase = phrase,
        )

    @Test
    fun continueClarify_negation_doesNotDisableEsp() {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "choices": [{
                    "finish_reason": "tool_calls",
                    "message": {
                      "role": "assistant",
                      "content": null,
                      "tool_calls": [{
                        "id": "call_esp",
                        "type": "function",
                        "function": {
                          "name": "invoke_action",
                          "arguments": "{\"type\":\"can_command\",\"signalId\":\"esp_off\",\"value\":\"on\"}"
                        }
                      }]
                    }
                  }]
                }
                """.trimIndent(),
            ),
        )
        val esp = invertedBinary(
            propertyId = 144,
            label = "Отключение ESP (стабилизация)",
            aliases = listOf("отключение esp"),
            signalId = "esp_off",
        )
        val session = ClarifySession(
            history = listOf(
                CloudChatMessage(role = "system", content = "sys"),
                CloudChatMessage(role = "user", content = "выключи"),
                CloudChatMessage(role = "assistant", content = "Что выключить?"),
            ),
            originalPhrase = "выключи",
        )
        val outcome = agent.continueClarify(
            "нет, включи стабилизацию",
            session,
            configuredSettings(),
            catalog.copy(actionTypes = catalog.actionTypes + esp),
            automations,
        )
        assertTrue(outcome is CloudAgentOutcome.Speak)
        assertTrue((outcome as CloudAgentOutcome.Speak).text.contains("включи"))
    }

    @Test
    fun mapToolCall_turnOffFrontClimate_withoutSlot_writesOn() {
        val front = invertedBinary(
            propertyId = 90,
            label = "Передний климат",
            aliases = listOf("передний климат"),
            signalId = "hvac_front_off",
        )
        val outcome = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","bus":"vehicle","propertyId":90}""",
            ),
            catalog.copy(actionTypes = catalog.actionTypes + front),
            automations,
            phrase = "выключи климат",
        )
        val slot = (outcome?.intent as? VoiceIntent.InvokeAction)?.slotOverride
        assertEquals(true, (slot as? VoiceSlotParser.Slot.Binary)?.on)
    }

    @Test
    fun mapToolCall_ambiguousWindow_doesNotWrite() {
        val windows = windowsCatalog()
        val rear = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","bus":"vehicle","propertyId":58,"value":"open"}""",
            ),
            windows,
            emptyList(),
            phrase = "открой заднее стекло",
        )
        assertEquals(null, rear)
        val all = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","bus":"vehicle","propertyId":45,"value":"open"}""",
            ),
            windows,
            emptyList(),
            phrase = "открой окна",
        )
        assertEquals(null, all)
        val exact = agent.mapToolCall(
            CloudToolCall(
                "1",
                VoiceAgentTools.INVOKE_ACTION,
                """{"type":"can_command","bus":"vehicle","propertyId":58,"value":"open"}""",
            ),
            windows,
            emptyList(),
            phrase = "открой заднее левое стекло",
        )
        assertTrue(exact?.intent is VoiceIntent.InvokeAction)
    }

    @Test
    fun resolve_ambiguousWindow_asksWhichGlass() {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "choices": [{
                    "finish_reason": "tool_calls",
                    "message": {
                      "role": "assistant",
                      "content": null,
                      "tool_calls": [{
                        "id": "call_win",
                        "type": "function",
                        "function": {
                          "name": "invoke_action",
                          "arguments": "{\"type\":\"can_command\",\"bus\":\"vehicle\",\"propertyId\":58,\"value\":\"open\"}"
                        }
                      }]
                    }
                  }]
                }
                """.trimIndent(),
            ),
        )
        val outcome = agent.resolve(
            "открой заднее стекло",
            configuredSettings(),
            windowsCatalog(),
            emptyList(),
        )
        assertTrue(outcome is CloudAgentOutcome.Clarify)
        assertTrue((outcome as CloudAgentOutcome.Clarify).question.contains("стекло"))
    }

    @Test
    fun resolve_turnOnStability_speaksRefusalInsteadOfInvoke() {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "choices": [{
                    "finish_reason": "tool_calls",
                    "message": {
                      "role": "assistant",
                      "content": null,
                      "tool_calls": [{
                        "id": "call_esp",
                        "type": "function",
                        "function": {
                          "name": "invoke_action",
                          "arguments": "{\"type\":\"can_command\",\"bus\":\"vehicle\",\"propertyId\":144,\"signalId\":\"esp_off\",\"value\":\"on\"}"
                        }
                      }]
                    }
                  }]
                }
                """.trimIndent(),
            ),
        )
        val esp = invertedBinary(
            propertyId = 144,
            label = "Отключение ESP (стабилизация)",
            aliases = listOf("отключение esp"),
            signalId = "esp_off",
        )
        val outcome = agent.resolve(
            "включи стабилизацию",
            configuredSettings(),
            catalog.copy(actionTypes = catalog.actionTypes + esp),
            automations,
        )
        assertTrue(outcome is CloudAgentOutcome.Speak)
        assertTrue((outcome as CloudAgentOutcome.Speak).text.contains("включи"))
    }

    @Test
    fun catalogPrompt_keepsWritableCanCommandAheadOfLongBuiltinList() {
        val builtins = (1..170).map { index ->
            CatalogAction(
                type = "builtin",
                actionType = "set_media_volume",
                label = "Громкость $index",
                voiceAliasesRu = listOf("громкость $index"),
                write = CatalogWriteSchema(
                    kind = CatalogWriteSchema.KIND_NUMBER,
                    min = 0.0,
                    max = 31.0,
                    step = 1.0,
                ),
            )
        }
        val trunk = CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = 134,
            label = "Багажник",
            voiceAliasesRu = listOf("багажник"),
            operations = listOf("trunk_pulse"),
            write = CatalogWriteSchema(
                kind = CatalogWriteSchema.KIND_PULSE,
                options = listOf(
                    CatalogWriteOption("open", "open"),
                    CatalogWriteOption("close", "close"),
                ),
            ),
        )
        val text = CatalogPromptBuilder.build(
            catalog.copy(actionTypes = builtins + trunk),
            emptyList(),
        )
        assertTrue(text.contains("|134|"))
        assertTrue(text.contains("багажник"))
    }

    @Test
    fun catalogPrompt_marksInvertedBinaryOnAsFeatureOff() {
        val esp = invertedBinary(
            propertyId = 144,
            label = "Отключение ESP (стабилизация)",
            aliases = listOf("отключение esp"),
            signalId = "esp_off",
        )
        val steer = invertedBinary(
            propertyId = 55,
            label = "Обогрев руля",
            aliases = listOf("обогрев руля"),
            signalId = "steering_wheel_heat",
        )
        val text = CatalogPromptBuilder.build(
            catalog.copy(actionTypes = listOf(steer, esp)),
            emptyList(),
        )
        assertTrue(text.contains("выключает функцию"))
        assertTrue(text.lines().any { it.contains("|144|") && it.contains("on=feature_off") })
        assertTrue(text.lines().any { it.contains("|55|") && !it.contains("on=feature_off") })
    }

    @Test
    fun parseChatCompletion_readsToolCalls() {
        val raw = """
            {
              "choices": [{
                "finish_reason": "tool_calls",
                "message": {
                  "role": "assistant",
                  "content": null,
                  "tool_calls": [{
                    "id": "call_1",
                    "type": "function",
                    "function": {
                      "name": "query_signal",
                      "arguments": "{\"signalId\":\"outside_temperature\"}"
                    }
                  }]
                }
              }]
            }
        """.trimIndent()
        val parsed = OpenAiCompatibleClient.parseChatCompletion(raw)
        assertEquals(1, parsed.message.toolCalls.size)
        assertEquals(VoiceAgentTools.QUERY_SIGNAL, parsed.message.toolCalls[0].name)
        assertTrue(parsed.message.toolCalls[0].argumentsJson.contains("outside_temperature"))
    }

    private fun windowsCatalog(): ApiCatalog {
        val write = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_OPTIONS,
            options = listOf(
                CatalogWriteOption("0%", "close"),
                CatalogWriteOption("20%", "vent"),
                CatalogWriteOption("100%", "open"),
            ),
        )
        fun pane(propertyId: Int, signalId: String, label: String, aliases: List<String>) =
            CatalogAction(
                type = "can_command",
                bus = "vehicle",
                propertyId = propertyId,
                label = label,
                voiceAliasesRu = aliases,
                operations = listOf("set"),
                signalId = signalId,
                write = write,
            )
        return ApiCatalog(
            catalogVersion = 1,
            signals = emptyList(),
            actionTypes = listOf(
                pane(58, "window_rear_left", "Стекло заднее левое", listOf("заднее левое стекло")),
                pane(57, "window_rear_right", "Стекло заднее правое", listOf("заднее правое стекло")),
                pane(56, "window_front_left", "Стекло переднее левое", listOf("окно водителя")),
                pane(55, "window_front_right", "Стекло переднее правое", listOf("окно пассажира")),
                pane(47, "window_pos", "Все стёкла", listOf("окна", "стекла", "все окна")),
                pane(45, "sunroof", "Люк", listOf("люк")),
            ),
        )
    }

    private fun seatSignal(id: String, label: String, aliases: List<String>): CatalogSignal =
        CatalogSignal(
            id = id,
            label = label,
            unit = "",
            valueType = "state",
            sources = listOf("head_unit"),
            voiceAliasesRu = aliases,
        )

    private fun seatCatalog(): ApiCatalog {
        fun seat(
            propertyId: Int,
            signalId: String,
            label: String,
            aliases: List<String>,
        ) = CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = propertyId,
            label = label,
            voiceAliasesRu = aliases,
            operations = listOf("set"),
            signalId = signalId,
            write = CatalogWriteSchema(
                kind = CatalogWriteSchema.KIND_OPTIONS,
                options = listOf(
                    CatalogWriteOption("off", 1),
                    CatalogWriteOption("heat_1", 2),
                    CatalogWriteOption("heat_2", 3),
                    CatalogWriteOption("heat_3", 4),
                ),
            ),
        )
        return ApiCatalog(
            catalogVersion = 1,
            signals = listOf(
                seatSignal("front_left_seat_mode", "Левое переднее сиденье", listOf("подогрев сиденья")),
                seatSignal("front_right_seat_mode", "Правое переднее сиденье", listOf("подогрев пассажира")),
                seatSignal("rear_left_seat_mode", "Левое заднее сиденье", listOf("подогрев заднего левого сиденья")),
                seatSignal("rear_right_seat_mode", "Правое заднее сиденье", listOf("подогрев заднего правого сиденья")),
            ),
            actionTypes = listOf(
                seat(
                    138,
                    "front_left_seat_mode",
                    "Левое переднее сиденье",
                    listOf("подогрев сиденья водителя", "подогрев сиденья", "обогрев сиденья"),
                ),
                seat(
                    139,
                    "front_right_seat_mode",
                    "Правое переднее сиденье",
                    listOf("подогрев сиденья пассажира", "подогрев правого сиденья"),
                ),
                seat(
                    318,
                    "rear_left_seat_mode",
                    "Левое заднее сиденье",
                    listOf("подогрев заднего левого сиденья", "подогрев левого заднего сиденья"),
                ),
                seat(
                    319,
                    "rear_right_seat_mode",
                    "Правое заднее сиденье",
                    listOf("подогрев заднего правого сиденья"),
                ),
            ),
        )
    }

    private fun invertedBinary(
        propertyId: Int,
        label: String,
        aliases: List<String>,
        signalId: String,
    ): CatalogAction =
        CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = propertyId,
            label = label,
            voiceAliasesRu = aliases,
            operations = listOf("set"),
            signalId = signalId,
            write = CatalogWriteSchema(
                kind = CatalogWriteSchema.KIND_BINARY,
                options = listOf(
                    CatalogWriteOption("off", "off"),
                    CatalogWriteOption("on", "on"),
                ),
            ),
        )

    private fun configuredSettings(): CloudLlmSettings {
        val base = server.url("v1").toString().trimEnd('/')
        return CloudLlmSettings(
            enabled = true,
            preferCloud = true,
            allowSendPhrases = true,
            baseUrl = base,
            apiKey = "test-key",
            model = "gpt-test",
        )
    }
}
