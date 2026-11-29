package vad.dashing.voice.nlu

import vad.dashing.voice.api.ApiCatalog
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
    const val HEAT_CLARIFY = "Уточните: сиденье или руль?"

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

    /**
     * On → true, off → false, neither (including «включится» and past «включил») → null.
     * «зачем включать …, выключи» / «выключи его» takes the later command.
     * Two cues without a reason word stay on the older off-first scan.
     * That scan is global. A later clause with its own object
     * («выключи ночную тему, включи люк») keeps that clause's verb via
     * [finitePolarityToward], whether or not a reason word is present.
     */
    fun binaryOn(phrase: String): Boolean? {
        if (isNegatedCommand(phrase) || isStatusInquiry(phrase)) return null
        val normalized = TextNormalizer.normalize(phrase)
        if (normalized.isEmpty()) return null
        val words = normalized.split(' ').filter { it.isNotEmpty() }
        var first: Boolean? = null
        var last: Boolean? = null
        for (word in words) {
            val cue = when {
                isLiveCue(word, OFF_CUES) -> false
                isLiveCue(word, ON_CUES) -> true
                else -> null
            } ?: continue
            if (first == null) first = cue
            last = cue
        }
        if (first != null && last != null && first != last && reasonIndex(words) >= 0) {
            return last
        }
        if (words.any { isLiveCue(it, OFF_CUES) }) return false
        if (normalized.contains("запусти климат")) return true
        if (words.any { isLiveCue(it, ON_CUES) }) return true
        return null
    }

    /**
     * On/off aimed at this action's object. «выключи музыку» does not flip
     * стабилизацию in the same sentence. Null when no verb names the object.
     * «зачем включать …, выключи» binds the trailing bare imperative to that
     * device, the same way «выключи его» does.
     */
    fun directedBinary(action: CatalogAction, phrase: String): Boolean? {
        // A question («когда включать») or a negation must not become ON via the infinitive.
        if (isNegatedCommand(phrase) || isStatusInquiry(phrase) || isUserCancel(phrase)) return null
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
     * «вентиляцию сиденья, а не подогрев» keeps the seat and only drops the mode.
     */
    internal fun seatObjectNegated(phrase: String): Boolean {
        val parts = contrastParts(phrase)
        val negated = parts.negated
        if (negated.isEmpty()) return false
        val seat = negated.any {
            isSeatNoun(it) || sideFamily(it) != null
        }
        if (seat) return true
        if (negated.any { isWheelWord(it) }) return false
        val mode = negated.any { isHeatWord(it) || isSeatVentWord(it) }
        if (!mode) return false
        if (parts.positive.any { isSeatNoun(it) || isSeatVentWord(it) }) return false
        return true
    }

    /**
     * The kept side of a contrast is the steering wheel («включи руль а не сиденье»).
     * The heat word may be absent; «руль» and «руля» are the same stem.
     */
    internal fun positiveWheelContrast(phrase: String): Boolean {
        val parts = contrastParts(phrase)
        if (parts.negated.isEmpty()) return false
        if (parts.positive.none { isWheelWord(it) }) return false
        return parts.positive.none { isSeatNoun(it) }
    }

    /**
     * «включи сиденье» / «не руль а сиденье» names a seat and no heat or vent.
     * That is a clarify, not heat_1. A bare «сиденье» without a verb stays a query.
     */
    internal fun bareSeatCommand(phrase: String): Boolean {
        if (isStatusInquiry(phrase) || isNegatedCommand(phrase) || isUserCancel(phrase)) return false
        val parts = contrastParts(phrase)
        val spoken = contentTokens(phrase).filter { it !in parts.negated }
        if (spoken.none { isSeatNoun(it) }) return false
        if (spoken.any { isHeatWord(it) || isSeatVentWord(it) }) return false
        if (spoken.any { isWheelWord(it) || isFanWord(it) || isGlassWord(it) }) return false
        // «включи сиденье пассажира» names a side. «включи сиденье» does not.
        if (SeatGate.sidesOf(phrase).any()) return false
        return hasCommandCue(phrase) || parts.positive.any { isSeatNoun(it) }
    }

    /**
     * «включи обогрев» / «выключи обогрев» names no seat, glass, or wheel.
     * It must not fall through to the driver seat.
     */
    internal fun isBareCabinHeat(phrase: String): Boolean {
        if (bareHeatAfterSeatLeave(phrase)) return false
        if (binaryOn(phrase) == null) return false
        if (isStatusInquiry(phrase)) return false
        if (SeatGate.mentionsSeat(phrase)) return false
        if (VoiceSlotParser.hasLevelCue(phrase)) return false
        val negated = contrastNegatedTokens(phrase)
        // «включи подогрев, кроме руля» names the wheel under «кроме».
        if (negated.any { isWheelWord(it) }) return false
        // «подогрев сиденья» is one object even if a contrast tried to peel «сиденья».
        if (heatGovernsSeat(phrase)) return false
        val tokens = contentTokens(phrase).filter { it !in negated }
        return tokens.isNotEmpty() && tokens.all { isHeatWord(it) }
    }

    /**
     * Genitive «сиденья» / «кресла» / Vosk «сидения» right after a heat or vent word
     * belongs to that word. «включи подогрев сиденья, оставь» is still the seat.
     * Nominative «сиденье» does not: «выключи подогрев, сиденье оставь» leaves the seat.
     */
    private fun heatGovernsSeat(phrase: String): Boolean {
        val tokens = spokenTokens(phrase)
        val negated = contrastNegatedTokens(phrase)
        for (index in tokens.indices) {
            if (!isGenitiveSeatForm(tokens[index]) || tokens[index] in negated) continue
            var back = index - 1
            while (back >= 0 && (sideFamily(tokens[back]) != null || tokens[back] in HEAT_LINKS)) {
                back--
            }
            if (back < 0) continue
            val head = tokens[back]
            if (isHeatWord(head) || isSeatVentWord(head)) return true
        }
        return false
    }

    /**
     * «выключи подогрев, сиденья оставь»: the comma is gone after normalize, so the
     * genitive looks glued to «подогрев». That phrase is ambiguous — ask, do not
     * write the seat or the wheel. Nominative «сиденье оставь» is the wheel.
     */
    internal fun ambiguousHeatLeave(phrase: String): Boolean {
        if (!phrase.contains(',') && !phrase.contains('，')) return false
        val parts = phrase.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size != 2) return false
        val left = spokenTokens(parts[0])
        val right = spokenTokens(parts[1])
        if (left.any { isSeatNoun(it) || isWheelWord(it) || isGlassWord(it) }) return false
        if (left.none { isHeatWord(it) || isSeatVentWord(it) }) return false
        if (left.none { verbPolarity(it) == false }) return false
        if (right.none { isGenitiveSeatForm(it) }) return false
        if (right.none { isLeaveVerb(it) }) return false
        if (right.any { isWheelWord(it) || isGlassWord(it) || verbPolarity(it) != null }) return false
        return true
    }

    /**
     * Tokens under a contrastive negation:
     * «не X а Y», trailing «а не X» / «но не X» / «и не X» / «только не X»,
     * «без X» / «кроме X» / «вместо X», «оставь X» / «X оставь»,
     * «а X пусть так», and «X не трогай»
     * when another object stays commanded.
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
        // «включи подогрев, кроме руля»: the wheel head is excluded.
        // A shared «подогрев» on the positive side is not the wheel.
        if (describedHead.isNotEmpty() &&
            overlaps(negHead.ifEmpty { parts.negated }, describedHead) &&
            !overlaps(posHead, describedHead)
        ) {
            return true
        }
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
     * A seat tool for a phrase that does not ask for seat heat or ventilation.
     * «вентилятор», «громче», «потеплее», and bare «включи» / «на три» do not.
     * A side word («пассажира», «заднее правое») still belongs to the seat row.
     * «вентиляцию на два» and bare heat stay on the seat the planner already chose.
     */
    internal fun rejectsSeatTarget(phrase: String): Boolean {
        if (isStatusInquiry(phrase) || blocksSeatWrite(phrase)) return false
        if (SeatGate.mentionsSeat(phrase)) return false
        if (SeatGate.sidesOf(phrase).any() || SeatGate.wantsAllSeats(phrase)) return false
        val tokens = contentTokens(phrase)
        if (tokens.isEmpty()) return true
        if (tokens.any { isSeatNoun(it) || isFanWord(it) }) return true
        if (VoiceSlotParser.parse(phrase) is VoiceSlotParser.Slot.Relative) return true
        return !tokens.all { isHeatWord(it) || isSeatVentWord(it) }
    }

    private fun isSeatNoun(token: String): Boolean =
        token.startsWith("сиден") || token.startsWith("кресл")

    /**
     * «сиденья» / «кресла» and the Vosk spelling «сидения».
     * Not the standalone «сиденье» / «сидение» / «кресло».
     */
    private fun isGenitiveSeatForm(token: String): Boolean = when (token) {
        "сиденья", "сидений", "сидения", "кресла", "кресел" -> true
        else -> false
    }

    /** Nominative «сиденье» / «сидение» / «кресло». Vosk drops the soft sign. */
    private fun isNominativeSeatForm(token: String): Boolean = when (token) {
        "сиденье", "сидение", "кресло" -> true
        else -> false
    }

    private fun containsGenitiveSeat(tokens: List<String>): Boolean =
        tokens.any { isGenitiveSeatForm(it) }

    /** Seat ventilation. «вентилятор» is the cabin fan, not this. */
    private fun isSeatVentWord(token: String): Boolean =
        token.startsWith("вентиляц") || token.startsWith("охлаж") || token == "vent"

    private fun isFanWord(token: String): Boolean = token.startsWith("вентилятор")

    /** «руль» / «руля» / «рулём» are one stem. «рулон» is not. */
    private fun isWheelWord(token: String): Boolean {
        if (token.startsWith("рулон") || token.startsWith("рулет")) return false
        return token.startsWith("рул") && token.length <= 6
    }

    /**
     * Auto theme only: an auto cue («авто», «автотем») and the theme word.
     * «авто» alone is not a theme. «смени тему» is not auto theme.
     * «автотема» is one token and counts as both.
     */
    fun mentionsTheme(phrase: String): Boolean {
        val tokens = spokenTokens(phrase)
        if (tokens.isEmpty()) return false
        return tokens.any { isThemeWord(it) } && tokens.any { isAutoThemeCue(it) }
    }

    /** «тема» / «тему» / «автотема», with or without «авто». */
    fun mentionsThemeWord(phrase: String): Boolean =
        spokenTokens(phrase).any { isThemeWord(it) }

    /**
     * «тема гу», «тема гу день/ночь», «включи ночную/тёмную/дневную тему».
     * «тема приложения» stays the app theme even with «тёмную».
     * Auto theme is a different builtin.
     */
    fun isHuDayNightPhrase(phrase: String): Boolean {
        if (!mentionsThemeWord(phrase) || mentionsTheme(phrase)) return false
        val tokens = spokenTokens(phrase)
        if (tokens.any { it.startsWith("приложен") }) return false
        if (tokens.any { it == "гу" }) return true
        return tokens.any { isSpokenThemeMode(it) }
    }

    /**
     * «смени/переключи/включи/поменяй тему», «тема приложения»,
     * including «смени тему приложения на тёмную».
     * «тема гу» and a day/night word without «приложения» belong to the head unit.
     */
    fun isAppThemePhrase(phrase: String): Boolean {
        if (!mentionsThemeWord(phrase) || mentionsTheme(phrase) || isHuDayNightPhrase(phrase)) {
            return false
        }
        val tokens = spokenTokens(phrase)
        if (tokens.any { it.startsWith("приложен") }) return true
        return tokens.any { token ->
            if (isPastTense(token) || isPastOrReflexive(token)) return@any false
            token.startsWith("смен") ||
                token.startsWith("переключ") ||
                token.startsWith("помен") ||
                (token.startsWith("включи") && !token.startsWith("включать"))
        }
    }

    /** light / dark for [isHuDayNightPhrase]. Both at once is not a choice. */
    fun huDayNightValue(phrase: String): String? {
        val tokens = spokenTokens(phrase)
        val dark = tokens.any { isDarkThemeWord(it) }
        val light = tokens.any { isLightThemeWord(it) }
        return when {
            dark && !light -> "dark"
            light && !dark -> "light"
            else -> null
        }
    }

    /**
     * «сейчас ночная тема?» reads the theme. «включи ночную тему» does not.
     * «выключи ночную тему» is a dismissal, not this question.
     * «почему включилась ночная тема» is a report, not «включи».
     * «ночная тема выключилась» and «с чего тема переключилась» are the same
     * report without a reason word in front.
     * «ночная тема сменилась» / «поменялась» are reports too.
     * «смени тему» and «поменяй тему» stay commands.
     */
    fun isThemeStatusQuestion(phrase: String): Boolean {
        if (!mentionsThemeWord(phrase)) return false
        val tokens = spokenTokens(phrase)
        if (tokens.any { isFiniteImperative(it) || isThemeDismissVerb(it) }) return false
        if (phrase.indexOf('?') >= 0 || phrase.indexOf('？') >= 0) return true
        if (tokens.any { it == "сейчас" }) return true
        val normalized = TextNormalizer.normalize(phrase)
        if (hasAskingCue(normalized)) return true
        if (tokens.any { isPastTense(it) }) return true
        if (hasLooseStatusCue(tokens) && tokens.any { isPastOrReflexive(it) }) return true
        if (reasonIndex(tokens) >= 0 && tokens.any { isPastOrReflexive(it) }) return true
        return "ли" in tokens
    }

    /**
     * «выключи/убери/отмени ночную/тёмную тему» must not set dark.
     * «выключи дневную тему» must not set light.
     * «отключи ночной режим» and «выключи/убери ночную» without «тему»
     * are the same dismissal.
     * «зачем выключать ночную тему, включи» is the later finite «включи»
     * with an empty object, «её», or the theme itself.
     * «включи музыку», «включи подогрев руля», «включи спорт режим»,
     * «эко» / «снег» / «грязь», and «включи климат» do not revive that write:
     * the «включи» names another device from the catalog. The infinitive
     * «выключать» alone does not cancel a bare follow-up.
     * «дневной свет» and «ходовые огни» are lights, not this dismissal.
     * «зачем/почему/когда ночная тема, спорт режим» has no dismiss verb.
     * «включи/поставь/сделай спорт» after that question names the mode.
     * «включи люк» / «поставь музыку» / «открой люк» / «сделай климат»
     * name that catalog device instead. A bare «включи» / «включи её»
     * still revives the theme.
     * «не спорт» and «тема и спорт» without that enable do not write.
     */
    fun rejectsNamedThemeWrite(phrase: String): Boolean {
        if (isThemeStatusQuestion(phrase)) return false
        if (namesDismissableTheme(phrase)) {
            if (laterEnableRevivesTheme(phrase)) return false
            if (spokenTokens(phrase).any { isThemeDismissVerb(it) }) return true
            if (themeQuestionDriveTail(phrase) != DriveTail.None) return true
            return binaryOn(phrase) == false
        }
        return dismissesBareThemeMode(phrase)
    }

    /**
     * A reason word plus a later finite «включи» revives the named theme only
     * when that command's object is the theme, empty, or an anaphor.
     */
    private fun laterEnableRevivesTheme(phrase: String): Boolean {
        if (reasonIndex(spokenTokens(phrase)) < 0) return false
        val last = lastFiniteSpan(phrase) ?: return false
        if (!last.on) return false
        return objectIsThemeOrAnaphora(last.tokens)
    }

    /**
     * The finite command names music, the wheel, heat, a drive mode, climate,
     * or another catalog device. The theme dismissal must not swallow it.
     * Empty, «её», and the theme itself still revive the theme.
     * [catalog] is the External API catalog (`voiceAliasesRu`), so a device
     * that is not in the small token list still counts.
     */
    internal fun finiteCommandSkipsTheme(
        phrase: String,
        catalog: ApiCatalog? = null,
    ): Boolean {
        val last = lastFiniteSpan(phrase) ?: return false
        if (objectIsThemeOrAnaphora(last.tokens)) return false
        val objects = commandObjectTokens(last.tokens)
        if (objects.any { isOtherDeviceToken(it) }) return true
        if (catalog == null) return false
        return catalogNamesNonThemeDevice(objects, catalog)
    }

    /**
     * «зачем/почему/когда ночная тема, включи люк»: the later finite command
     * names something other than the theme, so the head-unit theme must not be written.
     * A bare «включи» / «включи её» and a drive-mode tail stay on their own paths.
     */
    internal fun skipsHuThemeForDeviceCommand(phrase: String): Boolean {
        if (reasonIndex(spokenTokens(phrase)) < 0) return false
        if (!namesDismissableTheme(phrase)) return false
        if (themeQuestionDriveTail(phrase) != DriveTail.None) return false
        return finiteCommandNamesForeignObject(phrase)
    }

    /**
     * The catalog action named by that later command.
     * Aliases are External API `voiceAliasesRu`. «климат» matches «включи климат»,
     * not «режим климата»: an unspoken «режим» is not the object.
     * Two different devices at the same score are not a choice.
     */
    internal fun themeQuestionDevice(phrase: String, catalog: ApiCatalog): CatalogAction? {
        if (!skipsHuThemeForDeviceCommand(phrase)) return null
        val span = lastFiniteSpan(phrase) ?: return null
        val objectTokens = deviceObjectTokens(span)
        if (objectTokens.isEmpty()) return null
        val text = objectTokens.joinToString(" ")
        val hits = LinkedHashMap<String, Pair<CatalogAction, Int>>()
        for (action in catalog.actionTypes) {
            if (!AliasNluMatcher.isVoiceInvokable(action)) continue
            if (isThemeCatalogAction(action) || isDriveMode(action)) continue
            var best = -1
            for (alias in actionTexts(action)) {
                if (!aliasFitsObject(objectTokens, alias)) continue
                if (!finiteVerbAgrees(span, alias)) continue
                val score = objectAliasScore(text, alias)
                if (score > best) best = score
            }
            if (best >= 0) hits[actionKey(action)] = action to best
        }
        if (hits.isEmpty()) return null
        val ranked = hits.values.sortedByDescending { it.second }
        if (ranked.size > 1 && ranked[0].second == ranked[1].second) return null
        return ranked.first().first
    }

    /** The finite command names an object that is not the theme and not «её». */
    private fun finiteCommandNamesForeignObject(phrase: String): Boolean {
        val last = lastFiniteSpan(phrase) ?: return false
        if (objectIsThemeOrAnaphora(last.tokens)) return false
        return deviceObjectTokens(last).isNotEmpty()
    }

    /** Theme words in the same span belong to the question, not the device. */
    private fun deviceObjectTokens(span: Span): List<String> =
        commandObjectTokens(span.tokens).filter { token ->
            !isThemeObjectWord(token) && !isSpokenThemeMode(token)
        }

    /**
     * «режим климата» adds «режим» the driver did not say.
     * «включи климат» does not. «передний климат» fails [aligns] on the side word.
     */
    private fun aliasFitsObject(objectTokens: List<String>, alias: String): Boolean {
        if (objectTokens.isEmpty()) return false
        val text = objectTokens.joinToString(" ")
        if (!objectHitsDevice(text, listOf(alias))) return false
        return contentTokens(alias).none { token ->
            isGeneric(token) && objectTokens.none { spoken -> sameStem(spoken, token) }
        }
    }

    private fun finiteVerbAgrees(span: Span, alias: String): Boolean {
        val verb = aliasVerb(alias) ?: return true
        return verb == span.on
    }

    private fun objectAliasScore(objectText: String, alias: String): Int {
        val spoken = TextNormalizer.normalize(objectText)
        val norm = TextNormalizer.normalize(alias)
        if (spoken.isEmpty() || norm.isEmpty()) return 0
        return when {
            spoken == norm -> 1000 + norm.length
            spoken.contains(norm) -> 100 + norm.length * 3
            norm.contains(spoken) -> 50 + spoken.length
            else -> 10
        }
    }

    private fun actionKey(action: CatalogAction): String =
        listOf(
            action.type,
            action.actionType.orEmpty(),
            action.bus.orEmpty(),
            action.propertyId?.toString().orEmpty(),
            action.signalId.orEmpty(),
        ).joinToString("|")

    /**
     * «зачем включать дневные ходовые, выключи музыку»: the later command
     * names another device, so the early DRL read must not swallow it.
     * «выключи дневные ходовые» and a bare «выключи» after the lights stay a read.
     */
    internal fun laterCommandLeavesRunningLights(phrase: String, catalog: ApiCatalog): Boolean {
        val objects = commandObjectTokens(lastFiniteSpan(phrase)?.tokens ?: return false)
        if (objects.isEmpty() || objects.any { it.startsWith("ходов") }) return false
        return finiteCommandSkipsTheme(phrase, catalog)
    }

    private fun lastFiniteSpan(phrase: String): Span? =
        finiteCommandSpans(phrase).lastOrNull()

    /** Empty and «её» count. A leftover reason word does not. */
    private fun objectIsThemeOrAnaphora(tokens: List<String>): Boolean {
        val meaningful = tokens.filter { token ->
            token !in REASON_WORDS &&
                token != "чего" &&
                token !in DROP &&
                token !in NEGATION_GLUE
        }
        if (meaningful.isEmpty()) return true
        if (meaningful.all { it in ANAPHORA }) return true
        val objects = meaningful.filter { it !in ANAPHORA }
        return objects.isNotEmpty() && objects.all { isThemeObjectWord(it) }
    }

    private fun isThemeObjectWord(token: String): Boolean =
        isThemeWord(token) ||
            isSpokenThemeMode(token) ||
            token == "гу" ||
            token.startsWith("режим")

    /**
     * «выключи ночную» / «убери дневную» names the mode and no «тема».
     * «выключи дневной свет» and «выключи дневные ходовые огни» do not:
     * «свет» and «огни» are headlights and DRL.
     */
    private fun dismissesBareThemeMode(phrase: String): Boolean {
        if (mentionsThemeWord(phrase)) return false
        val tokens = spokenTokens(phrase)
        if (tokens.none { isSpokenThemeMode(it) }) return false
        if (tokens.any { isSpokenDriveMode(it) || it.startsWith("режим") }) return false
        if (tokens.any { isExteriorLightNoun(it) }) return false
        return tokens.any { isThemeDismissVerb(it) }
    }

    /** «свет» / «огни» / «огонь». «светлая» is a theme color, not a lamp. */
    private fun isExteriorLightNoun(token: String): Boolean {
        if (token == "огонь" || token.startsWith("огн") || token.startsWith("огон")) return true
        if (token.startsWith("светл") || token.startsWith("свето")) return false
        if (token == "свет") return true
        return token.startsWith("свет") && token.length <= 7
    }

    /**
     * «ночная тема» or «ночной режим», not «спорт режим» by itself.
     * A drive-mode word later in the phrase does not erase «ночную тему»:
     * that word belongs to the next command.
     */
    private fun namesDismissableTheme(phrase: String): Boolean {
        val tokens = spokenTokens(phrase)
        if (tokens.none { isSpokenThemeMode(it) }) return false
        if (mentionsThemeWord(phrase)) return true
        if (tokens.any { isSpokenDriveMode(it) }) return false
        return tokens.any { it.startsWith("режим") }
    }

    /** «выключи», «убери», «отмени». «отключение» is the ESP noun, not this. */
    private fun isThemeDismissVerb(token: String): Boolean {
        if (verbPolarity(token) == false) return true
        if (token.startsWith("убер") || token.startsWith("убира")) return true
        return token.startsWith("отмен") && !token.startsWith("отключ")
    }

    /**
     * «не подогревай» / «не разогревай» / «не торопись включать».
     * «не включать» stays the older negation, not this hold.
     */
    internal fun isNegatedHeatHold(phrase: String): Boolean {
        if (!isNegatedCommand(phrase)) return false
        return spokenTokens(phrase).any {
            isHeatImperative(it) || it.startsWith("тороп") || it.startsWith("потороп")
        }
    }

    /** Steering-wheel heat, not a seat and not glass heat. */
    internal fun isSteeringHeat(action: CatalogAction): Boolean {
        val id = action.signalId?.lowercase().orEmpty()
        if (id.contains("steering") && id.contains("heat")) return true
        val tokens = describedTokens(action)
        val wheel = tokens.any { isWheelWord(it) }
        val heat = tokens.any { isHeatWord(it) || it == "heat" }
        return wheel && heat
    }

    /**
     * The wheel tool must not run for a seat, music, «громче», «авто», or «стоп»
     * phrase that never names the wheel. Bare «обогрев» is the wheel.
     */
    internal fun rejectsWheelTarget(phrase: String): Boolean {
        if (activeWheelMention(phrase)) return false
        // «оставь подогрев сиденья, включи подогрев» must not become the wheel.
        if (bareHeatAfterSeatLeave(phrase)) return true
        // «подогрев сиденья, оставь» still names the seat. Bare «подогрев» does not.
        if (heatGovernsSeat(phrase)) return true
        if (isBareCabinHeat(phrase)) return false
        val tokens = spokenTokens(phrase)
        if (tokens.any { isSeatNoun(it) }) return true
        if (SeatGate.mentionsSeat(phrase)) return true
        if (tokens.any { it.startsWith("музык") }) return true
        if (tokens.any { it == "громче" || it.endsWith("громче") }) return true
        if (tokens.any { it == "авто" || it.startsWith("автотем") }) return true
        if (tokens.any { it == "стоп" }) return true
        return false
    }

    /**
     * The latest answer cancels the command: «нет», «отмена», «хватит», «забудь».
     * «нет, включи …» is a correction and stays a command.
     * Bare «стоп» is media pause. «включи подогрев … стоп» is a cancel.
     * «оставь» / «оставь так» / «пусть так» / «оставь как есть» / «оставь его»
     * after a clarify, and «включи подогрев оставь», are the same no-op.
     * «нет, оставь», «да, оставь», «ладно оставь», «оставь всё как есть»,
     * and «пускай так» are the same cancel.
     * «оставь сиденье, включи руль» is not.
     */
    fun isUserCancel(phrase: String): Boolean {
        if (isBareLeaveReply(phrase) || isDanglingHeatLeave(phrase)) return true
        val words = TextNormalizer.normalize(phrase).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        val marker = words.indexOfLast { isCancelWord(it) }
        if (marker < 0) return false
        val after = words.subList(marker + 1, words.size)
        if (after.any { isImperativeCue(it) }) return false
        if (!after.all { token ->
                token in CANCEL_TAIL ||
                    token in NEGATION_GLUE ||
                    token in DROP ||
                    isLeaveVerb(token) ||
                    isLetWord(token) ||
                    token in LET_LEAVE ||
                    token in LEAVE_FILLERS ||
                    token in ANAPHORA
            }
        ) {
            return false
        }
        if (isBareMediaStop(words)) return false
        return true
    }

    /**
     * «оставь», «оставь так», «пусть так», «оставь как есть», «оставь его»,
     * «нет, оставь», «да, оставь», «ладно / хорошо оставь», «оставь всё как есть»,
     * «пускай так», «пускай будет так».
     */
    private fun isBareLeaveReply(phrase: String): Boolean {
        val words = spokenTokens(phrase)
        if (words.isEmpty()) return false
        val leave = words.any { isLeaveVerb(it) } || hasLetLeavePhrase(words)
        if (!leave) return false
        if (words.any { isFiniteImperative(it) }) return false
        if (words.any { isDeviceNoun(it) || isHeatWord(it) || isSeatVentWord(it) }) return false
        return words.all { token ->
            isLeaveVerb(token) ||
                isLetWord(token) ||
                token in LET_LEAVE ||
                token in LEAVE_FILLERS ||
                token in DROP ||
                token in NEGATION_GLUE ||
                token in ANAPHORA
        }
    }

    /**
     * «включи подогрев оставь» / «включи обогрев оставь» / «включи подогрев пусть так»
     * names no seat, wheel, or glass.
     * The trailing leave cancels the bare heat command instead of writing the wheel.
     */
    private fun isDanglingHeatLeave(phrase: String): Boolean {
        val words = spokenTokens(phrase)
        val leave = words.any { isLeaveVerb(it) } || hasLetLeavePhrase(words)
        if (!leave) return false
        if (words.any { isDeviceNoun(it) || isSeatVentWord(it) }) return false
        if (words.none { isHeatWord(it) }) return false
        val rest = words.filter { token ->
            !isLeaveVerb(token) &&
                !isLetWord(token) &&
                token !in LET_LEAVE &&
                token !in LEAVE_FILLERS &&
                token !in DROP &&
                token !in NEGATION_GLUE &&
                token !in ANAPHORA
        }
        return rest.isNotEmpty() && rest.all { isHeatWord(it) || verbPolarity(it) != null || isCommandVerb(it) }
    }

    /** «пусть так» / «пускай будет так», not «пусть» with a new command after it. */
    private fun hasLetLeavePhrase(words: List<String>): Boolean {
        val at = words.indexOfFirst { isLetWord(it) }
        if (at < 0) return false
        val tail = words.subList(at + 1, words.size)
        if (tail.none { it in LET_LEAVE }) return false
        return tail.all { token ->
            token in LET_LEAVE ||
                token in DROP ||
                token in NEGATION_GLUE ||
                token in LEAVE_FILLERS ||
                token in ANAPHORA
        }
    }

    private fun isLetWord(token: String): Boolean = token == "пусть" || token == "пускай"

    /**
     * Question or a state report («работает», «выключен», «греется», «кто включил»),
     * not an imperative. «выключи» stays a command. «включи … почему жарко» keeps
     * the command: a reason word after the imperative does not cancel it.
     * «зачем включать» / «для чего включать» / «когда включать» stay questions —
     * an infinitive does not override the reason word via ON_CUES.
     * «когда холодно включи …» stays a command: a reason word does not cancel
     * a finite imperative that follows it.
     * Past «включил» / «выключилась» / «отключилось» is a report, not «включи».
     * «сменилась» / «поменялась» are the same report. «смени» / «поменяй» stay commands.
     * The +3 inflection window in [wordMatches] does not reach «-лась/-лось/-лись»,
     * so the past stem is enough on its own.
     * «с чего» / «из-за чего» / «чего это» / «опять» / «как так» / «че» are status
     * cues when the phrase also has a past or reflexive form and no finite command.
     */
    fun isStatusInquiry(phrase: String): Boolean {
        val normalized = TextNormalizer.normalize(phrase)
        if (normalized.isEmpty()) return false
        if (isThemeStatusQuestion(phrase)) return true
        val words = normalized.split(' ').filter { it.isNotEmpty() }
        if (words.any { it == "кто" || it == "кого" || it == "кому" || it == "кем" }) return true
        if ("ли" in words) return true
        if (hasAskingCue(normalized)) return true
        val reasonAt = reasonIndex(words)
        val imperativeAt = words.indexOfFirst { isFiniteImperative(it) }
        if (reasonAt >= 0 && imperativeAt < 0) {
            // «зачем ночная тема, спорт режим» names one mode.
            // «не спорт» and «тема и спорт» stay questions.
            if (themeQuestionDriveTail(phrase) == DriveTail.Unique) return false
            return true
        }
        if (imperativeAt >= 0) return false
        if (words.any { it == "работает" || it == "работают" || it == "работал" || it == "работала" }) {
            return true
        }
        if (words.any { it.startsWith("включен") || it.startsWith("выключен") }) return true
        if (words.any { isHeatingState(it) }) return true
        if (words.any { isPastTense(it) }) return true
        return hasLooseStatusCue(words) && words.any { isPastOrReflexive(it) }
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
        // «подогрев сиденья потеплее» is aimed at that seat. Bare «потеплее» is not.
        if (VoiceSlotParser.parse(phrase) is VoiceSlotParser.Slot.Relative) return false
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
     * A long object word inside a label that [aligns] rejects
     * («стабилизация» inside «Отключение ESP (стабилизация)»).
     */
    fun mentionsStatusStem(phrase: String, texts: List<String>): Boolean {
        val spoken = statusContentTokens(phrase)
        if (spoken.isEmpty()) return false
        val tokens = texts.flatMap { TextNormalizer.normalize(it).split(' ') }.filter { it.length >= 4 }
        return spoken.any { word -> tokens.any { sameStem(it, word) } }
    }

    /** A past or reflexive switch, the reports [wordMatches] misses. */
    internal fun hasPastReport(phrase: String): Boolean =
        TextNormalizer.normalize(phrase).split(' ').any { isPastTense(it) || isPastOrReflexive(it) }

    /** Object words of a status report, without the past verb or the reason word. */
    internal fun statusContentTokens(phrase: String): List<String> =
        TextNormalizer.normalize(phrase).split(' ').filter { token ->
            token.length >= 4 &&
                !isPastOrReflexive(token) &&
                token !in REASON_WORDS &&
                token != "чего" &&
                token != "это" &&
                token != "опять" &&
                token != "как" &&
                token != "так" &&
                token != "че" &&
                token !in DROP
        }

    /**
     * Loose invoke of an off-switch (ESP off: `on` means stability off) only when the
     * phrase names both the feature and the off-word. «включи стабилизацию» does not.
     */
    fun allowsInvokeAlias(action: CatalogAction, phrase: String, alias: String): Boolean {
        if (isUserCancel(phrase) || isStatusInquiry(phrase) || isNegatedCommand(phrase)) return false
        if (featureNegated(action, phrase)) return false
        if (action.actionType == "enable_head_unit_auto_theme" &&
            (!mentionsTheme(phrase) || binaryOn(phrase) == false)
        ) {
            return false
        }
        if (action.actionType == "set_hu_day_night_theme" &&
            (isThemeStatusQuestion(phrase) ||
                rejectsNamedThemeWrite(phrase) ||
                skipsHuThemeForDeviceCommand(phrase))
        ) {
            return false
        }
        if (isDriveMode(action) && negatedDriveMode(phrase)) return false
        if (action.actionType == "toggle_app_day_night_theme" &&
            (isHuDayNightPhrase(phrase) || rejectsNamedThemeWrite(phrase))
        ) {
            return false
        }
        if (isSteeringHeat(action) && rejectsWheelTarget(phrase)) return false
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

    /**
     * «спорт режим руля»: a drive-mode action must not keep a leftover object.
     * «зачем выключать ночную тему, включи спорт режим» judges only
     * «спорт режим». The theme in the reason clause is not that leftover.
     */
    fun rejectsDrivePhrase(action: CatalogAction, phrase: String): Boolean {
        if (!isDriveMode(action)) return false
        val covered = describedTokens(action)
        if (covered.isEmpty()) return false
        return driveCommandTokens(phrase).filter { isSpecific(it) }.any { token ->
            covered.none { sameStem(it, token) } && !isDriveModeWord(token)
        }
    }

    /**
     * The finite command that names the mode, when there is one.
     * «зачем выключать ночную тему, спорт режим» has no finite verb:
     * only the mode tail is judged, not the theme in the question.
     * «зачем ночная тема, включи спорт» is the same tail: the theme words
     * sit in front of «включи» and are not a leftover object.
     * Otherwise the whole phrase (no verb, or the mode sits on an infinitive).
     */
    private fun driveCommandTokens(phrase: String): List<String> {
        if (themeQuestionDriveTail(phrase) == DriveTail.Unique) {
            return themeDismissTail(phrase).orEmpty()
        }
        val aimed = finiteCommandSpans(phrase).filter { span ->
            span.tokens.any { isDriveModeWord(it) }
        }
        val tokens = when {
            aimed.isNotEmpty() -> aimed.last().tokens
            else -> contentTokens(phrase)
        }
        return tokens.filter { token ->
            token !in REASON_WORDS && token != "чего" && token !in ANAPHORA
        }
    }

    /**
     * «включи эко» shares only «эко» with the catalog alias «эко режим».
     * [allowsInvokeAlias] asks for half of the alias tokens, so the mode word loses.
     * A unique theme-question tail still selects that drive action.
     * «режим движения 6dct» does not name the mode and loses.
     */
    internal fun driveQuestionAliasNamesMode(
        action: CatalogAction,
        phrase: String,
        alias: String,
    ): Boolean {
        if (!isDriveMode(action) || themeQuestionDriveTail(phrase) != DriveTail.Unique) return false
        if (isUserCancel(phrase) || isNegatedCommand(phrase) || isStatusInquiry(phrase)) return false
        if (rejectsDrivePhrase(action, phrase)) return false
        val family = themeDismissTail(phrase)
            ?.mapNotNull { driveModeFamily(it) }
            ?.distinct()
            ?.singleOrNull()
            ?: return false
        return contentTokens(alias).any { driveModeFamily(it) == family }
    }

    /**
     * After a reason-word theme question, the drive-mode tail.
     * [Unique] is one mode («спорт режим»), with or without «выключи»,
     * and with «включи» / «поставь» / «сделай» / «включите» when the theme
     * itself is not dismissed.
     * [Ambiguous] names a mode and also something else («спорт и эко», «спорт режим руля»).
     * [Refused] is «не спорт», or «и» / «или» tying the theme to the mode
     * when no enable verb names that mode.
     * [None] is a bare «включи» / «включи её», a dismiss plus a later finite
     * command, no mode, or no theme question.
     */
    internal enum class DriveTail { None, Unique, Ambiguous, Refused }

    internal fun themeQuestionDriveTail(phrase: String): DriveTail {
        val words = spokenTokens(phrase)
        if (reasonIndex(words) < 0) return DriveTail.None
        if (!namesDismissableTheme(phrase)) return DriveTail.None
        val finite = words.any { isFiniteImperative(it) }
        // «зачем выключать …, включи» and «выключи …, включи спорт» stay on
        // the later-command path. A question with no dismiss verb does not.
        if (finite && words.any { isThemeDismissVerb(it) }) return DriveTail.None
        if (driveModeTailNegated(words)) return DriveTail.Refused
        // «тема и спорт» without an enable. «и включи спорт» names the mode.
        if (!finite && themeTiedToDriveMode(words)) return DriveTail.Refused
        val tail = themeDismissTail(phrase) ?: return DriveTail.None
        if (tail.isEmpty() || tail.none { isSpokenDriveMode(it) }) return DriveTail.None
        val modes = tail.mapNotNull { driveModeFamily(it) }.distinct()
        val extras = tail.filter { token -> isSpecific(token) && !isDriveModeWord(token) }
        if (extras.isNotEmpty() || modes.size != 1) return DriveTail.Ambiguous
        return DriveTail.Unique
    }

    /**
     * «ночная тема и спорт режим» ties the theme and the mode.
     * «спорт и эко» is two modes: «и» sits after the first mode.
     */
    private fun themeTiedToDriveMode(words: List<String>): Boolean {
        val themeAt = words.indexOfFirst { isThemeWord(it) || isSpokenThemeMode(it) }
        val modeAt = words.indexOfFirst { isSpokenDriveMode(it) }
        if (themeAt < 0 || modeAt < 0) return false
        val from = minOf(themeAt, modeAt) + 1
        val to = maxOf(themeAt, modeAt)
        if (from >= to) return false
        return words.subList(from, to).any { it == "и" || it == "или" }
    }

    /**
     * Every spoken drive mode sits under «не».
     * «не спорт» and «не спорт режим» do. «включи спорт» and «не спорт а эко» do not.
     */
    internal fun negatedDriveMode(phrase: String): Boolean =
        driveModeTailNegated(spokenTokens(phrase))

    /**
     * Bare «не спорт» / «не спорт режим» / «не в спорт».
     * A later object («не спорт, включи люк») is not this phrase.
     */
    internal fun refusesNegatedDriveMode(phrase: String): Boolean {
        if (!negatedDriveMode(phrase)) return false
        val content = spokenTokens(phrase).filter { token ->
            token !in DROP &&
                token != "не" &&
                token != "ни" &&
                token !in NEGATION_GLUE &&
                token !in ANAPHORA &&
                token !in REASON_WORDS &&
                token != "чего" &&
                !isRequestFiller(token) &&
                !isCommandVerb(token) &&
                !isThemeObjectWord(token) &&
                !isSpokenThemeMode(token)
        }
        return content.isNotEmpty() && content.all { token ->
            isSpokenDriveMode(token) || isDriveModeWord(token) || token.startsWith("режим")
        }
    }

    /** «не спорт режим» / «не в спорт». «не» before the infinitive is not this. */
    private fun driveModeTailNegated(words: List<String>): Boolean {
        val modes = words.indices.filter { isSpokenDriveMode(words[it]) }
        if (modes.isEmpty()) return false
        return modes.all { driveModeNegatedAt(words, it) }
    }

    private fun driveModeNegatedAt(words: List<String>, modeAt: Int): Boolean {
        var back = modeAt - 1
        while (back >= 0) {
            val token = words[back]
            if (token == "не" || token == "ни") return true
            if (token in NEGATION_GLUE || token in ANAPHORA || token.startsWith("режим")) {
                back--
                continue
            }
            if (token in DROP && token != "и" && token != "или" && token != "а" && token != "но") {
                back--
                continue
            }
            return false
        }
        return false
    }

    /**
     * Words after a reason-word theme question.
     * Null when this is not that question, or a dismiss verb has its own
     * finite follow-up («выключи …, включи»).
     * «включи» / «поставь» / «сделай» are command verbs and drop out,
     * so «включи спорт режим» keeps «спорт». «режим» is a theme word here.
     * «не» and «и» are dropped by this filter; [themeQuestionDriveTail] judges them first.
     */
    private fun themeDismissTail(phrase: String): List<String>? {
        val words = spokenTokens(phrase)
        if (reasonIndex(words) < 0) return null
        if (!namesDismissableTheme(phrase)) return null
        if (words.any { isFiniteImperative(it) } && words.any { isThemeDismissVerb(it) }) {
            return null
        }
        return words.filter { token ->
            token !in REASON_WORDS &&
                token != "чего" &&
                token !in DROP &&
                token !in ANAPHORA &&
                !isInfinitive(token) &&
                !isCommandVerb(token) &&
                !isThemeObjectWord(token) &&
                !isSpokenThemeMode(token)
        }
    }

    /** One spoken drive mode. «режим» alone is not a mode. */
    private fun driveModeFamily(token: String): String? = when {
        token.startsWith("спорт") || token == "sport" || token == "spt" -> "sport"
        token == "эко" || token.startsWith("эконом") || token == "eco" -> "eco"
        token.startsWith("снег") || token.startsWith("снеж") || token == "snow" -> "snow"
        token.startsWith("песок") || token.startsWith("песчан") || token == "sand" -> "sand"
        token.startsWith("гряз") || token == "mud" -> "mud"
        token == "норма" || token.startsWith("нормальн") ||
            token == "nor" || token == "normal" -> "normal"
        else -> null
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
                    token !in CONTRAST_MARKERS &&
                    token !in CONTRAST_FILLERS &&
                    !isCommandVerb(token) &&
                    !isLeaveVerb(token) &&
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

    /** Label and spoken aliases. The signal id is not an object the driver said. */
    internal fun actionTexts(action: CatalogAction): List<String> {
        val parts = ArrayList<String>()
        action.label?.let { parts.add(it) }
        parts.addAll(action.voiceAliasesRu)
        return parts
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

    private data class Span(val on: Boolean, val tokens: List<String>, val verb: String = "")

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
            val verb = token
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
                // Tokens after «не» are the excluded tail («не сиденье»), not the target.
                if (!objectNegated && keepObjectToken(current)) obj.add(current)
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
                    if (contrast.isNotEmpty()) spans.add(Span(polarity, contrast, verb))
                } else if (obj.isNotEmpty()) {
                    // «выключи руль, не сиденье» — no «а», and the verb still applies.
                    spans.add(Span(polarity, obj, verb))
                }
                continue
            }
            spans.add(Span(polarity, obj, verb))
        }
        return bindBareReasonFollowup(inheritAnaphora(spans), phrase)
    }

    /**
     * «зачем включать подогрев руля, выключи» has no «его», but the bare
     * imperative still names the device from the reason-plus-infinitive clause.
     * A span that already has an object, or a pair without a reason word, stays.
     */
    private fun bindBareReasonFollowup(spans: List<Span>, phrase: String): List<Span> {
        if (spans.size < 2) return spans
        val words = phrase.split(' ').filter { it.isNotEmpty() }
        if (reasonIndex(words) < 0) return spans
        val resolved = ArrayList<Span>(spans.size)
        for (span in spans) {
            val previous = resolved.lastOrNull()
            val bare = previous != null &&
                span.tokens.isEmpty() &&
                isInfinitive(previous.verb) &&
                isFiniteImperative(span.verb)
            if (!bare) {
                resolved.add(span)
                continue
            }
            val obj = previous.tokens.filter { token ->
                token !in REASON_WORDS && token != "чего" && token !in ANAPHORA
            }
            if (obj.isEmpty()) {
                resolved.add(span)
            } else {
                resolved.add(Span(span.on, obj, span.verb))
            }
        }
        return resolved
    }

    /**
     * «зачем включать подогрев руля, выключи его»: «его» is the wheel,
     * and the later command wins. A span that names its own object does not inherit.
     */
    private fun inheritAnaphora(spans: List<Span>): List<Span> {
        if (spans.size < 2) return spans
        val resolved = ArrayList<Span>(spans.size)
        for (span in spans) {
            val meaningful = span.tokens.filter { it !in REASON_WORDS && it != "чего" }
            val anaphora = meaningful.isNotEmpty() && meaningful.all { it in ANAPHORA }
            if (!anaphora) {
                resolved.add(span)
                continue
            }
            val previous = resolved.lastOrNull()?.tokens?.filter { token ->
                token !in REASON_WORDS && token != "чего" && token !in ANAPHORA
            }.orEmpty()
            if (previous.isEmpty()) {
                resolved.add(span)
            } else {
                resolved.add(Span(span.on, previous, span.verb))
            }
        }
        return resolved
    }

    private fun keepObjectToken(token: String): Boolean =
        token !in DROP &&
            token != "не" &&
            !VoiceSlotParser.isQuantityToken(token) &&
            !isRequestFiller(token)

    /**
     * Past «включил» is a report. It must not flip a switch.
     * «поставь» / «сделай» / «открой» are finite commands, same as «включи»:
     * a theme question must see the object that follows them.
     */
    private fun verbPolarity(token: String): Boolean? {
        if (isPastTense(token)) return null
        if (isLiveCue(token, OFF_CUES)) return false
        if (isLiveCue(token, ON_CUES)) return true
        if (isLiveCue(token, CLOSE_CUES)) return false
        if (isLiveCue(token, OPEN_CUES)) return true
        if (isLiveCue(token, SET_CUES)) return true
        return null
    }

    private fun isLiveCue(token: String, cues: List<String>): Boolean {
        if (isPastTense(token)) return false
        return wordMatches(token, cues)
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

    /**
     * Polarity of the finite command whose object matches [texts].
     * «зачем включать фары, выключи» inherits «фары» onto the bare «выключи».
     * «зачем включать фары, выключи музыку» does not: the off command names music.
     * An infinitive in the reason clause is not a command.
     */
    internal fun finitePolarityToward(phrase: String, texts: List<String>): Boolean? {
        if (texts.isEmpty()) return null
        if (isNegatedCommand(phrase) || isStatusInquiry(phrase) || isUserCancel(phrase)) return null
        val hits = finiteCommandSpans(phrase).filter { span ->
            val obj = commandObjectTokens(span.tokens).joinToString(" ")
            obj.isNotEmpty() && texts.any { alias -> aligns(obj, alias) }
        }
        if (hits.isEmpty()) return null
        return hits.last().on
    }

    /**
     * A finite «выключи» names a different device than [texts].
     * «выключи музыку» must not force the headlights off.
     * «выключи» with «фары» or with no object still targets [texts].
     */
    internal fun finiteOffNamesOtherDevice(phrase: String, texts: List<String>): Boolean {
        if (isNegatedCommand(phrase) || isStatusInquiry(phrase) || isUserCancel(phrase)) return false
        val offSpans = finiteCommandSpans(phrase).filter { span ->
            !span.on && commandObjectTokens(span.tokens).isNotEmpty()
        }
        if (offSpans.isEmpty()) return false
        val aimedHere = offSpans.any { span ->
            val obj = commandObjectTokens(span.tokens).joinToString(" ")
            texts.any { alias -> aligns(obj, alias) }
        }
        if (aimedHere) return false
        return offSpans.any { span ->
            commandObjectTokens(span.tokens).any { isOtherDeviceToken(it) }
        }
    }

    private fun finiteCommandSpans(phrase: String): List<Span> =
        commandSpans(correctionTail(phrase)).filter { isFiniteImperative(it.verb) }

    private fun commandObjectTokens(tokens: List<String>): List<String> =
        tokens.filter { token ->
            token !in REASON_WORDS &&
                token != "чего" &&
                token !in ANAPHORA &&
                token !in DROP &&
                token !in NEGATION_GLUE
        }

    /** Music, wheel, heat, lights, drive mode, and the other devices a theme word must not capture. */
    private fun isOtherDeviceToken(token: String): Boolean {
        if (isThemeObjectWord(token)) return false
        if (isSpokenDriveMode(token)) return true
        if (token.startsWith("музык") || token.startsWith("радио") || token.startsWith("плеер")) {
            return true
        }
        if (token.startsWith("ходов") || token.startsWith("фар")) return true
        if (token.startsWith("кондицион") || token.startsWith("климат")) return true
        if (isWheelWord(token) || isHeatWord(token) || isSeatNoun(token)) return true
        if (isSeatVentWord(token) || isFanWord(token) || isGlassWord(token)) return true
        return isExteriorLightNoun(token)
    }

    /**
     * The later object matches a catalog action or signal that is not a theme.
     * Aliases are the External API `voiceAliasesRu` list.
     */
    private fun catalogNamesNonThemeDevice(objects: List<String>, catalog: ApiCatalog): Boolean {
        val text = objects.joinToString(" ")
        if (text.isBlank()) return false
        for (action in catalog.actionTypes) {
            if (isThemeCatalogAction(action)) continue
            if (!AliasNluMatcher.isVoiceInvokable(action)) continue
            if (objectHitsDevice(text, actionTexts(action))) return true
        }
        for (signal in catalog.signals) {
            if (signal.id.contains("theme", ignoreCase = true)) continue
            val aliases = ArrayList<String>(signal.voiceAliasesRu.size + 1)
            aliases.add(signal.label)
            aliases.addAll(signal.voiceAliasesRu)
            if (objectHitsDevice(text, aliases)) return true
        }
        return false
    }

    /** Overlap on «режим» alone is not a device. «спорт» and «люк» are. */
    private fun objectHitsDevice(text: String, aliases: List<String>): Boolean {
        val spoken = contentTokens(text).filter { isSpecific(it) && !isThemeObjectWord(it) }
        if (spoken.isEmpty()) return false
        for (alias in aliases) {
            if (!aligns(text, alias)) continue
            val aliasTokens = contentTokens(alias)
            if (spoken.any { token -> aliasTokens.any { sameStem(it, token) } }) return true
        }
        return false
    }

    private fun isThemeCatalogAction(action: CatalogAction): Boolean {
        val type = action.actionType.orEmpty()
        return type == "set_hu_day_night_theme" ||
            type == "toggle_app_day_night_theme" ||
            type == "enable_head_unit_auto_theme"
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
        if (isWheelWord(left) && isWheelWord(right)) return true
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
        if (isPastTense(token)) {
            return wordMatches(token, ON_CUES) || wordMatches(token, OFF_CUES) || isCommandVerb(token)
        }
        if (isLiveCue(token, ON_CUES) || isLiveCue(token, OFF_CUES) || isCommandVerb(token)) return true
        if (token.startsWith("хоч") || token.startsWith("нуж") || token.startsWith("надо")) return true
        if (token == "стоит" || token.startsWith("стоил")) return true
        if (token.startsWith("став") || token.startsWith("дела") || token.startsWith("сдела")) return true
        if (token.startsWith("буд")) return true
        if (token.startsWith("вздум")) return true
        if (token.startsWith("трог") || token.startsWith("трон")) return true
        if (token.startsWith("тороп") || token.startsWith("потороп")) return true
        if (isHeatImperative(token)) return true
        if (token.startsWith("смей") || token.startsWith("смет") || token.startsWith("посме")) return true
        if (token.startsWith("дума") || token.startsWith("подума")) return true
        if (token.startsWith("спеш") || token.startsWith("поспеш")) return true
        return false
    }

    /**
     * «грей» / «подогревай» / «разогревай», not the noun «подогрев»
     * and not the state «подогревается».
     */
    private fun isHeatImperative(token: String): Boolean {
        if (isHeatingState(token)) return false
        if (token == "грей" || token == "греть" || token.startsWith("грейт")) return true
        if (token.startsWith("погрей") || token.startsWith("обогрей") ||
            token.startsWith("подогрей") || token.startsWith("согрей") ||
            token.startsWith("нагрей") || token.startsWith("прогрей") ||
            token.startsWith("разогрей")
        ) {
            return true
        }
        return isImperfectiveHeatVerb(token)
    }

    /** «подогревай» / «обогревать», not «подогрева» and not «подогрев». */
    private fun isImperfectiveHeatVerb(token: String): Boolean {
        val stems = arrayOf("подогрев", "обогрев", "согрев", "прогрев", "разогрев", "нагрев")
        for (stem in stems) {
            if (!token.startsWith(stem)) continue
            val rest = token.substring(stem.length)
            if (rest.startsWith("ай") || rest.startsWith("ать") || rest.startsWith("ают") ||
                rest.startsWith("ае") || rest.startsWith("аю") || rest.startsWith("айте") ||
                rest.startsWith("аем")
            ) {
                return true
            }
        }
        return false
    }

    /**
     * «греется» / «нагревается» / «подогревается» report state.
     * They are not commands. «подогревай» is the imperative.
     */
    private fun isHeatingState(token: String): Boolean {
        if (token.startsWith("греет") || token.startsWith("греют") || token.startsWith("грел")) {
            return true
        }
        if (token.startsWith("нагрет") || token.startsWith("подогрет") || token.startsWith("обогрет")) {
            return true
        }
        if (!token.endsWith("ся") && !token.endsWith("сь")) return false
        return token.startsWith("нагрев") || token.startsWith("подогрев") ||
            token.startsWith("обогрев") || token.startsWith("согрев") ||
            token.startsWith("прогрев") || token.startsWith("разогрев") ||
            token.startsWith("гре")
    }

    private fun isCancelWord(token: String): Boolean =
        token == "нет" || token == "неа" || token == "отмена" ||
            token.startsWith("отмен") || token == "отставь" || token.startsWith("отстав") ||
            token == "ничего" || token == "забудь" || token.startsWith("забудь") ||
            token == "отбой" || token == "хватит" || token == "стоп" ||
            token.startsWith("передум")

    /** «стоп» alone pauses media. Politeness around it is still that command. */
    private fun isBareMediaStop(words: List<String>): Boolean {
        val meaningful = words.filter { it !in DROP && it !in NEGATION_GLUE && it != "спасибо" }
        return meaningful.size == 1 && meaningful.first() == "стоп"
    }

    /**
     * Past «включил» / «выключила» / «отключили» and reflexive
     * «включился» / «выключилась» / «отключилось» / «включились» /
     * «переключилась».
     * Future «включится» ends with «тся» and is not this.
     * «вырубил» stays a live off-cue: it is the spoken command, not that report.
     * «-лась/-лось/-лись» is four letters past «выключи», so [wordMatches] does not see it.
     * «сменил» / «поменял» and «сменилась» / «поменялась» are reports.
     * «смени» and «поменяй» do not start with those past stems.
     */
    private fun isPastTense(token: String): Boolean {
        if (token.endsWith("тся") || token.endsWith("ться")) return false
        val stem = reflexivePastStem(token)
        val reported = stem.startsWith("включ") || stem.startsWith("выключ") ||
            stem.startsWith("отключ") || stem.startsWith("переключ") ||
            stem.startsWith("сменил") || stem.startsWith("поменял")
        if (!reported) return false
        if (stem.endsWith("ла") || stem.endsWith("ли") || stem.endsWith("ло")) return true
        return stem.endsWith("л") && stem.length >= 5
    }

    /** Reflexive past, including a verb that is not itself an on/off stem. */
    private fun isPastOrReflexive(token: String): Boolean {
        if (isPastTense(token)) return true
        if (token.endsWith("тся") || token.endsWith("ться")) return false
        return token.endsWith("лся") || token.endsWith("лась") ||
            token.endsWith("лось") || token.endsWith("лись")
    }

    /**
     * Status cues that are not «почему» / «зачем». They count only together with
     * a past or reflexive verb, so «опять включи» stays a command.
     */
    private fun hasLooseStatusCue(words: List<String>): Boolean {
        for (index in words.indices) {
            val token = words[index]
            if (token == "опять" || token == "че") return true
            if (token == "с" && words.getOrNull(index + 1) == "чего") return true
            if (token == "из" &&
                words.getOrNull(index + 1) == "за" &&
                words.getOrNull(index + 2) == "чего"
            ) {
                return true
            }
            if (token == "чего" && words.getOrNull(index + 1) == "это") return true
            if (token == "как" && words.getOrNull(index + 1) == "так") return true
        }
        return false
    }

    /** «-лся/-лась/-лось/-лись» → the plain past stem. «-тся» is not past. */
    private fun reflexivePastStem(token: String): String {
        if (token.endsWith("лся") || token.endsWith("лась") ||
            token.endsWith("лось") || token.endsWith("лись")
        ) {
            return token.dropLast(2)
        }
        return token
    }

    private fun isImperativeCue(token: String): Boolean = isFiniteImperative(token)

    /** «включи», not the infinitive «включать» and not the past «включил». */
    private fun isFiniteImperative(token: String): Boolean {
        if (isPastTense(token) || isInfinitive(token)) return false
        return isCommandVerb(token) || verbPolarity(token) != null
    }

    private fun isInfinitive(token: String): Boolean =
        token.endsWith("ть") || token.endsWith("ти") || token.endsWith("чь")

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
            if (token in CONTRAST_MARKERS) {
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
            if (isLeaveVerb(token)) {
                val forwardScan = readObject(tokens, index + 1, stopAtA = false)
                val forward = forwardScan.tokens.filter { isLeaveObject(it) }
                if (forward.isNotEmpty() && hasSeparatePositive(tokens, forward)) {
                    // «оставь подогрев сиденья, включи руль» drops the seat.
                    // «оставь подогрев сиденья, включи подогрев сиденья» names that
                    // seat again, so the seat is the command and is not dropped.
                    val later = tokens.subList(forwardScan.next, tokens.size)
                    val target = leaveTarget(forward, later)
                    if (target.isNotEmpty()) {
                        negated.addAll(target)
                        sawContrast = true
                    }
                    index = forwardScan.next
                    continue
                }
                val back = exclusionObjectBefore(tokens, index, phrase)
                if (back.isNotEmpty() && hasSeparatePositive(tokens, back)) {
                    negated.addAll(back)
                    sawContrast = true
                }
                index++
                continue
            }
            val letEnd = letLeaveEnd(tokens, index)
            if (letEnd != null) {
                val back = exclusionObjectBefore(tokens, index, phrase)
                if (back.isNotEmpty() && hasSeparatePositive(tokens, back)) {
                    negated.addAll(back)
                    sawContrast = true
                }
                index = letEnd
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
                val next = tokens.getOrNull(index + 1)
                val obj = readObject(tokens, index + 1, stopAtA = true)
                if (obj.foundA && obj.tokens.isNotEmpty()) {
                    negated.addAll(obj.tokens)
                    val pos = readObject(tokens, obj.next, stopAtA = false)
                    positive.addAll(pos.tokens)
                    sawContrast = true
                    index = pos.next
                    continue
                }
                // «не подогревай сиденье, включи руль» leaves the seat and keeps the wheel.
                // «не подогревай сиденье» has no later command and stays a hold.
                if (next != null && isHeatImperative(next)) {
                    val held = readObject(tokens, index + 1, stopAtA = false)
                    val seatHeld = held.tokens.filter { isSeatNoun(it) }
                    if (seatHeld.isNotEmpty() &&
                        hasSeparateDevice(tokens, seatHeld) &&
                        hasLaterPositiveCommand(tokens, held.next)
                    ) {
                        negated.addAll(seatHeld)
                        sawContrast = true
                        index = held.next
                        continue
                    }
                }
                val bareObject = next != null &&
                    !isNegationTarget(next) &&
                    !isCommandVerb(next) &&
                    verbPolarity(next) == null &&
                    !isLeaveVerb(next)
                if (bareObject && obj.tokens.isNotEmpty() && hasSeparatePositive(tokens, obj.tokens)) {
                    negated.addAll(obj.tokens)
                    sawContrast = true
                    index = obj.next
                    continue
                }
                // «сиденье не трогай» excludes the seat. «не подогревай» / «не торопись»
                // refuses the whole phrase; the noun before «не» stays in that refusal.
                val excludesObject = next != null && isNegationTarget(next) &&
                    !isHeatImperative(next) &&
                    !next.startsWith("тороп") &&
                    !next.startsWith("потороп")
                if (excludesObject) {
                    val back = exclusionObjectBefore(tokens, index, phrase)
                    if (back.isNotEmpty() && hasSeparatePositive(tokens, back)) {
                        negated.addAll(back)
                        sawContrast = true
                    }
                }
            }
            index++
        }
        if (sawContrast && positive.isEmpty()) {
            val covered = negationSpans(tokens)
            for (index in tokens.indices) {
                if (index in covered) continue
                val token = tokens[index]
                if (token in negated || token in CONTRAST_MARKERS || token in CONTRAST_FILLERS) continue
                if (token in CONJUNCTIONS || token in LET_LEAVE || token == "пусть") continue
                if (!keepObjectToken(token)) continue
                if (isCommandVerb(token) || verbPolarity(token) != null || isNegationTarget(token)) continue
                if (isLeaveVerb(token)) continue
                positive.add(token)
            }
        }
        return ContrastParts(negated, positive)
    }

    /**
     * The noun (and a heat/side modifier) sitting immediately before «не» / «оставь».
     * «подогрев руля сиденье не трогай» excludes only «сиденье».
     */
    private fun exclusionObjectBefore(tokens: List<String>, index: Int, phrase: String): List<String> {
        var back = index - 1
        while (back >= 0 && tokens[back] in NEGATION_GLUE) back--
        if (back < 0 || !isContrastObject(tokens[back])) return emptyList()
        val obj = ArrayList<String>()
        obj.add(tokens[back])
        back--
        while (back >= 0) {
            val token = tokens[back]
            if (token in HEAT_LINKS) {
                back--
                continue
            }
            if (isHeatWord(token) || sideFamily(token) != null || isSeatVentWord(token)) {
                // «выключи подогрев, сиденье оставь»: the heat word belongs to выключи.
                // «подогрев сиденья оставь» and «включи подогрев сиденье оставь» keep the seat.
                // «включи подогрев на сиденье, оставь» skips the preposition.
                if ((isHeatWord(token) || isSeatVentWord(token)) &&
                    verbOwns(tokens, back) &&
                    !seatStaysOnHeat(tokens, back, obj, phrase)
                ) {
                    break
                }
                obj.add(0, token)
                back--
                continue
            }
            break
        }
        return obj
    }

    /**
     * Genitive «сиденья» / «сидения», prepositional «кресле», and a nominative
     * glued to the heat word stay on that word, including after «выключи».
     * «выключи подогрев, сиденье оставь» peels the seat: the comma puts it on «оставь».
     */
    private fun seatStaysOnHeat(
        tokens: List<String>,
        heatIndex: Int,
        obj: List<String>,
        phrase: String,
    ): Boolean {
        if (obj.any { isGenitiveSeatForm(it) || isPrepositionalSeatForm(it) }) return true
        if (obj.none { isNominativeSeatForm(it) }) return false
        if (!commaPutsNominativeSeatOnLeave(phrase)) return true
        val verb = commandBefore(tokens, heatIndex) ?: return true
        return verbPolarity(verb) != false
    }

    /**
     * «выключи подогрев, сиденье оставь»: the seat is the leave object.
     * «выключи подогрев сиденье, оставь» keeps the seat on the heat command.
     */
    private fun commaPutsNominativeSeatOnLeave(phrase: String): Boolean {
        if (!phrase.contains(',') && !phrase.contains('，')) return false
        val parts = phrase.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size != 2) return false
        val left = spokenTokens(parts[0])
        val right = spokenTokens(parts[1])
        if (left.any { isSeatNoun(it) }) return false
        if (right.none { isNominativeSeatForm(it) }) return false
        if (right.none { isLeaveVerb(it) }) return false
        if (right.any { isWheelWord(it) || isGlassWord(it) || verbPolarity(it) != null }) return false
        return true
    }

    /** «в кресле» / «в сидении». Nominative «кресло» is a different form. */
    private fun isPrepositionalSeatForm(token: String): Boolean = when (token) {
        "кресле", "сидении", "сиденьи" -> true
        else -> false
    }

    private fun commandBefore(tokens: List<String>, index: Int): String? {
        var back = index - 1
        while (back >= 0 && tokens[back] in NEGATION_GLUE) back--
        return tokens.getOrNull(back)
    }

    /**
     * Heat glued to a seat is the seat being left, not a second heat command.
     * The same seat named again after «оставь» is reclaimed, not stripped.
     */
    private fun leaveTarget(forward: List<String>, later: List<String>): List<String> {
        val seat = forward.filter { isSeatNoun(it) || sideFamily(it) != null }
        val heat = forward.any { isHeatWord(it) || isSeatVentWord(it) }
        if (seat.isNotEmpty() && heat && reclaimsSameSeat(forward, later)) return emptyList()
        if (seat.isNotEmpty() && heat) return seat
        return forward
    }

    /** «оставь подогрев сиденья, включи подогрев сиденья» names one seat twice. */
    private fun reclaimsSameSeat(left: List<String>, later: List<String>): Boolean {
        if (left.none { isSeatNoun(it) } || later.none { isSeatNoun(it) }) return false
        val leftSides = left.mapNotNull { sideFamily(it) }.toSet()
        val rightSides = later.mapNotNull { sideFamily(it) }.toSet()
        return leftSides == rightSides
    }

    /**
     * «оставь подогрев сиденья пассажира, включи подогрев сиденья» names two seats.
     * Ask which one. The same seat on both sides is still that seat.
     * «оставь подогрев сиденья, включи руль» names no second seat.
     */
    internal fun differentSeatLeave(phrase: String): Boolean {
        val tokens = spokenTokens(phrase)
        val leaveAt = tokens.indexOfFirst { isLeaveVerb(it) }
        if (leaveAt < 0) return false
        val commandAt = (leaveAt + 1 until tokens.size).firstOrNull { index ->
            isFiniteImperative(tokens[index])
        } ?: return false
        val left = tokens.subList(leaveAt + 1, commandAt)
        val right = tokens.subList(commandAt + 1, tokens.size)
        if (left.none { isSeatNoun(it) } || right.none { isSeatNoun(it) }) return false
        val leftSides = left.mapNotNull { sideFamily(it) }.toSet()
        val rightSides = right.mapNotNull { sideFamily(it) }.toSet()
        return leftSides != rightSides
    }

    /**
     * «оставь подогрев сиденья, включи подогрев» left a seat and named no wheel.
     * Bare heat must not fall through to the steering wheel.
     */
    internal fun bareHeatAfterSeatLeave(phrase: String): Boolean {
        // «выключи подогрев, сиденье оставь» is the wheel. The comma already
        // peeled the seat onto «оставь».
        if (commaPutsNominativeSeatOnLeave(phrase)) return false
        val parts = contrastParts(phrase)
        if (parts.negated.none { isSeatNoun(it) || sideFamily(it) != null }) return false
        if (spokenTokens(phrase).any { isWheelWord(it) }) return false
        if (parts.positive.isEmpty()) return false
        if (parts.positive.any {
                isSeatNoun(it) || isWheelWord(it) || isGlassWord(it) ||
                    isFanWord(it) || isSeatVentWord(it)
            }
        ) {
            return false
        }
        return parts.positive.all { isHeatWord(it) }
    }

    /**
     * Another device is still commanded, so the exclusion is a contrast.
     * A second «подогрев» after «оставь подогрев сиденья» counts.
     * «не включай руль» does not: that wheel is itself under «не».
     */
    private fun hasSeparatePositive(tokens: List<String>, excluded: List<String>): Boolean {
        val covered = negationSpans(tokens)
        val pending = excluded.toMutableList()
        for (index in tokens.indices) {
            val token = tokens[index]
            val at = pending.indexOf(token)
            if (at >= 0) {
                pending.removeAt(at)
                continue
            }
            if (index in covered) continue
            if (isContrastObject(token)) return true
        }
        return false
    }

    /**
     * Tokens under «не» / «ни»: the verb and its object, up to the next «не»
     * or a finite command that is not itself the negated verb.
     */
    private fun negationSpans(tokens: List<String>): Set<Int> {
        val covered = HashSet<Int>()
        var index = 0
        while (index < tokens.size) {
            if (tokens[index] != "не" && tokens[index] != "ни") {
                index++
                continue
            }
            covered.add(index)
            var look = index + 1
            while (look < tokens.size && tokens[look] in NEGATION_GLUE) {
                covered.add(look)
                look++
            }
            if (look >= tokens.size) break
            covered.add(look)
            look++
            while (look < tokens.size) {
                val token = tokens[look]
                if (token == "не" || token == "ни" || token in CONJUNCTIONS) break
                if (isFiniteImperative(token)) break
                covered.add(look)
                look++
            }
            index = look
        }
        return covered
    }

    /** A seat, wheel, fan, glass, or music noun — not the heat verb «подогревай». */
    private fun hasSeparateDevice(tokens: List<String>, excluded: List<String>): Boolean {
        val skip = excluded.toSet()
        return tokens.any { token ->
            token !in skip && isDeviceNoun(token)
        }
    }

    private fun isDeviceNoun(token: String): Boolean =
        isSeatNoun(token) || isWheelWord(token) || isFanWord(token) ||
            isGlassWord(token) || token.startsWith("музык")

    /**
     * A finite command after [from] that is not itself under «не».
     * «не подогревай сиденье, включи руль» counts. «не включай руль» does not.
     * An infinitive («включать») is not a command.
     */
    private fun hasLaterPositiveCommand(tokens: List<String>, from: Int): Boolean {
        var index = from
        var negated = false
        while (index < tokens.size) {
            val token = tokens[index]
            if (token == "не" || token == "ни") {
                negated = true
                index++
                continue
            }
            if (token in CONJUNCTIONS) {
                negated = false
                index++
                continue
            }
            if (isFiniteImperative(token)) {
                if (!negated) return true
                negated = false
            }
            index++
        }
        return false
    }

    private fun isContrastObject(token: String): Boolean =
        isSeatNoun(token) || isWheelWord(token) || isFanWord(token) ||
            isGlassWord(token) || isHeatWord(token) || isSeatVentWord(token) ||
            token.startsWith("музык")

    private fun isLeaveObject(token: String): Boolean =
        isContrastObject(token) || sideFamily(token) != null

    /** The heat or vent word sits on a command verb («выключи подогрев»). */
    private fun verbOwns(tokens: List<String>, index: Int): Boolean {
        var back = index - 1
        while (back >= 0 && tokens[back] in NEGATION_GLUE) back--
        if (back < 0) return false
        return verbPolarity(tokens[back]) != null || isCommandVerb(tokens[back])
    }

    /**
     * «пусть так» / «пусть остаётся» / «пусть будет как есть».
     * A following command verb is a new clause, not this leave.
     */
    private fun letLeaveEnd(tokens: List<String>, index: Int): Int? {
        if (!isLetWord(tokens.getOrNull(index).orEmpty())) return null
        var cursor = index + 1
        var saw = false
        while (cursor < tokens.size) {
            val token = tokens[cursor]
            if (token in CONJUNCTIONS || verbPolarity(token) != null ||
                isCommandVerb(token) || isLeaveVerb(token)
            ) {
                break
            }
            if (token in LET_LEAVE || token in NEGATION_GLUE || token in DROP || token in CONTRAST_FILLERS) {
                saw = true
                cursor++
                continue
            }
            return null
        }
        return if (saw) cursor else null
    }

    private fun spokenTokens(phrase: String): List<String> =
        TextNormalizer.normalize(phrase).split(' ').filter { it.isNotEmpty() }

    private fun isThemeWord(token: String): Boolean =
        token.startsWith("автотем") || token in THEME_NOUNS

    private fun isAutoThemeCue(token: String): Boolean =
        token == "авто" || token.startsWith("автотем")

    private fun isDarkThemeWord(token: String): Boolean =
        token.startsWith("ноч") || token.startsWith("темн")

    private fun isLightThemeWord(token: String): Boolean =
        token == "день" || token == "дня" || token.startsWith("днев") || token.startsWith("светл")

    private fun isSpokenThemeMode(token: String): Boolean =
        isDarkThemeWord(token) || isLightThemeWord(token)

    private fun activeWheelMention(phrase: String): Boolean {
        val negated = contrastNegatedTokens(phrase)
        return spokenTokens(phrase).any { isWheelWord(it) && it !in negated }
    }

    private fun reasonIndex(words: List<String>): Int {
        for (index in words.indices) {
            val token = words[index]
            if (token in REASON_WORDS) return index
            if (token == "для" && words.getOrNull(index + 1) == "чего") return index
        }
        return -1
    }

    private fun isLeaveVerb(token: String): Boolean =
        (token.startsWith("оставь") || token.startsWith("остав")) && !token.startsWith("останов")

    private fun readObject(tokens: List<String>, from: Int, stopAtA: Boolean): ObjectScan {
        val obj = ArrayList<String>()
        var cursor = from
        while (cursor < tokens.size) {
            val token = tokens[cursor]
            if (stopAtA && token == "а") {
                return ObjectScan(obj, cursor + 1, foundA = true)
            }
            if (token in CONJUNCTIONS || token in CONTRAST_MARKERS || token == "не") break
            if (isLeaveVerb(token)) break
            if (verbPolarity(token) != null) break
            if (token in CONTRAST_FILLERS) {
                cursor++
                continue
            }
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
        // «только не X» is the same exclusion without «а».
        return back >= 0 && tokens[back] in TRAILING_NEGATION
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

    private val REASON_WORDS = setOf("зачем", "почему", "отчего", "когда")

    private val LET_LEAVE = setOf(
        "так",
        "остается",
        "остаются",
        "останется",
        "оставайся",
        "будет",
        "будут",
        "как",
        "есть",
        "было",
    )

    /** Agreement around «оставь» / «пускай»: «да», «ладно», «всё», «нет». */
    private val LEAVE_FILLERS = setOf(
        "да",
        "ладно",
        "хорошо",
        "все",
        "нет",
        "неа",
    )

    private val TRAILING_NEGATION = setOf("а", "но", "и", "только")

    private val CONTRAST_MARKERS = setOf("без", "кроме", "вместо")

    private val CONTRAST_FILLERS = setOf("только")

    /** «подогрев на сиденье» — the preposition is not a new object. */
    private val HEAT_LINKS = setOf("на", "в", "во")

    private val ANAPHORA = setOf(
        "его",
        "ее",
        "её",
        "их",
        "это",
        "этот",
        "эта",
        "эту",
        "этом",
        "него",
        "нее",
        "неё",
        "них",
    )

    private val THEME_NOUNS = setOf(
        "тема",
        "темы",
        "теме",
        "тему",
        "темой",
        "темою",
        "темах",
        "темам",
        "темами",
    )

    private val CANCEL_TAIL = setOf(
        "нет",
        "неа",
        "отмена",
        "отменить",
        "отмени",
        "отставь",
        "спасибо",
        "пожалуйста",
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

    /** «поставь музыку» / «сделай климат» name a device the same way «включи» does. */
    private val SET_CUES = listOf(
        "поставь",
        "поставить",
        "сделай",
        "сделать",
    )

    private val CLOSE_CUES = listOf(
        "закрой",
        "закрыть",
    )

    private val VERB_STEMS = COMMAND_CUES + ON_CUES + OFF_CUES + OPEN_CUES + CLOSE_CUES
}
