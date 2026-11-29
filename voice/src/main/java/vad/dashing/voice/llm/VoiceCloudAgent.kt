package vad.dashing.voice.llm

import org.json.JSONObject
import vad.dashing.voice.api.ApiCatalog
import vad.dashing.voice.api.AutomationSummary
import vad.dashing.voice.api.CatalogAction
import vad.dashing.voice.api.CatalogSignal
import vad.dashing.voice.nlu.AliasNluMatcher
import vad.dashing.voice.nlu.CommandMatch
import vad.dashing.voice.nlu.RelativeAdjustSolver
import vad.dashing.voice.nlu.SeatGate
import vad.dashing.voice.nlu.TextNormalizer
import vad.dashing.voice.nlu.VoiceIntent
import vad.dashing.voice.nlu.VoiceSlotParser
import vad.dashing.voice.nlu.WindowGate

data class ClarifySession(
    val history: List<CloudChatMessage>,
    val originalPhrase: String,
)

sealed class CloudAgentOutcome {
    data class Intent(val intent: VoiceIntent) : CloudAgentOutcome()
    data class Speak(val text: String) : CloudAgentOutcome()
    data class Clarify(val question: String, val session: ClarifySession) : CloudAgentOutcome()
    data object Fallback : CloudAgentOutcome()

    /** Transport / HTTP / parse failure. Distinct from [Fallback], which means "try local NLU". */
    data class Failed(val message: String) : CloudAgentOutcome()
}

/**
 * OpenAI-compatible tool-calling agent over the External API catalog.
 * Stage C: one-shot tools. Stage D: at most one clarifying follow-up.
 */
class VoiceCloudAgent(
    private val client: OpenAiCompatibleClient = OpenAiCompatibleClient(),
) {
    fun resolve(
        phrase: String,
        settings: CloudLlmSettings,
        catalog: ApiCatalog,
        automations: List<AutomationSummary>,
    ): CloudAgentOutcome {
        if (!settings.looksConfigured()) return CloudAgentOutcome.Fallback
        val trimmed = phrase.trim()
        if (trimmed.isEmpty()) return CloudAgentOutcome.Fallback

        val catalogBlock = CatalogPromptBuilder.build(catalog, automations)
        val messages = listOf(
            CloudChatMessage(
                role = "system",
                content = VoiceAgentTools.systemPrompt(settings.allowFreeformSpeak) +
                    "\n\nКаталог:\n" + catalogBlock,
            ),
            CloudChatMessage(role = "user", content = trimmed),
        )
        return completeRound(
            messages = messages,
            settings = settings,
            catalog = catalog,
            automations = automations,
            originalPhrase = trimmed,
            allowClarify = true,
        )
    }

    /**
     * Second (and last) cloud round after [CloudAgentOutcome.Clarify].
     * Never opens another clarify — Intent, Speak, or Fallback only.
     */
    fun continueClarify(
        reply: String,
        session: ClarifySession,
        settings: CloudLlmSettings,
        catalog: ApiCatalog,
        automations: List<AutomationSummary>,
    ): CloudAgentOutcome {
        if (!settings.looksConfigured()) return CloudAgentOutcome.Fallback
        val trimmed = reply.trim()
        if (trimmed.isEmpty()) return CloudAgentOutcome.Fallback
        val messages = session.history + CloudChatMessage(role = "user", content = trimmed)
        return completeRound(
            messages = messages,
            settings = settings,
            catalog = catalog,
            automations = automations,
            originalPhrase = session.originalPhrase,
            allowClarify = false,
        )
    }

    private fun completeRound(
        messages: List<CloudChatMessage>,
        settings: CloudLlmSettings,
        catalog: ApiCatalog,
        automations: List<AutomationSummary>,
        originalPhrase: String,
        allowClarify: Boolean,
    ): CloudAgentOutcome {
        val chat = client.chatCompletions(
            baseUrl = settings.baseUrl,
            apiKey = settings.apiKey,
            model = settings.model,
            messages = messages,
            tools = VoiceAgentTools.definitions(),
        ).getOrElse { error ->
            return CloudAgentOutcome.Failed(error.message ?: error.javaClass.simpleName)
        }

        val phrase = userUtterance(messages, originalPhrase)
        val latest = messages.lastOrNull { it.role == "user" }?.content.orEmpty()
        if (CommandMatch.isUserCancel(phrase) ||
            (latest.isNotBlank() && latest != phrase && CommandMatch.isUserCancel(latest))
        ) {
            return CloudAgentOutcome.Speak(CommandMatch.NEGATION_HOLD)
        }
        val toolCall = chat.message.toolCalls.firstOrNull()
        if (toolCall != null) {
            val windowMessage = windowClarification(toolCall, catalog, phrase)
            if (windowMessage != null) {
                if (!allowClarify) return CloudAgentOutcome.Speak(windowMessage)
                val history = messages + CloudChatMessage(role = "assistant", content = windowMessage)
                return CloudAgentOutcome.Clarify(
                    question = windowMessage,
                    session = ClarifySession(history = history, originalPhrase = originalPhrase),
                )
            }
            val seatMessage = seatClarification(toolCall, catalog, phrase)
            // «включи не подогрев а руля»: refusing the seat must not swallow the contrast.
            val seatContrast = seatMessage == CommandMatch.NEGATION_HOLD &&
                CommandMatch.seatObjectNegated(phrase)
            if (seatMessage != null && !seatContrast) {
                if (seatMessage == SeatGate.CLARIFY && allowClarify) {
                    val history = messages + CloudChatMessage(role = "assistant", content = seatMessage)
                    return CloudAgentOutcome.Clarify(
                        question = seatMessage,
                        session = ClarifySession(history = history, originalPhrase = originalPhrase),
                    )
                }
                return CloudAgentOutcome.Speak(seatMessage)
            }
            if (refusesDisablingOn(toolCall, catalog, phrase)) {
                return CloudAgentOutcome.Speak(CommandMatch.INVERTED_ON_REFUSAL)
            }
            return mapToolCall(toolCall, catalog, automations, phrase)
                ?: CloudAgentOutcome.Fallback
        }
        val content = chat.message.content?.trim().orEmpty()
        if (content.isEmpty()) return CloudAgentOutcome.Fallback
        if (allowClarify &&
            content.length <= FreeformSpeakLimits.SHORT_MAX_CHARS &&
            ClarifyQuestionDetector.isClarifyQuestion(content)
        ) {
            val history = messages + CloudChatMessage(role = "assistant", content = content)
            return CloudAgentOutcome.Clarify(
                question = content,
                session = ClarifySession(history = history, originalPhrase = originalPhrase),
            )
        }
        if (settings.allowFreeformSpeak) {
            return CloudAgentOutcome.Speak(truncateFreeform(content))
        }
        if (content.length <= FreeformSpeakLimits.SHORT_MAX_CHARS) {
            return CloudAgentOutcome.Speak(content)
        }
        return CloudAgentOutcome.Fallback
    }

    private fun truncateFreeform(text: String): String {
        if (text.length <= FreeformSpeakLimits.FREEFORM_MAX_CHARS) return text
        val cut = text.take(FreeformSpeakLimits.FREEFORM_MAX_CHARS)
        val lastStop = maxOf(
            cut.lastIndexOf('.'),
            cut.lastIndexOf('!'),
            cut.lastIndexOf('?'),
            cut.lastIndexOf('…'),
        )
        val body = if (lastStop > FreeformSpeakLimits.FREEFORM_MAX_CHARS / 2) {
            cut.take(lastStop + 1)
        } else {
            cut.trimEnd()
        }
        return "$body…"
    }

    fun mapToolCall(
        call: CloudToolCall,
        catalog: ApiCatalog,
        automations: List<AutomationSummary>,
        phrase: String = "",
    ): CloudAgentOutcome.Intent? {
        val args = runCatching { JSONObject(call.argumentsJson.ifBlank { "{}" }) }
            .getOrElse { return null }
        val intent = when (call.name) {
            VoiceAgentTools.QUERY_SIGNAL -> {
                val id = args.optString("signalId").trim()
                val signal = catalog.signals.firstOrNull { it.id == id } ?: return null
                if (phrase.isNotBlank()) {
                    if (CommandMatch.differentSeatLeave(phrase) &&
                        signal.id.contains("seat", ignoreCase = true)
                    ) {
                        return null
                    }
                    liveHuTheme(phrase, signal, catalog)?.let { theme ->
                        return CloudAgentOutcome.Intent(theme)
                    }
                    commandedWrite(phrase, signal, catalog)?.let { write ->
                        return CloudAgentOutcome.Intent(write)
                    }
                }
                VoiceIntent.QuerySignal(signal, matchedAlias = "cloud", score = 900)
            }
            VoiceAgentTools.INVOKE_ACTION -> {
                val action = resolveAction(args, catalog.actionTypes) ?: return null
                if (!AliasNluMatcher.isVoiceInvokable(action)) return null
                if (phrase.isNotBlank() && CommandMatch.ambiguousHeatLeave(phrase)) return null
                if (phrase.isNotBlank() && CommandMatch.bareHeatAfterSeatLeave(phrase)) return null
                if (phrase.isNotBlank() &&
                    CommandMatch.differentSeatLeave(phrase) &&
                    SeatGate.isSeat(action)
                ) {
                    return null
                }
                if (WindowGate.rejection(phrase, action, catalog) != null) return null
                if (action.actionType == "enable_head_unit_auto_theme" &&
                    phrase.isNotBlank() &&
                    (!CommandMatch.mentionsTheme(phrase) || CommandMatch.binaryOn(phrase) == false)
                ) {
                    return null
                }
                if (action.actionType == "toggle_app_day_night_theme" && phrase.isNotBlank()) {
                    if (CommandMatch.rejectsNamedThemeWrite(phrase) ||
                        CommandMatch.isHuDayNightPhrase(phrase) ||
                        CommandMatch.isStatusInquiry(phrase)
                    ) {
                        return null
                    }
                }
                if (action.actionType == "set_hu_day_night_theme" && phrase.isNotBlank()) {
                    if (CommandMatch.isAppThemePhrase(phrase)) return null
                    if (CommandMatch.isStatusInquiry(phrase) && !CommandMatch.isThemeStatusQuestion(phrase)) {
                        return null
                    }
                    if (CommandMatch.isThemeStatusQuestion(phrase)) {
                        val signal = catalog.signals.firstOrNull { it.id == "app_theme" }
                            ?: catalog.signals.firstOrNull { it.id == "app_theme_mode" }
                            ?: return null
                        return CloudAgentOutcome.Intent(
                            VoiceIntent.QuerySignal(signal, matchedAlias = "cloud", score = 900),
                        )
                    }
                    if (CommandMatch.rejectsNamedThemeWrite(phrase)) return null
                    if (CommandMatch.skipsHuThemeForDeviceCommand(phrase)) return null
                }
                if (CommandMatch.isDriveMode(action) && CommandMatch.negatedDriveMode(phrase)) {
                    return null
                }
                if (CommandMatch.isSteeringHeat(action) && CommandMatch.rejectsWheelTarget(phrase)) {
                    return null
                }
                if (CommandMatch.isUserCancel(phrase) || CommandMatch.isNegatedCommand(phrase)) {
                    return null
                }
                if (CommandMatch.contrastRejects(action, phrase)) return null
                if (CommandMatch.isBareCabinHeat(phrase) && SeatGate.isSeat(action)) return null
                if (SeatGate.isSeat(action) && CommandMatch.rejectsSeatTarget(phrase)) return null
                val contrastTarget = CommandMatch.seatObjectNegated(phrase) && !SeatGate.isSeat(action)
                val seatRead = !contrastTarget &&
                    (CommandMatch.blocksSeatWrite(phrase) || CommandMatch.isStatusInquiry(phrase)) &&
                    (SeatGate.mentionsSeat(phrase) || SeatGate.isSeat(action))
                if (seatRead) {
                    val seatQuery = SeatGate.querySignal(phrase, catalog) ?: return null
                    return CloudAgentOutcome.Intent(
                        VoiceIntent.QuerySignal(seatQuery, matchedAlias = "cloud", score = 900),
                    )
                }
                if (CommandMatch.isStatusInquiry(phrase)) {
                    return statusQuery(action, catalog, phrase)
                }
                if (SeatGate.writeRejection(phrase, action, catalog) != null) return null
                if (CommandMatch.featureNegated(action, phrase)) return null
                val decision = decideSlot(args, action, phrase)
                if (decision.blocked) return null
                VoiceIntent.InvokeAction(
                    action = action,
                    matchedAlias = "cloud",
                    score = 900,
                    slotOverride = decision.slot,
                )
            }
            VoiceAgentTools.RUN_AUTOMATION -> {
                val automation = resolveAutomation(args, automations) ?: return null
                VoiceIntent.RunAutomation(automation, matchedAlias = "cloud", score = 900)
            }
            else -> return null
        }
        return CloudAgentOutcome.Intent(intent)
    }

    private fun resolveAction(args: JSONObject, actions: List<CatalogAction>): CatalogAction? {
        val type = args.optString("type").trim().ifBlank { "builtin" }
        val actionType = args.optString("actionType").trim().takeIf { it.isNotBlank() }
        val signalId = args.optString("signalId").trim().takeIf { it.isNotBlank() }
        val bus = args.optString("bus").trim().takeIf { it.isNotBlank() }
        val propertyId = if (args.has("propertyId") && !args.isNull("propertyId")) {
            args.optInt("propertyId")
        } else {
            null
        }
        return actions.firstOrNull { action ->
            when (type) {
                "open_main_screen" -> action.type == "open_main_screen"
                "builtin" -> {
                    action.type == "builtin" && (
                        (actionType != null && action.actionType == actionType) ||
                            (signalId != null && action.signalId == signalId)
                        )
                }
                "can_command" -> {
                    action.type == "can_command" && action.write != null && (
                        (propertyId != null && action.propertyId == propertyId &&
                            (bus == null || action.bus == bus)) ||
                            (signalId != null && action.signalId == signalId)
                        )
                }
                else -> false
            }
        }
    }

    /**
     * [blocked] drops an inverted off-switch `on` when the driver asked to enable
     * the feature («включи стабилизацию» + esp_off / hvac_front_off).
     * A missing slot is not a block: the planner reads the phrase.
     */
    private fun decideSlot(
        args: JSONObject,
        action: CatalogAction,
        phrase: String,
    ): SlotDecision {
        val slot = slotFromToolArgs(args)
        if (CommandMatch.featureNegated(action, phrase)) {
            return SlotDecision(blocked = true, slot = null)
        }
        if (CommandMatch.isInvertedOff(action)) {
            when (CommandMatch.invertedSwitch(action, phrase)) {
                CommandMatch.InvertedSwitch.On ->
                    return SlotDecision(blocked = false, slot = VoiceSlotParser.Slot.Binary(true))
                CommandMatch.InvertedSwitch.Off ->
                    return SlotDecision(blocked = false, slot = VoiceSlotParser.Slot.Binary(false))
                CommandMatch.InvertedSwitch.Refuse ->
                    return SlotDecision(blocked = true, slot = null)
                CommandMatch.InvertedSwitch.Absent -> {
                    val requestedOn = slot is VoiceSlotParser.Slot.Binary && slot.on
                    if (requestedOn) return SlotDecision(blocked = true, slot = null)
                }
            }
        }
        val write = action.write
        if (write != null && RelativeAdjustSolver.hasSeatModes(write)) {
            val spokenLevel = VoiceSlotParser.hasLevelCue(phrase)
            if (CommandMatch.binaryOn(phrase) == false && !spokenLevel) {
                return SlotDecision(blocked = false, slot = VoiceSlotParser.Slot.Binary(false))
            }
            if (spokenLevel &&
                !CommandMatch.isNegatedCommand(phrase) &&
                !CommandMatch.isStatusInquiry(phrase)
            ) {
                return SlotDecision(blocked = false, slot = null)
            }
        }
        return SlotDecision(blocked = false, slot = slot)
    }

    private data class SlotDecision(
        val blocked: Boolean,
        val slot: VoiceSlotParser.Slot?,
    )

    private fun slotFromToolArgs(args: JSONObject): VoiceSlotParser.Slot? {
        if (args.has("delta") && !args.isNull("delta")) {
            val delta = args.optInt("delta")
            if (delta != 0) return VoiceSlotParser.Slot.Relative(if (delta > 0) 1 else -1)
        }
        if (args.has("boolValue") && !args.isNull("boolValue")) {
            return VoiceSlotParser.Slot.Binary(args.optBoolean("boolValue"))
        }
        if (args.has("intValue") && !args.isNull("intValue")) {
            return VoiceSlotParser.Slot.AbsoluteNumber(args.optInt("intValue").toDouble())
        }
        if (args.has("value") && !args.isNull("value")) {
            val raw = args.get("value")
            when (raw) {
                is Boolean -> return VoiceSlotParser.Slot.Binary(raw)
                is Number -> return VoiceSlotParser.Slot.AbsoluteNumber(raw.toDouble())
                is String -> {
                    val trimmed = raw.trim()
                    when {
                        trimmed.equals("on", ignoreCase = true) ->
                            return VoiceSlotParser.Slot.Binary(true)
                        trimmed.equals("off", ignoreCase = true) ->
                            return VoiceSlotParser.Slot.Binary(false)
                        trimmed.equals("open", ignoreCase = true) ->
                            return VoiceSlotParser.Slot.Pulse(true)
                        trimmed.equals("close", ignoreCase = true) ->
                            return VoiceSlotParser.Slot.Pulse(false)
                        else -> {
                            val number = trimmed.replace(',', '.').toDoubleOrNull()
                            if (number != null) {
                                return VoiceSlotParser.Slot.AbsoluteNumber(number)
                            }
                            if (trimmed.isNotEmpty()) {
                                return VoiceSlotParser.Slot.Option(trimmed)
                            }
                        }
                    }
                }
            }
        }
        return null
    }

    private fun refusesDisablingOn(
        call: CloudToolCall,
        catalog: ApiCatalog,
        phrase: String,
    ): Boolean {
        if (call.name != VoiceAgentTools.INVOKE_ACTION) return false
        val args = runCatching { JSONObject(call.argumentsJson.ifBlank { "{}" }) }.getOrNull()
            ?: return false
        val action = resolveAction(args, catalog.actionTypes) ?: return false
        if (!CommandMatch.isInvertedOff(action)) return false
        if (CommandMatch.featureNegated(action, phrase)) return false
        val slot = slotFromToolArgs(args)
        return when (CommandMatch.invertedSwitch(action, phrase)) {
            CommandMatch.InvertedSwitch.Refuse -> true
            CommandMatch.InvertedSwitch.Absent ->
                slot is VoiceSlotParser.Slot.Binary && slot.on
            CommandMatch.InvertedSwitch.On -> false
            CommandMatch.InvertedSwitch.Off -> false
        }
    }

    private fun windowClarification(
        call: CloudToolCall,
        catalog: ApiCatalog,
        phrase: String,
    ): String? {
        if (call.name != VoiceAgentTools.INVOKE_ACTION) return null
        val args = runCatching { JSONObject(call.argumentsJson.ifBlank { "{}" }) }.getOrNull()
            ?: return null
        val action = resolveAction(args, catalog.actionTypes) ?: return null
        return WindowGate.rejection(phrase, action, catalog)
    }

    /**
     * A status question reads the action's signal when the phrase names that object.
     * A mismatched tool (seat for «подогрев руля») is not a write and not that query.
     */
    private fun statusQuery(
        action: CatalogAction,
        catalog: ApiCatalog,
        phrase: String,
    ): CloudAgentOutcome.Intent? {
        val signalId = action.signalId ?: return null
        val signal = catalog.signals.firstOrNull { it.id == signalId } ?: return null
        val texts = ArrayList<String>()
        action.label?.let { texts.add(it) }
        texts.addAll(action.voiceAliasesRu)
        texts.add(signal.label)
        texts.addAll(signal.voiceAliasesRu)
        val aligned = texts.any { CommandMatch.aligns(phrase, it) }
        if (!aligned && !CommandMatch.mentionsStatusStem(phrase, texts)) return null
        return CloudAgentOutcome.Intent(
            VoiceIntent.QuerySignal(signal, matchedAlias = "cloud", score = 900),
        )
    }

    private fun seatClarification(
        call: CloudToolCall,
        catalog: ApiCatalog,
        phrase: String,
    ): String? {
        if (call.name != VoiceAgentTools.INVOKE_ACTION) return null
        val args = runCatching { JSONObject(call.argumentsJson.ifBlank { "{}" }) }.getOrNull()
            ?: return null
        val action = resolveAction(args, catalog.actionTypes) ?: return null
        if (CommandMatch.differentSeatLeave(phrase) && SeatGate.isSeat(action)) {
            return SeatGate.CLARIFY
        }
        return SeatGate.writeRejection(phrase, action, catalog)
    }

    /**
     * «зачем выключать ночную тему, включи» sets the head-unit theme.
     * Only a theme signal may be promoted. A headlight or seat read stays a read.
     * A past report («сменилась») and a bare «выключи ночную тему» stay reads.
     * «включи музыку», «спорт режим», and «климат» do not revive the theme.
     */
    private fun liveHuTheme(
        phrase: String,
        signal: CatalogSignal,
        catalog: ApiCatalog,
    ): VoiceIntent.InvokeAction? {
        if (!isThemeSignal(signal)) return null
        if (!CommandMatch.isHuDayNightPhrase(phrase)) return null
        if (CommandMatch.isThemeStatusQuestion(phrase) ||
            CommandMatch.isStatusInquiry(phrase) ||
            CommandMatch.rejectsNamedThemeWrite(phrase) ||
            CommandMatch.skipsHuThemeForDeviceCommand(phrase) ||
            CommandMatch.isNegatedCommand(phrase) ||
            CommandMatch.isUserCancel(phrase)
        ) {
            return null
        }
        val action = catalog.actionTypes.firstOrNull { candidate ->
            candidate.actionType == "set_hu_day_night_theme" &&
                AliasNluMatcher.isVoiceInvokable(candidate)
        } ?: return null
        return VoiceIntent.InvokeAction(action, matchedAlias = "cloud", score = 900)
    }

    /** `app_theme` and a label that actually says «тема». «температура» does not. */
    private fun isThemeSignal(signal: CatalogSignal): Boolean {
        if (signal.id.contains("theme", ignoreCase = true)) return true
        val text = listOf(signal.label).plus(signal.voiceAliasesRu).joinToString(" ")
        return CommandMatch.mentionsThemeWord(text)
    }

    /**
     * «зачем включать фары, выключи» writes that signal's action.
     * The finite verb must name the signal: «выключи музыку» does not write
     * the headlights from the reason clause. Action aliases cover «свет»
     * when the signal only says «свет фар».
     */
    private fun commandedWrite(
        phrase: String,
        signal: CatalogSignal,
        catalog: ApiCatalog,
    ): VoiceIntent.InvokeAction? {
        if (CommandMatch.isStatusInquiry(phrase) ||
            CommandMatch.isNegatedCommand(phrase) ||
            CommandMatch.isUserCancel(phrase)
        ) {
            return null
        }
        val action = catalog.actionTypes.firstOrNull { candidate ->
            candidate.signalId == signal.id && AliasNluMatcher.isVoiceInvokable(candidate)
        } ?: return null
        val texts = ArrayList<String>(signal.voiceAliasesRu.size + 2)
        texts.add(signal.label)
        texts.addAll(signal.voiceAliasesRu)
        texts.addAll(CommandMatch.actionTexts(action))
        val on = CommandMatch.finitePolarityToward(phrase, texts) ?: return null
        return VoiceIntent.InvokeAction(
            action = action,
            matchedAlias = "cloud",
            score = 900,
            slotOverride = VoiceSlotParser.Slot.Binary(on),
        )
    }

    private fun userUtterance(messages: List<CloudChatMessage>, originalPhrase: String): String {
        val users = messages
            .filter { it.role == "user" }
            .map { it.content.orEmpty().trim() }
            .filter { it.isNotEmpty() }
        return users.joinToString(" ").ifBlank { originalPhrase }
    }

    private fun resolveAutomation(
        args: JSONObject,
        automations: List<AutomationSummary>,
    ): AutomationSummary? {
        val id = args.optString("automationId").trim()
        if (id.isNotBlank()) {
            automations.firstOrNull { it.enabled && it.id == id }?.let { return it }
        }
        val name = TextNormalizer.normalize(args.optString("name"))
        if (name.isBlank()) return null
        return automations.firstOrNull { it.enabled && TextNormalizer.normalize(it.name) == name }
    }
}
