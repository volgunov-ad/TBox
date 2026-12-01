package vad.dashing.voice.llm

import vad.dashing.voice.api.ApiCatalog
import vad.dashing.voice.api.AutomationSummary
import vad.dashing.voice.api.CatalogAction
import vad.dashing.voice.api.CatalogWriteSchema
import vad.dashing.voice.nlu.AliasNluMatcher
import vad.dashing.voice.nlu.CommandMatch

/**
 * Compact RU catalog snapshot for the cloud agent system prompt.
 * Keeps token use small: id + label + a few aliases; only Voice-invokable actions.
 */
object CatalogPromptBuilder {
    private const val MAX_ALIASES = 3
    /** Full External API signal list is ~200; 120 dropped seats, media, and wifi. */
    private const val MAX_SIGNALS = 400
    private const val MAX_ACTIONS = 160
    private const val MAX_AUTOMATIONS = 40
    private const val MAX_OPTION_STATES = 12

    fun build(
        catalog: ApiCatalog,
        automations: List<AutomationSummary>,
    ): String {
        val signals = catalog.signals.take(MAX_SIGNALS).joinToString("\n") { signal ->
            val aliases = signal.voiceAliasesRu.take(MAX_ALIASES).joinToString(", ")
            buildString {
                append(signal.id)
                append('|')
                append(signal.label)
                if (aliases.isNotBlank()) {
                    append('|')
                    append(aliases)
                }
            }
        }
        val actions = catalog.actionTypes
            .filter { AliasNluMatcher.isVoiceInvokable(it) }
            .sortedWith(
                compareByDescending<CatalogAction> { it.type == "can_command" && it.write != null },
            )
            .take(MAX_ACTIONS)
            .joinToString("\n") { formatAction(it) }
        val rules = automations
            .filter { it.enabled }
            .take(MAX_AUTOMATIONS)
            .joinToString("\n") { auto ->
                "${auto.id}|${auto.name}"
            }
        return buildString {
            appendLine("signals (id|label|aliases):")
            appendLine(signals.ifBlank { "(none)" })
            appendLine(
                "actions (type|actionType|bus|propertyId|signalId|writeKind|label|aliases|optionStates|note):",
            )
            appendLine(
                "note on=feature_off: value on выключает функцию (esp_off, передний климат), а не включает её.",
            )
            appendLine(actions.ifBlank { "(none)" })
            appendLine("automations (id|name):")
            append(rules.ifBlank { "(none)" })
        }
    }

    private fun formatAction(action: CatalogAction): String {
        val aliases = action.voiceAliasesRu.take(MAX_ALIASES).joinToString(", ")
        return listOf(
            action.type,
            action.actionType.orEmpty(),
            action.bus.orEmpty(),
            action.propertyId?.toString().orEmpty(),
            action.signalId.orEmpty(),
            action.write?.kind.orEmpty(),
            action.label.orEmpty(),
            aliases,
            optionStates(action),
            invertedNote(action),
        ).joinToString("|")
    }

    private fun invertedNote(action: CatalogAction): String {
        val binary = action.write?.kind == CatalogWriteSchema.KIND_BINARY
        if (!binary || !CommandMatch.isInvertedOff(action)) return ""
        return "on=feature_off"
    }

    private fun optionStates(action: CatalogAction): String {
        val write = action.write ?: return ""
        if (write.kind != CatalogWriteSchema.KIND_OPTIONS || write.options.isEmpty()) return ""
        val shown = write.options.take(MAX_OPTION_STATES).joinToString(",") { it.state }
        return if (write.options.size > MAX_OPTION_STATES) "$shown,…" else shown
    }
}
