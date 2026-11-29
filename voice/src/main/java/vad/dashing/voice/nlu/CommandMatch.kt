package vad.dashing.voice.nlu

import vad.dashing.voice.api.CatalogAction

/**
 * Shared gates for «включи / открой …» so a command verb alone cannot select an actuator.
 *
 * Character cosine treats «открой окна» and «открой люк» as almost the same phrase, and
 * «включи стабилизацию» overlaps the parenthetical in «Отключение ESP (стабилизация)».
 * ESP-off and front-climate-off are inverted: value `on` disables the feature.
 * Loose confirm needs the off-word itself («отключение»), not only the feature name.
 * Spoken levels («три», «100») are not object nouns.
 */
internal object CommandMatch {
    const val INVERTED_ON_REFUSAL = "Не выключаю это командой «включи»"
    const val DRIVE_CLARIFY = "Уточните: режим движения?"

    fun hasCommandCue(phrase: String): Boolean {
        val normalized = TextNormalizer.normalize(phrase)
        if (normalized.isEmpty()) return false
        return normalized.split(' ').any { wordMatches(it, COMMAND_CUES) }
    }

    /** On → true, off → false, neither (including «включится») → null. */
    fun binaryOn(phrase: String): Boolean? {
        val normalized = TextNormalizer.normalize(phrase)
        if (normalized.isEmpty()) return null
        val words = normalized.split(' ')
        if (words.any { wordMatches(it, OFF_CUES) }) return false
        if (normalized.contains("запусти климат")) return true
        if (words.any { wordMatches(it, ON_CUES) }) return true
        return null
    }

    /** Open → true, close → false, neither → null. */
    fun pulseOpen(phrase: String): Boolean? {
        val normalized = TextNormalizer.normalize(phrase)
        if (normalized.isEmpty()) return null
        if (normalized.contains("опусти багажник")) return false
        if (normalized.contains("подними багажник")) return true
        val words = normalized.split(' ')
        if (words.any { wordMatches(it, CLOSE_CUES) }) return false
        if (words.any { wordMatches(it, OPEN_CUES) }) return true
        return null
    }

    fun isExact(phrase: String, alias: String): Boolean =
        TextNormalizer.normalize(phrase) == TextNormalizer.normalize(alias)

    /**
     * Loose invoke of an off-switch (ESP off: `on` means stability off) only when the
     * phrase names both the feature and the off-word. «включи стабилизацию» does not.
     */
    fun allowsInvokeAlias(action: CatalogAction, phrase: String, alias: String): Boolean {
        if (isExact(phrase, alias)) return true
        if (isInvertedOff(action) && !statesInvertedPolarity(action, phrase)) return false
        if (!aligns(phrase, alias)) return false
        if (rejectsDrivePhrase(action, phrase)) return false
        return true
    }

    /**
     * Catalog `on` disables the feature: ESP off, and front climate off
     * (`hvac_front_off`, label «Передний климат»).
     */
    fun isInvertedOff(action: CatalogAction): Boolean {
        val id = action.signalId?.lowercase().orEmpty()
        if (id == "esp_off" || id == "hvac_front_off" || id.endsWith("front_off")) return true
        val tokens = describedTokens(action)
        if (tokens.any { it.startsWith("отключен") }) return true
        val mentionsFeature = tokens.any { it == "esp" || it.startsWith("стабилизац") }
        val mentionsOff = tokens.any { it == "off" }
        return mentionsFeature && mentionsOff
    }

    /**
     * True when writing binary `on` would disable the feature the driver asked to turn on.
     * «выключи стабилизацию» may write `on` (that is the off-switch).
     * «включи отключение esp» may write `on`. «включи стабилизацию» may not.
     */
    fun blocksDisablingOn(action: CatalogAction, phrase: String, requestedOn: Boolean): Boolean {
        if (!requestedOn) return false
        if (action.type != "can_command") return false
        if (!isInvertedOff(action)) return false
        if (phrase.isNotBlank() && statesInvertedPolarity(action, phrase)) return false
        val featureOn = if (phrase.isBlank()) null else binaryOn(phrase)
        if (featureOn == false) return false
        return true
    }

    /** «спорт режим руля»: a drive-mode action must not keep a leftover object. */
    fun rejectsDrivePhrase(action: CatalogAction, phrase: String): Boolean {
        if (!isDriveMode(action)) return false
        val covered = describedTokens(action)
        if (covered.isEmpty()) return false
        return contentTokens(phrase).filter { isSpecific(it) }.any { token ->
            covered.none { sameStem(it, token) } && !isDriveModeWord(token)
        }
    }

    /** Mode names belong to the drive command; «руля» does not. */
    private fun isDriveModeWord(token: String): Boolean =
        token.startsWith("спорт") ||
            token.startsWith("эко") ||
            token.startsWith("эконом") ||
            token.startsWith("норма") ||
            token.startsWith("песок") ||
            token.startsWith("песчан") ||
            token.startsWith("гряз") ||
            token.startsWith("снег") ||
            token.startsWith("снеж") ||
            token.startsWith("драйв") ||
            token.startsWith("вожден") ||
            token.startsWith("движен") ||
            token.startsWith("езд") ||
            token == "sport" || token == "spt" || token == "eco" ||
            token == "nor" || token == "normal" ||
            token == "sand" || token == "mud" || token == "snow"

    fun isDriveMode(action: CatalogAction): Boolean {
        val id = action.signalId?.lowercase().orEmpty()
        if (id == "drive_mode" || id.startsWith("drive_mode")) return true
        val tokens = describedTokens(action)
        val drive = tokens.any {
            it.startsWith("драйв") || it.startsWith("вожден") ||
                it.startsWith("движен") || it.startsWith("езд")
        }
        val mode = tokens.any { it.startsWith("режим") || it == "mode" || it == "мод" }
        return drive && mode
    }

    /** «отключение esp» / «включи отключение стабилизации», not a bare «включи». */
    fun statesInvertedPolarity(action: CatalogAction, phrase: String): Boolean {
        val spoken = contentTokens(phrase)
        if (spoken.none { it.startsWith("отключен") }) return false
        val feature = describedTokens(action).filter { !it.startsWith("отключен") }
        if (feature.isEmpty()) return false
        return feature.any { token -> spoken.any { sameStem(it, token) } }
    }

    /**
     * Alias object tokens (command verbs removed) must substantially overlap the phrase.
     * A shared «открой» / «включи» is not enough, and one parenthetical word
     * («стабилизац») does not cover «отключение esp».
     */
    fun aligns(phrase: String, alias: String): Boolean {
        val spoken = contentTokens(phrase)
        val aliasTokens = contentTokens(alias)
        if (aliasTokens.isEmpty()) {
            return spoken.isEmpty() && isExact(phrase, alias)
        }
        if (spoken.isEmpty()) return false
        val matched = aliasTokens.filter { token -> spoken.any { sameStem(it, token) } }
        if (matched.isEmpty() || matched.size * 2 < aliasTokens.size) return false
        val aliasSpecific = aliasTokens.filter { isSpecific(it) }
        val spokenSpecific = spoken.filter { isSpecific(it) }
        if (aliasSpecific.isNotEmpty() && spokenSpecific.isNotEmpty()) {
            // «подогрев руля» vs «подогрев сиденья»: the shared word is not the object.
            // Extra words on only one side are fine («свет» vs «ближний свет»,
            // «подогрев сиденья водителя» vs «подогрев сиденья»).
            val unmatchedAlias = aliasSpecific.filter { token ->
                spokenSpecific.none { sameStem(it, token) }
            }
            val unmatchedSpoken = spokenSpecific.filter { token ->
                aliasSpecific.none { sameStem(it, token) }
            }
            if (unmatchedAlias.isNotEmpty() && unmatchedSpoken.isNotEmpty()) return false
        }
        return true
    }

    fun contentTokens(raw: String): List<String> =
        TextNormalizer.normalize(raw)
            .split(' ')
            .filter { token ->
                token.length >= 2 &&
                    token !in DROP &&
                    !isCommandVerb(token) &&
                    !VoiceSlotParser.isQuantityToken(token)
            }

    private fun describedTokens(action: CatalogAction): List<String> {
        val parts = ArrayList<String>()
        action.label?.let { parts.add(it) }
        parts.addAll(action.voiceAliasesRu)
        action.signalId?.let { parts.add(it.replace('_', ' ')) }
        return parts.flatMap { contentTokens(it) }.distinct()
    }

    private fun isCommandVerb(token: String): Boolean = wordMatches(token, VERB_STEMS)

    /**
     * Whole words only. «включится» / «выключится» end with «тся» and are not commands.
     * An extra 1..3 letters covers включить / откройте, not «отключение» (the noun).
     */
    private fun wordMatches(word: String, cues: List<String>): Boolean {
        if (word.isEmpty() || word.endsWith("тся") || word.endsWith("ться")) return false
        for (cue in cues) {
            if (word == cue) return true
            val extra = word.length - cue.length
            if (extra in 1..3 && word.startsWith(cue)) return true
        }
        return false
    }

    internal fun sameStem(left: String, right: String): Boolean {
        if (left == right) return true
        val shorter: String
        val longer: String
        if (left.length <= right.length) {
            shorter = left
            longer = right
        } else {
            shorter = right
            longer = left
        }
        if (shorter.length >= 4 &&
            longer.startsWith(shorter) &&
            longer.length - shorter.length <= 6
        ) {
            return true
        }
        if (shorter.length < 5) return false
        val prefix = commonPrefix(left, right)
        return prefix >= 5 && prefix * 4 >= shorter.length * 3
    }

    private fun commonPrefix(left: String, right: String): Int {
        val limit = minOf(left.length, right.length)
        var index = 0
        while (index < limit && left[index] == right[index]) index++
        return index
    }

    private fun isSpecific(token: String): Boolean =
        token.length >= 3 && !VoiceSlotParser.isQuantityToken(token) && !isGeneric(token)

    /** Shared across many actions; overlap on these alone must not select a target. */
    private fun isGeneric(token: String): Boolean =
        token.startsWith("режим") ||
            token.startsWith("состоян") ||
            token.startsWith("управлен") ||
            token.startsWith("систем")

    private val DROP = setOf(
        "на", "в", "во", "по", "с", "со", "к", "ко", "от", "из", "для", "при",
        "не", "до", "про", "о", "об", "обо", "и", "или", "а", "же", "то", "бы",
        "мне", "меня", "пожалуйста", "сейчас", "просто", "давай", "ну",
    )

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

    private val ON_CUES = listOf(
        "включи",
        "включить",
        "включил",
        "активируй",
    )

    private val OFF_CUES = listOf(
        "выключи",
        "выключить",
        "отключи",
        "отключить",
        "вырубил",
    )

    private val OPEN_CUES = listOf(
        "открой",
        "открыть",
    )

    private val CLOSE_CUES = listOf(
        "закрой",
        "закрыть",
    )

    private val VERB_STEMS = COMMAND_CUES + ON_CUES + OFF_CUES + OPEN_CUES + CLOSE_CUES
}
