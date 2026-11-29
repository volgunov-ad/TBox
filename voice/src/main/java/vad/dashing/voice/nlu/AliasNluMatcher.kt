package vad.dashing.voice.nlu

import vad.dashing.voice.api.ApiCatalog
import vad.dashing.voice.api.AutomationSummary
import vad.dashing.voice.api.CatalogAction
import vad.dashing.voice.api.CatalogSignal

object TextNormalizer {
    fun normalize(raw: String): String =
        raw.lowercase()
            .replace('ё', 'е')
            .replace(Regex("[^\\p{L}\\p{N}\\s]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}

sealed class VoiceIntent {
    data class QuerySignal(
        val signal: CatalogSignal,
        val matchedAlias: String,
        val score: Int,
    ) : VoiceIntent()

    data class InvokeAction(
        val action: CatalogAction,
        val matchedAlias: String,
        val score: Int,
        /** When set (cloud tool / «ещё»), skips re-parsing the spoken phrase. */
        val slotOverride: VoiceSlotParser.Slot? = null,
    ) : VoiceIntent()

    data class RunAutomation(
        val automation: AutomationSummary,
        val matchedAlias: String,
        val score: Int,
    ) : VoiceIntent()

    /** Ask instead of picking the first catalog row («какое стекло»). */
    data class Clarify(val message: String) : VoiceIntent()

    data object Unknown : VoiceIntent()
}

class AliasNluMatcher(
    private val minAliasLength: Int = 3,
    private val minScore: Int = 30,
) {
    fun match(
        phrase: String,
        catalog: ApiCatalog,
        automations: List<AutomationSummary>,
    ): VoiceIntent {
        val normalized = TextNormalizer.normalize(phrase)
        if (normalized.isEmpty()) return VoiceIntent.Unknown

        val automationHit = bestAutomation(normalized, automations)
        val signalHit = bestSignal(normalized, catalog.signals)
        val rawAction = bestAction(normalized, catalog.actionTypes)
        if (rawAction != null &&
            rawAction.first is VoiceIntent.Clarify &&
            rawAction.second >= minScore
        ) {
            return rawAction.first
        }
        val actionHit = rawAction?.takeUnless { it.first is VoiceIntent.Clarify }

        // Priority: run automation → invoke → query (plan §5).
        val ranked = listOfNotNull(automationHit, actionHit, signalHit)
            .sortedByDescending { it.second }
        val best = ranked.firstOrNull() ?: return VoiceIntent.Unknown
        if (best.second < minScore) return VoiceIntent.Unknown
        return best.first
    }

    private fun bestSignal(
        phrase: String,
        signals: List<CatalogSignal>,
    ): Pair<VoiceIntent, Int>? {
        var best: Pair<VoiceIntent.QuerySignal, Int>? = null
        val questionBoost = if (hasQuestionCue(phrase)) 25 else 0
        for (signal in signals) {
            val aliases = (signal.voiceAliasesRu + signal.label).map { TextNormalizer.normalize(it) }
            for (alias in aliases) {
                val score = scoreAlias(phrase, alias) ?: continue
                val total = score + questionBoost
                val candidate = VoiceIntent.QuerySignal(signal, alias, total)
                if (best == null || total > best.second) {
                    best = candidate to total
                }
            }
        }
        return best
    }

    private fun bestAction(
        phrase: String,
        actions: List<CatalogAction>,
    ): Pair<VoiceIntent, Int>? {
        val bestByAction = LinkedHashMap<String, ActionHit>()
        for (action in actions) {
            if (!isVoiceInvokable(action)) continue
            val labelAliases = listOfNotNull(action.label, action.actionType?.replace('_', ' '))
            val aliases = (action.voiceAliasesRu + labelAliases).map { TextNormalizer.normalize(it) }
            var bestHit: ActionHit? = null
            for (alias in aliases) {
                // «открой окна» must not win because the alias also starts with «открой».
                if (!CommandMatch.allowsInvokeAlias(action, phrase, alias)) continue
                val score = scoreAlias(phrase, alias) ?: continue
                if (bestHit == null || score > bestHit.score) {
                    bestHit = ActionHit(VoiceIntent.InvokeAction(action, alias, score), score)
                }
            }
            if (bestHit != null) {
                bestByAction[actionKey(action)] = bestHit
            }
        }
        if (bestByAction.isEmpty()) return null
        val ranked = bestByAction.values.sortedByDescending { it.score }
        windowChoice(phrase, ranked)?.let { return it }
        val top = ranked.first()
        return top.intent to top.score
    }

    /**
     * «открой заднее стекло» / «открой левое стекло» match two window commands
     * with almost the same score. Side words pick one glass; a tie asks.
     * One extra overlapping word is about 20 points, so the margin stays above that
     * and front/rear/left/right decide.
     */
    private fun windowChoice(phrase: String, ranked: List<ActionHit>): Pair<VoiceIntent, Int>? {
        val top = ranked.firstOrNull() ?: return null
        if (!isWindowCommand(top.intent.action)) return null
        val close = ranked.filter { hit ->
            isWindowCommand(hit.intent.action) && top.score - hit.score < WINDOW_SCORE_MARGIN
        }
        if (close.size < 2) return null
        val want = sidesOf(phrase)
        val matching = if (want.any()) {
            close.filter { want.coveredBy(actionSides(it.intent.action)) }
        } else {
            close
        }
        if (matching.size == 1) {
            val hit = matching.first()
            return hit.intent to hit.score
        }
        return VoiceIntent.Clarify(WINDOW_CLARIFY) to top.score
    }

    private fun isWindowCommand(action: CatalogAction): Boolean {
        if (action.type != "can_command" || action.write == null) return false
        val id = action.signalId?.lowercase().orEmpty()
        if (id.startsWith("window_")) return true
        val text = TextNormalizer.normalize(
            listOfNotNull(action.label).plus(action.voiceAliasesRu).joinToString(" "),
        )
        if (text.contains("обогрев") || text.contains("подогрев")) return false
        val glass = text.split(' ').any { it.startsWith("стекл") || it.startsWith("окн") }
        return glass && actionSides(action).any()
    }

    private fun actionSides(action: CatalogAction): Sides {
        val id = action.signalId?.lowercase().orEmpty()
        val text = buildString {
            append(action.label.orEmpty())
            append(' ')
            append(action.voiceAliasesRu.joinToString(" "))
        }
        val words = sidesOf(text)
        return Sides(
            front = words.front || id.contains("front"),
            rear = words.rear || id.contains("rear"),
            left = words.left || id.contains("left"),
            right = words.right || id.contains("right"),
        )
    }

    private fun sidesOf(raw: String): Sides {
        val tokens = TextNormalizer.normalize(raw).split(' ').filter { it.isNotEmpty() }
        fun has(prefix: String) = tokens.any { it.startsWith(prefix) }
        val driver = has("водител")
        val passenger = has("пассажир")
        return Sides(
            front = has("перед") || driver || passenger,
            rear = has("задн"),
            left = has("лев") || driver,
            right = has("прав") || passenger,
        )
    }

    private fun actionKey(action: CatalogAction): String =
        listOf(
            action.type,
            action.actionType.orEmpty(),
            action.bus.orEmpty(),
            action.propertyId?.toString().orEmpty(),
            action.signalId.orEmpty(),
        ).joinToString("|")

    private data class ActionHit(
        val intent: VoiceIntent.InvokeAction,
        val score: Int,
    )

    private data class Sides(
        val front: Boolean = false,
        val rear: Boolean = false,
        val left: Boolean = false,
        val right: Boolean = false,
    ) {
        fun any(): Boolean = front || rear || left || right

        fun coveredBy(action: Sides): Boolean =
            (!front || action.front) &&
                (!rear || action.rear) &&
                (!left || action.left) &&
                (!right || action.right)
    }

    private fun bestAutomation(
        phrase: String,
        automations: List<AutomationSummary>,
    ): Pair<VoiceIntent, Int>? {
        var best: Pair<VoiceIntent.RunAutomation, Int>? = null
        for (automation in automations) {
            if (!automation.enabled) continue
            val alias = TextNormalizer.normalize(automation.name)
            val score = scoreAlias(phrase, alias) ?: continue
            // Prefer phrases that look like a run command.
            val boost = if (hasRunCue(phrase)) 40 else 0
            val total = score + boost
            val candidate = VoiceIntent.RunAutomation(automation, alias, total)
            if (best == null || total > best.second) {
                best = candidate to total
            }
        }
        return best
    }

    private fun scoreAlias(phrase: String, alias: String): Int? {
        if (alias.length < minAliasLength) return null
        return when {
            phrase == alias -> 1000 + alias.length
            phrase.contains(alias) -> 100 + alias.length * 3
            alias.contains(phrase) && phrase.length >= minAliasLength -> 50 + phrase.length
            else -> tokenOverlapScore(phrase, alias)
        }
    }

    private fun tokenOverlapScore(phrase: String, alias: String): Int? {
        val phraseTokens = phrase.split(' ').filter { it.length >= 2 }.toSet()
        val aliasTokens = alias.split(' ').filter { it.length >= 2 }.toSet()
        if (phraseTokens.isEmpty() || aliasTokens.isEmpty()) return null
        val overlap = phraseTokens.intersect(aliasTokens)
        if (overlap.isEmpty()) return null
        if (overlap.size * 2 < aliasTokens.size) return null
        return overlap.sumOf { it.length } * 4
    }

    companion object {
        const val WINDOW_CLARIFY = "Уточните какое стекло"

        /** One extra 5-letter overlap is ~20. Stay above that and let side words decide. */
        private const val WINDOW_SCORE_MARGIN = 24

        /** Builtin that would start this app again. Never matched from a phrase. */
        const val START_VAD_VOICE = "start_vad_voice"

        /**
         * Builtins whose zero/false/empty defaults are the real command
         * (media transport, toggles, one-shot calls). Anything else needs a catalog
         * `write` schema so Voice does not send intValue=0 / boolValue=false.
         */
        val PARAM_FREE_BUILTINS: Set<String> = setOf(
            "open_menu",
            "finish_and_start_trip",
            "reset_motor_hours",
            "restart_tbox",
            "toggle_app_day_night_theme",
            "enable_head_unit_auto_theme",
            "toggle_mirror_adjust_mode",
            "toggle_hide_floating_panels",
            "toggle_floating_panels_enabled",
            "media_previous",
            "media_play_pause",
            "media_play",
            "media_next",
            "media_toggle_like",
            "cycle_mock_location_mode",
            "gnss_module_reboot",
            "wifi_disconnect",
            "wifi_modem_reboot",
            "cruise_pause",
            "cruise_full_off",
            "cruise_resume",
            "cruise_activate_at_current_speed",
            "answer_call",
            "hangup_call",
            "camd_recorder_sos",
            "dcl_toggle_smart_acc",
        )

        /**
         * Only actions Voice can invoke after slot resolution.
         * can_command and valued builtins need a catalog `write` schema.
         * Parametric builtins without `write` (volume of a channel, camd, smart ACC, …)
         * are not invokable — defaults would turn them off or write zero.
         */
        fun isVoiceInvokable(action: CatalogAction): Boolean =
            when (action.type) {
                "open_main_screen" -> true
                "can_command" -> action.write != null
                "builtin" -> isBuiltinVoiceInvokable(action.actionType, action.write != null)
                else -> false
            }

        fun isBuiltinVoiceInvokable(actionType: String?, hasWrite: Boolean): Boolean {
            val type = actionType?.takeIf { it.isNotBlank() } ?: return false
            if (type == START_VAD_VOICE) return false
            if (hasWrite) return true
            return type in PARAM_FREE_BUILTINS
        }

        fun hasQuestionCue(phrase: String): Boolean =
            QUESTION_CUES.any { phrase.contains(it) }

        fun hasRunCue(phrase: String): Boolean =
            RUN_CUES.any { phrase.contains(it) }

        private val QUESTION_CUES = listOf(
            "сколько",
            "какая",
            "какой",
            "какие",
            "какое",
            "есть ли",
        )

        private val RUN_CUES = listOf(
            "запусти",
            "запустить",
            "включи правило",
            "выполни",
            "выполнить",
            "запусти правило",
            "запусти сценарий",
            "включи сценарий",
            "запусти автоматизацию",
            // «включи <имя правила>» — частая форма; без правила матч уйдёт в signal/builtin.
            "включи ",
            "включить ",
        )
    }
}
