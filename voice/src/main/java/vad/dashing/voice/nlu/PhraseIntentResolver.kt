package vad.dashing.voice.nlu

import vad.dashing.voice.api.ApiCatalog
import vad.dashing.voice.api.AutomationSummary
import vad.dashing.voice.api.CatalogAction

/**
 * Local NLU order when the cloud is not preferred.
 *
 * Phrases with включи/выключи/открой/закрой, a level («на три»), or a named
 * drive mode ask the alias matcher first, and only when the alias object
 * (verbs stripped) overlaps the phrase.
 * A shared «открой» must not skip the classifier.
 * Two window commands within a small score margin ask which glass.
 * Otherwise the n-gram classifier returns a same-name signal query and the
 * alias matcher never runs (`localClassifierEnabled` defaults to on).
 */
internal object PhraseIntentResolver {
    data class Resolved(
        val intent: VoiceIntent,
        val source: String,
    )

    fun resolve(
        phrase: String,
        catalog: ApiCatalog,
        automations: List<AutomationSummary>,
        localEnabled: Boolean,
        classifier: LocalIntentClassifier,
        aliases: AliasNluMatcher,
    ): Resolved {
        if (!localEnabled) {
            return Resolved(aliases.match(phrase, catalog, automations), SOURCE_ALIAS)
        }
        val normalized = NgramLocalIntentClassifier.softNormalize(phrase)
        val direct = NgramLocalIntentClassifier.hasCommandCue(normalized) ||
            VoiceSlotParser.hasLevelCue(phrase) ||
            CommandMatch.hasNamedDriveMode(phrase)
        if (direct) {
            val aliasIntent = aliases.match(phrase, catalog, automations)
            if (aliasIntent is VoiceIntent.Clarify) {
                return Resolved(aliasIntent, SOURCE_ALIAS)
            }
            if (aliasIntent is VoiceIntent.InvokeAction &&
                preferAliasInvoke(aliasIntent.action, phrase, aliasIntent.matchedAlias)
            ) {
                return Resolved(aliasIntent, SOURCE_ALIAS)
            }
        }
        val local = classifier.classify(phrase, catalog, automations)
        if (local !is VoiceIntent.Unknown) {
            return Resolved(local, SOURCE_LOCAL)
        }
        return Resolved(aliases.match(phrase, catalog, automations), SOURCE_ALIAS)
    }

    /**
     * Confirm builtins without a write schema (restart) and dangerous actions
     * stay on the exact-alias path inside the classifier.
     * The matched alias must still name the same object as the phrase.
     */
    private fun preferAliasInvoke(
        action: CatalogAction,
        phrase: String,
        matchedAlias: String,
    ): Boolean {
        if (action.safety == "dangerous") return false
        if (action.safety == "confirm" && action.write == null) return false
        return CommandMatch.allowsInvokeAlias(action, phrase, matchedAlias)
    }

    const val SOURCE_ALIAS = "alias"
    const val SOURCE_LOCAL = "local"
}
