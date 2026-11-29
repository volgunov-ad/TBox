package vad.dashing.voice.nlu

import vad.dashing.voice.api.ApiCatalog
import vad.dashing.voice.api.AutomationSummary
import vad.dashing.voice.api.CatalogAction
import vad.dashing.voice.api.CatalogWriteSchema
import kotlin.math.sqrt

/**
 * Offline «tiny classifier»: character n-gram cosine similarity against catalog
 * aliases + intent priors from RU cues. No native model — safe for A9/A10 HU RAM.
 *
 * A future ONNX/GGUF backend can implement [LocalIntentClassifier] the same way.
 */
class NgramLocalIntentClassifier(
    private val queryMinSimilarity: Double = 0.28,
    private val invokeMinSimilarity: Double = 0.50,
    private val minMargin: Double = 0.08,
    private val ngramSize: Int = 3,
) : LocalIntentClassifier {
    override fun classify(
        phrase: String,
        catalog: ApiCatalog,
        automations: List<AutomationSummary>,
    ): VoiceIntent {
        val rawNorm = TextNormalizer.normalize(phrase)
        val normalized = softNormalize(phrase)
        if (normalized.length < 3) return VoiceIntent.Unknown

        val phraseVec = ngramVector(normalized, ngramSize)
        val commandCue = hasCommandCue(normalized)
        val preferQuery = AliasNluMatcher.hasQuestionCue(normalized) || hasLooseQuestionCue(normalized)
        val preferRun = AliasNluMatcher.hasRunCue(normalized)
        val preferInvoke = hasActionCue(normalized) && !preferRun
        val candidates = ArrayList<Scored>()

        for (signal in catalog.signals) {
            val aliases = (signal.voiceAliasesRu + signal.label).map { softNormalize(it) }
            for (alias in aliases) {
                if (alias.length < 3) continue
                val sim = cosine(phraseVec, ngramVector(alias, ngramSize))
                if (sim < queryMinSimilarity) continue
                var score = sim
                if (preferQuery) score += 0.12
                if (preferRun || preferInvoke) score -= 0.05
                // «включи обогрев руля» must not be answered as a status query.
                if (commandCue) score -= COMMAND_QUERY_PENALTY
                if (score < queryMinSimilarity) continue
                candidates.add(
                    Scored(
                        VoiceIntent.QuerySignal(signal, alias, (score * 1000).toInt()),
                        score,
                        invoke = false,
                    ),
                )
            }
        }

        for (action in catalog.actionTypes) {
            if (!AliasNluMatcher.isVoiceInvokable(action)) continue
            // Monitor marks every can_command safety=confirm. An exact-alias gate then
            // lets a signal with the same name win, and Voice only speaks the status.
            // A write schema plus включи/выключи/открой/закрой is specific enough.
            val needsExact = (action.safety == "confirm" || action.safety == "dangerous") &&
                !allowsLooseConfirm(action, normalized)
            val labelAliases = listOfNotNull(action.label, action.actionType?.replace('_', ' '))
            val rawAliases = action.voiceAliasesRu + labelAliases
            for (aliasRaw in rawAliases) {
                val alias = softNormalize(aliasRaw)
                if (alias.length < 3) continue
                if (needsExact && !isExactAlias(rawNorm, aliasRaw)) continue
                val sim = cosine(phraseVec, ngramVector(alias, ngramSize))
                if (sim < invokeMinSimilarity) continue
                var score = sim
                if (preferInvoke) score += 0.14
                if (commandCue) score += COMMAND_INVOKE_BOOST
                if (preferQuery) score -= 0.06
                if (score < invokeMinSimilarity) continue
                candidates.add(
                    Scored(
                        VoiceIntent.InvokeAction(action, alias, (score * 1000).toInt()),
                        score,
                        invoke = true,
                    ),
                )
            }
        }

        for (automation in automations) {
            if (!automation.enabled) continue
            val alias = softNormalize(automation.name)
            if (alias.length < 3) continue
            val sim = cosine(phraseVec, ngramVector(alias, ngramSize))
            // Automations often have short names — also try phrase-contains-name.
            val containsBoost = if (normalized.contains(alias)) 0.2 else 0.0
            val combined = maxOf(sim, if (containsBoost > 0) 0.35 + containsBoost else 0.0)
            if (combined < queryMinSimilarity) continue
            var score = combined
            if (preferRun) score += 0.18
            if (preferQuery) score -= 0.08
            if (score < queryMinSimilarity) continue
            candidates.add(
                Scored(
                    VoiceIntent.RunAutomation(automation, alias, (score * 1000).toInt()),
                    score,
                    invoke = false,
                ),
            )
        }

        val ranked = candidates.sortedByDescending { it.score }
        val winner = ranked.firstOrNull() ?: return VoiceIntent.Unknown
        if (winner.invoke) {
            val runnerUp = ranked.firstOrNull { !sameTarget(it.intent, winner.intent) }
            if (runnerUp != null && winner.score - runnerUp.score < minMargin) {
                return VoiceIntent.Unknown
            }
        }
        return winner.intent
    }

    private fun isExactAlias(normalizedPhrase: String, alias: String): Boolean =
        normalizedPhrase == TextNormalizer.normalize(alias)

    /**
     * Confirm + write + an on/off/open/close cue may win on cosine.
     * Dangerous actions and confirm builtins without `write` (restart) stay exact-alias.
     */
    private fun allowsLooseConfirm(action: CatalogAction, phrase: String): Boolean {
        if (action.safety == "dangerous") return false
        val kind = action.write?.kind ?: return false
        if (!hasCommandCue(phrase)) return false
        return kind == CatalogWriteSchema.KIND_BINARY ||
            kind == CatalogWriteSchema.KIND_PULSE ||
            kind == CatalogWriteSchema.KIND_OPTIONS ||
            kind == CatalogWriteSchema.KIND_NUMBER
    }

    private fun sameTarget(left: VoiceIntent, right: VoiceIntent): Boolean =
        when {
            left is VoiceIntent.QuerySignal && right is VoiceIntent.QuerySignal ->
                left.signal.id == right.signal.id
            left is VoiceIntent.InvokeAction && right is VoiceIntent.InvokeAction ->
                left.action.type == right.action.type &&
                    left.action.actionType == right.action.actionType &&
                    left.action.propertyId == right.action.propertyId &&
                    left.action.signalId == right.action.signalId
            left is VoiceIntent.RunAutomation && right is VoiceIntent.RunAutomation ->
                left.automation.id == right.automation.id
            else -> false
        }

    private data class Scored(
        val intent: VoiceIntent,
        val score: Double,
        val invoke: Boolean,
    )

    companion object {
        private val STOP_WORDS = setOf(
            "скажи", "подскажи", "пожалуйста", "мне", "сейчас", "вообще",
            "просто", "давай", "ну", "а", "и", "то", "бы", "ли", "это",
            "там", "тут", "очень", "можно", "надо",
        )

        fun softNormalize(raw: String): String {
            val base = TextNormalizer.normalize(raw)
            if (base.isEmpty()) return ""
            return base.split(' ')
                .filter { it.length >= 2 && it !in STOP_WORDS }
                .joinToString(" ")
                .trim()
        }

        fun hasLooseQuestionCue(phrase: String): Boolean =
            phrase.contains("остал") ||
                phrase.contains("сколько") ||
                phrase.contains("каков") ||
                phrase.startsWith("что ") ||
                phrase.contains(" покажи")

        private const val COMMAND_QUERY_PENALTY = 0.18
        private const val COMMAND_INVOKE_BOOST = 0.22

        private val COMMAND_CUES = listOf(
            "включи",
            "выключи",
            "отключи",
            "открой",
            "открыть",
            "закрой",
            "закрыть",
            "активируй",
            "вырубил",
        )

        /**
         * включи / выключи / открой / закрой, including включить / откройте.
         * Whole words only, so «включится» is not a command.
         */
        fun hasCommandCue(phrase: String): Boolean {
            if (phrase.isEmpty()) return false
            for (word in phrase.split(' ')) {
                if (word.isEmpty() || word.endsWith("тся") || word.endsWith("ться")) continue
                for (cue in COMMAND_CUES) {
                    if (word == cue) return true
                    val extra = word.length - cue.length
                    if (word.startsWith(cue) && extra in 1..3) return true
                }
            }
            return false
        }

        fun hasActionCue(phrase: String): Boolean {
            val cues = listOf(
                "следующ", "предыдущ", "пауза", "стоп", "играй", "плей",
                "лайк", "дальше", "назад", "некст", "продолжи",
            )
            return cues.any { phrase.contains(it) }
        }

        fun ngramVector(text: String, n: Int = 3): Map<String, Double> {
            val compact = text.replace(" ", "")
            if (compact.length < n) {
                return if (compact.isEmpty()) emptyMap() else mapOf(compact to 1.0)
            }
            val counts = LinkedHashMap<String, Double>()
            for (i in 0..compact.length - n) {
                val gram = compact.substring(i, i + n)
                counts[gram] = (counts[gram] ?: 0.0) + 1.0
            }
            return counts
        }

        fun cosine(a: Map<String, Double>, b: Map<String, Double>): Double {
            if (a.isEmpty() || b.isEmpty()) return 0.0
            var dot = 0.0
            var normA = 0.0
            var normB = 0.0
            for ((k, va) in a) {
                normA += va * va
                val vb = b[k]
                if (vb != null) dot += va * vb
            }
            for (vb in b.values) {
                normB += vb * vb
            }
            if (normA == 0.0 || normB == 0.0) return 0.0
            return dot / (sqrt(normA) * sqrt(normB))
        }
    }
}
