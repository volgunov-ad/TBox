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
        val actionHit = bestAction(normalized, catalog.actionTypes)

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
        var best: Pair<VoiceIntent.InvokeAction, Int>? = null
        for (action in actions) {
            if (!isVoiceInvokable(action)) continue
            val labelAliases = listOfNotNull(action.label, action.actionType?.replace('_', ' '))
            val aliases = (action.voiceAliasesRu + labelAliases).map { TextNormalizer.normalize(it) }
            for (alias in aliases) {
                // «открой окна» must not win because the alias also starts with «открой».
                if (!CommandMatch.allowsInvokeAlias(action, phrase, alias)) continue
                val score = scoreAlias(phrase, alias) ?: continue
                val candidate = VoiceIntent.InvokeAction(action, alias, score)
                if (best == null || score > best.second) {
                    best = candidate to score
                }
            }
        }
        return best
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
