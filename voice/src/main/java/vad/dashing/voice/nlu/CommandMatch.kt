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
    const val SEAT_HOLD = "Не меняю подогрев"
    const val NEGATION_HOLD = "Не меняю"

    fun hasCommandCue(phrase: String): Boolean {
        val normalized = TextNormalizer.normalize(phrase)
        if (normalized.isEmpty()) return false
        return normalized.split(' ').any { wordMatches(it, COMMAND_CUES) }
    }

    /**
     * What an inverted off-switch (`esp_off`, `hvac_front_off`) should write.
     * [On] writes catalog `on` (feature disabled). [Off] writes `off` (feature enabled).
     * [Refuse] is a plain «включи стабилизацию» — do not flip the off-switch.
     * [Absent] is no verb aimed at this feature.
     */
    enum class InvertedSwitch { On, Off, Refuse, Absent }

    /** On → true, off → false, neither (including «включится») → null. */
    fun binaryOn(phrase: String): Boolean? {
        if (isNegatedCommand(phrase) || isStatusInquiry(phrase)) return null
        val normalized = TextNormalizer.normalize(phrase)
        if (normalized.isEmpty()) return null
        val words = normalized.split(' ')
        if (words.any { wordMatches(it, OFF_CUES) }) return false
        if (normalized.contains("запусти климат")) return true
        if (words.any { wordMatches(it, ON_CUES) }) return true
        return null
    }

    /**
     * On/off aimed at this action's object. «выключи музыку» does not flip
     * стабилизацию in the same sentence. Null when no verb names the object.
     */
    fun directedBinary(action: CatalogAction, phrase: String): Boolean? {
        val feature = featureTokens(action)
        if (feature.isEmpty()) return null
        val hits = commandSpans(correctionTail(phrase)).filter { span ->
            feature.any { token -> span.tokens.any { sameStem(it, token) } }
        }
        if (hits.isEmpty()) return null
        return hits.last().on
    }

    fun invertedSwitch(action: CatalogAction, phrase: String): InvertedSwitch {
        if (!isInvertedOff(action)) return InvertedSwitch.Absent
        if (featureNegated(action, phrase)) return InvertedSwitch.Absent
        val feature = featureTokens(action)
        var decision: InvertedSwitch? = null
        val spans = commandSpans(correctionTail(phrase))
        for (span in spans) {
            val aboutOff = span.tokens.any { it.startsWith("отключен") }
            val aboutFeature = feature.any { token -> span.tokens.any { sameStem(it, token) } }
            if (!aboutOff && !aboutFeature) continue
            decision = when {
                aboutOff && !span.on -> InvertedSwitch.Off
                aboutOff && span.on -> InvertedSwitch.On
                !span.on -> InvertedSwitch.On
                else -> InvertedSwitch.Refuse
            }
        }
        // «стабилизацию выключи» is handled above. A bare «выключить» in a clarify
        // turn still means feature-off when this off-switch was selected.
        if (decision == null && spans.isNotEmpty() && spans.all { it.tokens.isEmpty() }) {
            return if (spans.last().on) InvertedSwitch.Refuse else InvertedSwitch.On
        }
        return decision ?: InvertedSwitch.Absent
    }

    /**
     * The feature word is present, but only under «не» / «не … а».
     * That must not authorize an esp_off write.
     */
    fun featureNegated(action: CatalogAction, phrase: String): Boolean {
        if (!isInvertedOff(action)) return false
        val feature = featureTokens(action)
        if (feature.isEmpty()) return false
        val normalized = correctionTail(TextNormalizer.normalize(phrase))
        val spans = commandSpans(normalized)
        val aimed = spans.any { span ->
            feature.any { token -> span.tokens.any { sameStem(it, token) } }
        }
        if (aimed) return false
        val spoken = normalized.split(' ').filter { it.isNotEmpty() }
        val mentioned = feature.any { token -> spoken.any { sameStem(it, token) } }
        if (!mentioned) return false
        return spoken.any { it == "не" }
    }

    /**
     * The command itself is refused: «не включай», «не хочу», «не стоит включать»,
     * «не ставь», «не делай», including when the verb is not the next word.
     * «включи не подогрев а руля» is a contrast, not a refusal of the whole phrase.
     */
    fun isNegatedCommand(phrase: String): Boolean {
        if (seatObjectNegated(phrase)) return false
        val words = TextNormalizer.normalize(phrase).split(' ').filter { it.isNotEmpty() }
        for (index in words.indices) {
            if (words[index] != "не" && words[index] != "ни") continue
            if (index == words.lastIndex) return true
            var look = index + 1
            var steps = 0
            while (look < words.size && steps < 4) {
                val next = words[look]
                if (next in NEGATION_GLUE) {
                    look++
                    steps++
                    continue
                }
                if (isNegationTarget(next)) return true
                break
            }
        }
        return false
    }

    /**
     * «включи не подогрев сиденья а руля»: the seat/heat object is under «не … а».
     * The contrast target stays a command. Wheel heat under «не» is not a seat.
     */
    internal fun seatObjectNegated(phrase: String): Boolean {
        val negated = contrastNegatedTokens(phrase)
        if (negated.isEmpty()) return false
        val seat = negated.any {
            it.startsWith("сиден") || it.startsWith("кресл") || sideFamily(it) != null
        }
        if (seat) return true
        if (negated.any { it.startsWith("рул") }) return false
        return negated.any {
            isHeatWord(it) || it.startsWith("вентиляц") || it.startsWith("вентил")
        }
    }

    /**
     * «включи обогрев» / «выключи обогрев» names no seat, glass, or wheel.
     * It must not fall through to the driver seat.
     */
    internal fun isBareCabinHeat(phrase: String): Boolean {
        if (binaryOn(phrase) == null) return false
        if (isStatusInquiry(phrase)) return false
        if (SeatGate.mentionsSeat(phrase)) return false
        if (VoiceSlotParser.hasLevelCue(phrase)) return false
        val tokens = contentTokens(phrase)
        return tokens.isNotEmpty() && tokens.all { isHeatWord(it) }
    }

    /**
     * Tokens under a contrastive negation:
     * «не X а Y», trailing «а не X» / «но не X» / «и не X», and «без X».
     */
    internal fun contrastNegatedTokens(phrase: String): Set<String> = contrastParts(phrase).negated

    /**
     * The tool action has to name the positive side of a contrast.
     * «выключи не подогрев сиденья а музыку» does not turn the wheel.
     * «включи подогрев руля а не сиденья» does not write a seat.
     */
    internal fun contrastRejects(action: CatalogAction, phrase: String): Boolean {
        val parts = contrastParts(phrase)
        if (parts.negated.isEmpty() && parts.positive.isEmpty()) return false
        val described = describedTokens(action)
        val posHead = contrastHead(parts.positive)
        val negHead = contrastHead(parts.negated)
        val describedHead = contrastHead(described)
        val hitsPos = if (posHead.isNotEmpty()) {
            overlaps(posHead, describedHead.ifEmpty { described })
        } else if (parts.positive.isNotEmpty()) {
            overlaps(parts.positive, described)
        } else {
            false
        }
        val hitsNeg = if (negHead.isNotEmpty()) {
            overlaps(negHead, describedHead.ifEmpty { described })
        } else {
            false
        }
        if (hitsNeg && !hitsPos) return true
        return (posHead.isNotEmpty() || parts.positive.isNotEmpty()) && !hitsPos
    }

    /**
     * A seat tool for a phrase that names a different object («включи музыку»).
     * Heat-only, a side, or a seat word still belongs to the seat path.
     */
    internal fun rejectsSeatTarget(phrase: String): Boolean {
        if (SeatGate.mentionsSeat(phrase)) return false
        if (SeatGate.sidesOf(phrase).any() || SeatGate.wantsAllSeats(phrase)) return false
        if (VoiceSlotParser.parse(phrase) is VoiceSlotParser.Slot.Relative) return false
        val tokens = contentTokens(phrase)
        if (tokens.isEmpty()) return false
        if (tokens.any { isSeatNoun(it) }) return false
        // «вентиляцию на два» and bare heat stay on the seat row the planner already chose.
        return !tokens.all { isHeatWord(it) || isVentToken(it) }
    }

    private fun isSeatNoun(token: String): Boolean =
        token.startsWith("сиден") || token.startsWith("кресл")

    private fun isVentToken(token: String): Boolean =
        token.startsWith("вентиляц") || token.startsWith("вентил") ||
            token.startsWith("охлаж") || token == "vent"

    /** «авто» is not «автотема». The theme builtin needs the theme word itself. */
    fun mentionsTheme(phrase: String): Boolean =
        TextNormalizer.normalize(phrase).split(' ').any { token ->
            token.startsWith("автотем") || token.startsWith("тема")
        }

    /**
     * The latest answer cancels the command: «нет», «отмена».
     * «нет, включи …» is a correction and stays a command.
     */
    fun isUserCancel(phrase: String): Boolean {
        val words = TextNormalizer.normalize(phrase).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        val marker = words.indexOfLast { isCancelWord(it) }
        if (marker < 0) return false
        val after = words.subList(marker + 1, words.size)
        if (after.any { isImperativeCue(it) }) return false
        return after.all { it in CANCEL_TAIL || it in NEGATION_GLUE || it in DROP }
    }

    /**
     * Question or a state report («работает», «выключен», «кто включил»), not an imperative.
     * «выключи» stays a command. «включи … почему жарко» keeps the command:
     * a reason word does not cancel an imperative. «зачем включил» stays a question.
     */
    fun isStatusInquiry(phrase: String): Boolean {
        val normalized = TextNormalizer.normalize(phrase)
        if (normalized.isEmpty()) return false
        val words = normalized.split(' ').filter { it.isNotEmpty() }
        if (words.any { it == "кто" || it == "кого" || it == "кому" || it == "кем" }) return true
        if ("ли" in words) return true
        if (hasAskingCue(normalized)) return true
        val imperative = words.any { isImperativeCue(it) }
        if (!imperative && hasReasonCue(normalized)) return true
        if (imperative) return false
        if (words.any { it == "работает" || it == "работают" || it == "работал" || it == "работала" }) {
            return true
        }
        return words.any { it.startsWith("включен") || it.startsWith("выключен") }
    }

    /**
     * Seat heat must not be written: a question, a negation, a contrast that
     * names the seat under «не … а», or a bare noun with or without a side.
     * «подогрев сиденья пассажира» is a query. A level or «включи» may write.
     */
    fun blocksSeatWrite(phrase: String): Boolean {
        if (!SeatGate.mentionsSeat(phrase)) return false
        if (isStatusInquiry(phrase) || isNegatedCommand(phrase) || seatObjectNegated(phrase)) return true
        if (hasCommandCue(phrase) || VoiceSlotParser.hasLevelCue(phrase)) return false
        return true
    }

    /** «приоткрой» is a crack, not a full open. */
    fun isCrackOpen(phrase: String): Boolean {
        val words = TextNormalizer.normalize(phrase).split(' ').filter { it.isNotEmpty() }
        return words.any { it.startsWith("приоткры") || it.startsWith("приоткро") }
    }

    /** Left / right / rear / front / passenger / driver, ignoring case endings. */
    internal fun sideFamily(token: String): String? = when {
        token.startsWith("лев") || token == "слева" -> "left"
        token == "справа" || (token.startsWith("прав") && !token.startsWith("прави")) -> "right"
        token.startsWith("задн") || token == "сзади" -> "rear"
        token.startsWith("передн") || token == "спереди" -> "front"
        token.startsWith("пассажир") -> "passenger"
        token.startsWith("водител") -> "driver"
        else -> null
    }

    /** Спорт / эко / снег, not the bare «режим движения». Questions stay queries. */
    fun hasNamedDriveMode(phrase: String): Boolean {
        val normalized = TextNormalizer.normalize(phrase)
        if (normalized.isEmpty() || AliasNluMatcher.hasQuestionCue(normalized)) return false
        return normalized.split(' ').any { isSpokenDriveMode(it) }
    }

    fun isSpokenDriveMode(token: String): Boolean =
        token.startsWith("спорт") ||
            token == "эко" || token.startsWith("эконом") ||
            token.startsWith("снег") || token.startsWith("снеж") ||
            token.startsWith("песок") || token.startsWith("песчан") ||
            token.startsWith("гряз") ||
            token == "норма" || token.startsWith("нормальн") ||
            token == "sport" || token == "spt" || token == "eco" ||
            token == "snow" || token == "sand" || token == "mud" || token == "nor"

    /** «окно» / «окна» / «стекло» / «стекла», not «стеклоочиститель». */
    fun isGlassWord(token: String): Boolean = when {
        token == "окон" || token.startsWith("окн") -> token.length <= 6
        token.startsWith("стекл") -> token.length <= 8
        else -> false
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
        if (isUserCancel(phrase) || isStatusInquiry(phrase) || isNegatedCommand(phrase)) return false
        if (featureNegated(action, phrase)) return false
        if (isExact(phrase, alias)) return !blocksSeatWrite(phrase)
        if (isInvertedOff(action)) {
            val gate = invertedSwitch(action, phrase)
            if (gate != InvertedSwitch.On && !statesInvertedPolarity(action, phrase)) return false
        }
        if (!verbsAgree(phrase, alias)) return false
        if (!aligns(phrase, alias)) return false
        if (rejectsDrivePhrase(action, phrase)) return false
        if (blocksSeatWrite(phrase) && SeatGate.isSeat(action)) return false
        return true
    }

    /**
     * «выключи музыку» must not take the alias «включи музыку».
     * An alias without its own on/off verb («обогрев руля», «останови» is a verb) stays open.
     */
    fun verbsAgree(phrase: String, alias: String): Boolean {
        val aliasVerb = aliasVerb(alias) ?: return true
        val phraseVerb = verbToward(phrase, contentTokens(alias)) ?: return true
        return phraseVerb == aliasVerb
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
        // Only an explicit disable of the feature (or «включи отключение») may write `on`.
        // A «выключи» aimed at another object, or «выключи отключение», must not.
        return invertedSwitch(action, phrase) != InvertedSwitch.On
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
        val negated = contrastNegatedTokens(phrase)
        val spoken = contentTokens(phrase).filter { it !in negated }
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
            // Extra words on the phrase are fine («ближний свет» vs «свет»).
            // Extra words on the alias are fine when they are a side («водителя»)
            // or a heat word («обогрев» on «руля»). A mode word is not
            // («автоматическая вентиляция» vs «вентиляция»).
            val unmatchedAlias = aliasSpecific.filter { token ->
                spokenSpecific.none { sameStem(it, token) }
            }
            val unmatchedSpoken = spokenSpecific.filter { token ->
                aliasSpecific.none { sameStem(it, token) }
            }
            if (unmatchedAlias.isNotEmpty() && unmatchedSpoken.isNotEmpty()) return false
            // «вентиляция» must not become «автоматическая вентиляция», and
            // «обогрев» must not become «обогрев сиденья». A side word
            // («водителя») or a heat word on the alias («обогрев руля» for «руля»)
            // still matches. «климата» still matches «автоматический режим».
            // «автоматическая» does not match bare «вентиляция».
            if (unmatchedAlias.isNotEmpty() && unmatchedSpoken.isEmpty()) {
                val onlyQualifier = unmatchedAlias.all { token ->
                    sideFamily(token) != null ||
                        isHeatWord(token) ||
                        token.startsWith("отключен") ||
                        token.startsWith("климат")
                }
                if (!onlyQualifier) return false
                // «вентиляция» is not «вентиляция водителя».
                // A side on the alias still matches a seat noun («сиденья» + «водителя»)
                // or a glass phrase that already named a side («заднее стекло» + «левое»).
                if (unmatchedAlias.any { sideFamily(it) != null }) {
                    val phraseSeat = spoken.any { it.startsWith("сиден") || it.startsWith("кресл") }
                    val phraseGlassSide = spoken.any { isGlassWord(it) } &&
                        spoken.any { sideFamily(it) != null }
                    if (!phraseSeat && !phraseGlassSide) return false
                }
            }
        }
        // «подогрев сиденья» must not swallow «левого» / «пассажира» / «справа».
        // Extra words on the alias («водителя») still match a bare phrase.
        val spokenSides = spoken.mapNotNull { sideFamily(it) }.toSet()
        val aliasSides = aliasTokens.mapNotNull { sideFamily(it) }.toSet()
        if ((spokenSides - aliasSides).isNotEmpty()) return false
        return true
    }

    fun contentTokens(raw: String): List<String> =
        TextNormalizer.normalize(raw)
            .split(' ')
            .filter { token ->
                token.length >= 2 &&
                    token !in DROP &&
                    !isCommandVerb(token) &&
                    !isRequestFiller(token) &&
                    !VoiceSlotParser.isQuantityToken(token)
            }

    private fun describedTokens(action: CatalogAction): List<String> {
        val parts = ArrayList<String>()
        action.label?.let { parts.add(it) }
        parts.addAll(action.voiceAliasesRu)
        action.signalId?.let { parts.add(it.replace('_', ' ')) }
        return parts.flatMap { contentTokens(it) }.distinct()
    }

    /** Object words of the action, without the off-switch noun «отключение». */
    private fun featureTokens(action: CatalogAction): List<String> =
        describedTokens(action).filter { token ->
            token.length >= 3 &&
                !token.startsWith("отключен") &&
                token != "off" &&
                token != "on" &&
                !isGeneric(token)
        }

    private data class Span(val on: Boolean, val tokens: List<String>)

    /**
     * «нет, включи …» drops the verb from the previous clarify turn
     * («выключи» → «Что выключить?» → «нет, включи стабилизацию»).
     */
    private fun correctionTail(phrase: String): String {
        val tokens = TextNormalizer.normalize(phrase).split(' ').filter { it.isNotEmpty() }
        var cut = 0
        for (index in tokens.indices) {
            if (tokens[index] != "нет" && tokens[index] != "неа") continue
            val rest = tokens.subList(index + 1, tokens.size)
            if (rest.any { verbPolarity(it) != null || isCommandVerb(it) }) {
                cut = index + 1
            }
        }
        return tokens.drop(cut).joinToString(" ")
    }

    private fun commandSpans(phrase: String): List<Span> {
        val tokens = phrase.split(' ').filter { it.isNotEmpty() }
        val spans = ArrayList<Span>()
        var index = 0
        val leading = ArrayList<String>()
        var leadingNegated = false
        while (index < tokens.size) {
            val token = tokens[index]
            if (token in CONJUNCTIONS) {
                if (token == "а" && leadingNegated) {
                    leading.clear()
                    leadingNegated = false
                }
                index++
                continue
            }
            if (token == "не") {
                val next = tokens.getOrNull(index + 1)
                if (next != null && verbPolarity(next) != null) {
                    // «не выключай стабилизацию» — the verb does not apply.
                    index += 2
                    while (index < tokens.size &&
                        verbPolarity(tokens[index]) == null &&
                        tokens[index] !in CONJUNCTIONS
                    ) {
                        index++
                    }
                    leading.clear()
                    leadingNegated = false
                    continue
                }
                leadingNegated = true
                index++
                continue
            }
            val polarity = verbPolarity(token)
            if (polarity == null) {
                if (keepObjectToken(token)) leading.add(token)
                index++
                continue
            }
            index++
            val obj = ArrayList<String>()
            if (leading.isNotEmpty() && !leadingNegated) obj.addAll(leading)
            leading.clear()
            leadingNegated = false
            var objectNegated = false
            while (index < tokens.size &&
                verbPolarity(tokens[index]) == null &&
                tokens[index] !in CONJUNCTIONS
            ) {
                val current = tokens[index]
                if (current == "не") {
                    objectNegated = true
                    index++
                    continue
                }
                if (keepObjectToken(current)) obj.add(current)
                index++
            }
            if (objectNegated) {
                // «выключи не стабилизацию а музыку» — the verb applies to the contrast.
                if (tokens.getOrNull(index) == "а") {
                    index++
                    val contrast = ArrayList<String>()
                    while (index < tokens.size &&
                        verbPolarity(tokens[index]) == null &&
                        tokens[index] !in CONJUNCTIONS
                    ) {
                        if (keepObjectToken(tokens[index])) contrast.add(tokens[index])
                        index++
                    }
                    if (contrast.isNotEmpty()) spans.add(Span(polarity, contrast))
                }
                continue
            }
            spans.add(Span(polarity, obj))
        }
        return spans
    }

    private fun keepObjectToken(token: String): Boolean =
        token !in DROP &&
            token != "не" &&
            !VoiceSlotParser.isQuantityToken(token) &&
            !isRequestFiller(token)

    private fun verbPolarity(token: String): Boolean? {
        if (wordMatches(token, OFF_CUES)) return false
        if (wordMatches(token, ON_CUES)) return true
        return null
    }

    private fun aliasVerb(alias: String): Boolean? {
        val verbs = TextNormalizer.normalize(alias)
            .split(' ')
            .filter { it.isNotEmpty() }
            .mapNotNull { verbPolarity(it) }
            .distinct()
        if (verbs.size != 1) return null
        return verbs.first()
    }

    private fun verbToward(phrase: String, aliasTokens: List<String>): Boolean? {
        if (aliasTokens.isEmpty()) return null
        val hits = commandSpans(correctionTail(phrase)).filter { span ->
            aliasTokens.any { token -> span.tokens.any { sameStem(it, token) } }
        }
        if (hits.isEmpty()) return null
        return hits.last().on
    }

    private fun isCommandVerb(token: String): Boolean = wordMatches(token, VERB_STEMS)

    private fun isRequestFiller(token: String): Boolean = token in REQUEST_FILLERS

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
        if (isGlassWord(left) && isGlassWord(right)) return true
        if (left.startsWith("сиден") && right.startsWith("сиден")) return true
        if (isHeatWord(left) && isHeatWord(right)) return true
        val leftSide = sideFamily(left)
        val rightSide = sideFamily(right)
        if (leftSide != null || rightSide != null) return leftSide != null && leftSide == rightSide
        val shorter: String
        val longer: String
        if (left.length <= right.length) {
            shorter = left
            longer = right
        } else {
            shorter = right
            longer = left
        }
        // Inflection adds 1..3 letters. «авто» is not «автотема».
        if (shorter.length >= 4 &&
            longer.startsWith(shorter) &&
            longer.length - shorter.length <= 3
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

    internal fun isHeatWord(token: String): Boolean =
        token.startsWith("подогрев") || token.startsWith("обогрев") || token.startsWith("нагрев")

    private fun isNegationTarget(token: String): Boolean {
        if (verbPolarity(token) != null || isCommandVerb(token)) return true
        if (token.startsWith("хоч") || token.startsWith("нуж") || token.startsWith("надо")) return true
        if (token == "стоит" || token.startsWith("стоил")) return true
        if (token.startsWith("став") || token.startsWith("дела") || token.startsWith("сдела")) return true
        if (token.startsWith("буд")) return true
        if (token.startsWith("вздум")) return true
        if (token.startsWith("трог") || token.startsWith("трон")) return true
        return false
    }

    private fun isCancelWord(token: String): Boolean =
        token == "нет" || token == "неа" || token == "отмена" ||
            token.startsWith("отмен") || token == "отставь" || token.startsWith("отстав")

    /** Imperative «включи» / «выключи», not the past «включил». */
    private fun isPastTense(token: String): Boolean {
        if (token.endsWith("тся") || token.endsWith("ться")) return false
        if (token.endsWith("ла") || token.endsWith("ли") || token.endsWith("ло")) return true
        return token.endsWith("л") && token.length >= 5
    }

    private fun isImperativeCue(token: String): Boolean {
        if (isPastTense(token)) return false
        return isCommandVerb(token) || verbPolarity(token) != null
    }

    private fun hasAskingCue(phrase: String): Boolean =
        ASKING_CUES.any { phrase.contains(it) }

    private fun hasReasonCue(phrase: String): Boolean =
        REASON_CUES.any { phrase.contains(it) }

    private data class ContrastParts(val negated: Set<String>, val positive: Set<String>)

    private data class ObjectScan(val tokens: List<String>, val next: Int, val foundA: Boolean)

    private fun contrastParts(phrase: String): ContrastParts {
        val tokens = TextNormalizer.normalize(phrase).split(' ').filter { it.isNotEmpty() }
        val negated = LinkedHashSet<String>()
        val positive = LinkedHashSet<String>()
        var sawContrast = false
        var index = 0
        while (index < tokens.size) {
            val token = tokens[index]
            if (token == "без") {
                val obj = readObject(tokens, index + 1, stopAtA = false)
                if (obj.tokens.isNotEmpty()) {
                    negated.addAll(obj.tokens)
                    sawContrast = true
                    index = obj.next
                } else {
                    index++
                }
                continue
            }
            if (token == "не" && trailingNegation(tokens, index)) {
                val obj = readObject(tokens, index + 1, stopAtA = false)
                if (obj.tokens.isNotEmpty()) {
                    negated.addAll(obj.tokens)
                    sawContrast = true
                    index = obj.next
                } else {
                    index++
                }
                continue
            }
            if (token == "не") {
                val obj = readObject(tokens, index + 1, stopAtA = true)
                if (obj.foundA && obj.tokens.isNotEmpty()) {
                    negated.addAll(obj.tokens)
                    val pos = readObject(tokens, obj.next, stopAtA = false)
                    positive.addAll(pos.tokens)
                    sawContrast = true
                    index = pos.next
                    continue
                }
            }
            index++
        }
        if (sawContrast && positive.isEmpty()) {
            for (token in tokens) {
                if (token in negated || token == "без" || token in CONJUNCTIONS) continue
                if (!keepObjectToken(token)) continue
                if (isCommandVerb(token) || verbPolarity(token) != null || isNegationTarget(token)) continue
                positive.add(token)
            }
        }
        return ContrastParts(negated, positive)
    }

    private fun readObject(tokens: List<String>, from: Int, stopAtA: Boolean): ObjectScan {
        val obj = ArrayList<String>()
        var cursor = from
        while (cursor < tokens.size) {
            val token = tokens[cursor]
            if (stopAtA && token == "а") {
                return ObjectScan(obj, cursor + 1, foundA = true)
            }
            if (token in CONJUNCTIONS || token == "не" || token == "без") break
            if (verbPolarity(token) != null) break
            if (isNegationTarget(token)) {
                cursor++
                continue
            }
            if (keepObjectToken(token)) obj.add(token)
            cursor++
        }
        return ObjectScan(obj, cursor, foundA = false)
    }

    private fun trailingNegation(tokens: List<String>, neIndex: Int): Boolean {
        var back = neIndex - 1
        while (back >= 0 && tokens[back] in NEGATION_GLUE) back--
        // «а» and «и» are dropped as filler elsewhere; here they mark «а не X».
        return back >= 0 && (tokens[back] == "а" || tokens[back] == "но" || tokens[back] == "и")
    }

    private fun contrastHead(tokens: Collection<String>): List<String> =
        tokens.filter { token ->
            token.length >= 3 &&
                !isHeatWord(token) &&
                !isGeneric(token) &&
                !isNegationTarget(token)
        }

    private fun overlaps(left: Collection<String>, right: Collection<String>): Boolean =
        left.any { token -> right.any { sameStem(it, token) } }

    private val ASKING_CUES = listOf(
        "сколько",
        "какая",
        "какой",
        "какие",
        "какое",
        "каков",
        "есть ли",
    )

    private val REASON_CUES = listOf(
        "зачем",
        "почему",
        "отчего",
    )

    private val CANCEL_TAIL = setOf(
        "нет",
        "неа",
        "отмена",
        "отменить",
        "отмени",
        "отставь",
    )

    private val NEGATION_GLUE = setOf(
        "очень",
        "так",
        "уж",
        "уже",
        "просто",
        "сейчас",
        "мне",
        "вообще",
    )

    private fun isSpecific(token: String): Boolean =
        token.length >= 3 && !VoiceSlotParser.isQuantityToken(token) && !isGeneric(token)

    /** Shared across many actions; overlap on these alone must not select a target. */
    private fun isGeneric(token: String): Boolean =
        token.startsWith("режим") ||
            token.startsWith("состоян") ||
            token.startsWith("управлен") ||
            token.startsWith("систем")

    private val CONJUNCTIONS = setOf("и", "а", "но", "потом", "затем", "либо")

    private val REQUEST_FILLERS = setOf(
        "хочу",
        "хотел",
        "хотела",
        "хотим",
    )

    private val DROP = setOf(
        "на", "в", "во", "по", "с", "со", "к", "ко", "от", "из", "для", "при",
        "не", "до", "про", "о", "об", "обо", "и", "или", "а", "же", "то", "бы",
        "мне", "меня", "пожалуйста", "сейчас", "просто", "давай", "ну",
    )

    private val COMMAND_CUES = listOf(
        "включи",
        "включай",
        "выключи",
        "выключай",
        "отключи",
        "отключай",
        "открой",
        "открыть",
        "приоткрой",
        "приоткрыть",
        "закрой",
        "закрыть",
        "активируй",
        "вырубил",
        "поставь",
        "поставить",
        "сделай",
        "сделать",
        "переключи",
        "переключить",
        "смени",
        "сменить",
        "поменяй",
        "поменять",
    )

    private val ON_CUES = listOf(
        "включи",
        "включай",
        "включить",
        "включать",
        "включил",
        "активируй",
    )

    private val OFF_CUES = listOf(
        "выключи",
        "выключай",
        "выключить",
        "выключать",
        "отключи",
        "отключай",
        "отключить",
        "отключать",
        "вырубил",
        "останови",
    )

    private val OPEN_CUES = listOf(
        "открой",
        "открыть",
        "приоткрой",
        "приоткрыть",
    )

    private val CLOSE_CUES = listOf(
        "закрой",
        "закрыть",
    )

    private val VERB_STEMS = COMMAND_CUES + ON_CUES + OFF_CUES + OPEN_CUES + CLOSE_CUES
}
