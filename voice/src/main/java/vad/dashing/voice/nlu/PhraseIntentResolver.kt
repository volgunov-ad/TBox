package vad.dashing.voice.nlu

import vad.dashing.voice.api.ApiCatalog
import vad.dashing.voice.api.AutomationSummary
import vad.dashing.voice.api.CatalogAction
import vad.dashing.voice.api.CatalogSignal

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
        if (CommandMatch.isUserCancel(phrase) || CommandMatch.refusesNegatedDriveMode(phrase)) {
            return Resolved(VoiceIntent.Clarify(CommandMatch.NEGATION_HOLD), SOURCE_ALIAS)
        }
        if (CommandMatch.ambiguousHeatLeave(phrase)) {
            return Resolved(VoiceIntent.Clarify(CommandMatch.HEAT_CLARIFY), SOURCE_ALIAS)
        }
        if (CommandMatch.differentSeatLeave(phrase)) {
            return Resolved(VoiceIntent.Clarify(SeatGate.CLARIFY), SOURCE_ALIAS)
        }
        if (CommandMatch.bareHeatAfterSeatLeave(phrase)) {
            return Resolved(VoiceIntent.Clarify(CommandMatch.HEAT_CLARIFY), SOURCE_ALIAS)
        }
        runningLightsQuery(phrase, catalog)?.let { return Resolved(it, SOURCE_ALIAS) }
        themeIntent(phrase, catalog)?.let { return Resolved(it, SOURCE_ALIAS) }
        negatedHeatQuery(phrase, catalog)?.let { return Resolved(it, SOURCE_ALIAS) }
        seatIntent(phrase, catalog)?.let { return Resolved(it, SOURCE_ALIAS) }
        statusInquiry(phrase, catalog)?.let { return Resolved(it, SOURCE_ALIAS) }
        contrastWheel(phrase, catalog)?.let { return Resolved(it, SOURCE_ALIAS) }
        bareCabinHeat(phrase, catalog)?.let { return Resolved(it, SOURCE_ALIAS) }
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

    /**
     * «включи руль а не сиденье» names the wheel without the heat word.
     * Alias overlap then stays under the score floor, so the contrast picks the wheel.
     */
    private fun contrastWheel(phrase: String, catalog: ApiCatalog): VoiceIntent? {
        if (!CommandMatch.positiveWheelContrast(phrase)) return null
        if (CommandMatch.isNegatedCommand(phrase) ||
            CommandMatch.isStatusInquiry(phrase) ||
            CommandMatch.isUserCancel(phrase)
        ) {
            return null
        }
        val steer = catalog.actionTypes.firstOrNull { action ->
            AliasNluMatcher.isVoiceInvokable(action) && isSteeringHeat(action)
        } ?: return null
        return VoiceIntent.InvokeAction(steer, matchedAlias = "руль", score = 900)
    }

    /**
     * «включи обогрев» / «выключи обогрев» is the steering wheel when the
     * catalog has one. A seat word or a level stays on the seat path.
     */
    private fun bareCabinHeat(phrase: String, catalog: ApiCatalog): VoiceIntent? {
        if (!CommandMatch.isBareCabinHeat(phrase)) return null
        val steer = catalog.actionTypes.firstOrNull { action ->
            AliasNluMatcher.isVoiceInvokable(action) && isSteeringHeat(action)
        } ?: return null
        return VoiceIntent.InvokeAction(steer, matchedAlias = "обогрев", score = 900)
    }

    private fun isSteeringHeat(action: CatalogAction): Boolean {
        val id = action.signalId?.lowercase().orEmpty()
        if (id.contains("steering") && id.contains("heat")) return true
        val text = listOfNotNull(action.label).plus(action.voiceAliasesRu).joinToString(" ")
        val tokens = TextNormalizer.normalize(text).split(' ')
        val wheel = tokens.any { it.startsWith("рул") }
        val heat = tokens.any { CommandMatch.isHeatWord(it) }
        return wheel && heat
    }

    /**
     * «авто тема» / «автотема» enables auto theme.
     * «смени тему» and «тема приложения» toggle the app theme,
     * including «смени тему приложения на тёмную».
     * «тема гу» and «ночная тема» set the head-unit theme.
     * «переключи тему гу» stays on that path even without день/ночь.
     * «выключи ночную/дневную тему» does not set that mode.
     * «сейчас ночная тема?» reads the theme.
     * «выключи авто тему» does not enable auto theme.
     * «включи спорт режим» / «климат» after that dismissal is that device, not dark.
     * «зачем ночная тема, спорт режим» and «зачем ночная тема, включи спорт» are that mode.
     * «зачем ночная тема, включи люк» / «поставь музыку» / «сделай климат» are that device.
     * A bare «включи» / «включи её» stays the theme. «не спорт» and «тема и спорт» hold.
     */
    private fun themeIntent(phrase: String, catalog: ApiCatalog): VoiceIntent? {
        if (!CommandMatch.mentionsThemeWord(phrase)) {
            // «отключи ночной режим» names no «тема» and must not write a mode.
            // «включи музыку» after that dismissal is the music command.
            if (CommandMatch.rejectsNamedThemeWrite(phrase) &&
                !CommandMatch.finiteCommandSkipsTheme(phrase, catalog)
            ) {
                return VoiceIntent.Clarify(CommandMatch.NEGATION_HOLD)
            }
            return null
        }
        if (CommandMatch.isThemeStatusQuestion(phrase)) {
            val signal = catalog.signals.firstOrNull { it.id == "app_theme" }
                ?: catalog.signals.firstOrNull { it.id == "app_theme_mode" }
            if (signal != null) {
                return VoiceIntent.QuerySignal(signal, matchedAlias = "тема", score = 900)
            }
            return VoiceIntent.Clarify(CommandMatch.NEGATION_HOLD)
        }
        if (CommandMatch.mentionsTheme(phrase)) {
            if (CommandMatch.isNegatedCommand(phrase) ||
                CommandMatch.isStatusInquiry(phrase) ||
                CommandMatch.isUserCancel(phrase)
            ) {
                return null
            }
            if (CommandMatch.binaryOn(phrase) == false) {
                return VoiceIntent.Clarify(CommandMatch.NEGATION_HOLD)
            }
            val action = catalog.actionTypes.firstOrNull { candidate ->
                candidate.actionType == "enable_head_unit_auto_theme" &&
                    AliasNluMatcher.isVoiceInvokable(candidate)
            } ?: return null
            return VoiceIntent.InvokeAction(action, matchedAlias = "автотема", score = 900)
        }
        if (CommandMatch.rejectsNamedThemeWrite(phrase)) {
            // «зачем ночная тема, включи спорт» names the mode. A later «включи люк»
            // after a real dismiss still belongs to that device.
            if (CommandMatch.themeQuestionDriveTail(phrase) != CommandMatch.DriveTail.None) {
                return themeQuestionTail(phrase, catalog)
            }
            if (CommandMatch.finiteCommandSkipsTheme(phrase, catalog)) return null
            return themeQuestionTail(phrase, catalog)
        }
        if (CommandMatch.isNegatedCommand(phrase) ||
            CommandMatch.isStatusInquiry(phrase) ||
            CommandMatch.isUserCancel(phrase)
        ) {
            return null
        }
        // «зачем ночная тема, включи люк» is the sunroof. A bare «включи» stays the theme.
        if (CommandMatch.skipsHuThemeForDeviceCommand(phrase)) {
            val device = CommandMatch.themeQuestionDevice(phrase, catalog) ?: return null
            return VoiceIntent.InvokeAction(
                device,
                matchedAlias = device.label.orEmpty(),
                score = 900,
            )
        }
        if (CommandMatch.isHuDayNightPhrase(phrase)) {
            val action = catalog.actionTypes.firstOrNull { candidate ->
                candidate.actionType == "set_hu_day_night_theme"
            } ?: return null
            return VoiceIntent.InvokeAction(action, matchedAlias = "тема гу", score = 900)
        }
        if (CommandMatch.isAppThemePhrase(phrase)) {
            val action = catalog.actionTypes.firstOrNull { candidate ->
                candidate.actionType == "toggle_app_day_night_theme" &&
                    AliasNluMatcher.isVoiceInvokable(candidate)
            } ?: return null
            return VoiceIntent.InvokeAction(action, matchedAlias = "тема", score = 900)
        }
        return null
    }

    /**
     * «зачем ночная тема, спорт режим», «зачем ночная тема, включи эко»,
     * and «зачем выключать ночную тему, спорт режим» name one drive mode.
     * «не спорт» and «тема и спорт» do not.
     * The mode comes from the catalog `voiceAliasesRu` list.
     */
    private fun themeQuestionTail(phrase: String, catalog: ApiCatalog): VoiceIntent =
        when (CommandMatch.themeQuestionDriveTail(phrase)) {
            CommandMatch.DriveTail.Unique ->
                driveActionForQuestionTail(phrase, catalog)
                    ?: VoiceIntent.Clarify(CommandMatch.DRIVE_CLARIFY)
            CommandMatch.DriveTail.Ambiguous ->
                VoiceIntent.Clarify(CommandMatch.DRIVE_CLARIFY)
            CommandMatch.DriveTail.Refused,
            CommandMatch.DriveTail.None ->
                VoiceIntent.Clarify(CommandMatch.NEGATION_HOLD)
        }

    /**
     * One spoken mode selects the drive action whose alias names it.
     * A second drive action (6DCT) loses when its alias does not name that mode.
     */
    private fun driveActionForQuestionTail(phrase: String, catalog: ApiCatalog): VoiceIntent? {
        val normalized = TextNormalizer.normalize(phrase)
        var bestAction: CatalogAction? = null
        var bestAlias = ""
        var bestScore = -1
        for (action in catalog.actionTypes) {
            if (!AliasNluMatcher.isVoiceInvokable(action) || !CommandMatch.isDriveMode(action)) {
                continue
            }
            val aliases = ArrayList<String>(action.voiceAliasesRu.size + 1)
            action.label?.let { aliases.add(it) }
            aliases.addAll(action.voiceAliasesRu)
            for (alias in aliases) {
                if (!CommandMatch.allowsInvokeAlias(action, phrase, alias) &&
                    !CommandMatch.driveQuestionAliasNamesMode(action, phrase, alias)
                ) {
                    continue
                }
                val normAlias = TextNormalizer.normalize(alias)
                if (normAlias.isEmpty()) continue
                var score = normAlias.length
                if (normalized.contains(normAlias)) score += 1000
                if (score > bestScore) {
                    bestScore = score
                    bestAction = action
                    bestAlias = normAlias
                }
            }
        }
        val action = bestAction ?: return null
        return VoiceIntent.InvokeAction(action, matchedAlias = bestAlias, score = 900)
    }

    /**
     * «выключи дневные ходовые» names the DRL signal even without «огни».
     * «дневной свет» has no «ходовые» and stays the headlights.
     * A later «выключи музыку» is that command, not this read.
     */
    private fun runningLightsQuery(phrase: String, catalog: ApiCatalog): VoiceIntent? {
        if (CommandMatch.mentionsThemeWord(phrase)) return null
        val tokens = TextNormalizer.normalize(phrase).split(' ').filter { it.isNotEmpty() }
        val running = tokens.any { it.startsWith("ходов") } && tokens.any { it.startsWith("днев") }
        if (!running) return null
        if (CommandMatch.laterCommandLeavesRunningLights(phrase, catalog)) return null
        val signal = catalog.signals.firstOrNull { it.id == "drl" } ?: return null
        return VoiceIntent.QuerySignal(signal, matchedAlias = "ходовые", score = 900)
    }

    /**
     * «не подогревай руль» / «не разогревай сиденье» / «не торопись включать …»
     * read the device. They do not write it.
     */
    private fun negatedHeatQuery(phrase: String, catalog: ApiCatalog): VoiceIntent? {
        if (!CommandMatch.isNegatedHeatHold(phrase)) return null
        val tokens = TextNormalizer.normalize(phrase).split(' ').filter { it.isNotEmpty() }
        val seat = tokens.any { it.startsWith("сиден") || it.startsWith("кресл") }
        val wheel = tokens.any { token ->
            token.startsWith("рул") &&
                !token.startsWith("рулон") &&
                !token.startsWith("рулет") &&
                token.length <= 6
        }
        if (wheel && !seat) {
            val signal = catalog.signals.firstOrNull { it.id == "steering_wheel_heat" }
                ?: catalog.signals.firstOrNull { candidate ->
                    val text = TextNormalizer.normalize(
                        listOf(candidate.label).plus(candidate.voiceAliasesRu).joinToString(" "),
                    )
                    text.contains("рул")
                }
                ?: return null
            return VoiceIntent.QuerySignal(signal, matchedAlias = "heat", score = 800)
        }
        if (seat || SeatGate.mentionsSeat(phrase)) {
            val choice = SeatGate.choose(phrase, catalog)
            if (SeatGate.sidesOf(phrase).any() && choice !is SeatGate.Choice.Unique) {
                return VoiceIntent.Clarify(SeatGate.CLARIFY)
            }
            val action = (choice as? SeatGate.Choice.Unique)?.action ?: driverSeat(catalog)
                ?: return VoiceIntent.Clarify(CommandMatch.NEGATION_HOLD)
            return seatQuery(action, catalog)
        }
        return null
    }

    private fun driverSeat(catalog: ApiCatalog): CatalogAction? =
        catalog.actionTypes.firstOrNull { action ->
            if (!SeatGate.isSeat(action)) return@firstOrNull false
            val sides = SeatGate.actionSides(action)
            sides.left && sides.front && !sides.right && !sides.rear
        }

    /**
     * Seat heat is chosen by side, not by the generic «подогрев сиденья» alias.
     * Questions and a bare noun (with or without a side) read the seat.
     * A named side with a level or «включи» is written. Negation does not write.
     * «не подогрев … а руля» leaves the seat and lets the contrast target match.
     * «включи сиденье» without heat or vent asks which seat.
     */
    private fun seatIntent(phrase: String, catalog: ApiCatalog): VoiceIntent? {
        if (CommandMatch.bareSeatCommand(phrase)) {
            return VoiceIntent.Clarify(SeatGate.CLARIFY)
        }
        if (CommandMatch.seatObjectNegated(phrase)) return null
        if (!SeatGate.mentionsSeat(phrase)) return null
        if (CommandMatch.isNegatedCommand(phrase)) {
            return VoiceIntent.Clarify(CommandMatch.NEGATION_HOLD)
        }
        val choice = SeatGate.choose(phrase, catalog)
        val inquiry = CommandMatch.isStatusInquiry(phrase)
        val read = inquiry || CommandMatch.blocksSeatWrite(phrase)
        return when (choice) {
            is SeatGate.Choice.Unique -> {
                val action = choice.action
                if (!AliasNluMatcher.isVoiceInvokable(action)) return null
                if (read) seatQuery(action, catalog) else {
                    VoiceIntent.InvokeAction(action, matchedAlias = "seat", score = 900)
                }
            }
            SeatGate.Choice.Ambiguous -> VoiceIntent.Clarify(SeatGate.CLARIFY)
            SeatGate.Choice.None ->
                if (SeatGate.sidesOf(phrase).any() || inquiry) {
                    VoiceIntent.Clarify(SeatGate.CLARIFY)
                } else {
                    null
                }
        }
    }

    /**
     * A past report whose object is only inside a longer label
     * («стабилизация отключилась» vs «Отключение ESP (стабилизация)»).
     * A tie (two heaters sharing «подогрев») stays on the alias path.
     */
    private fun statusInquiry(phrase: String, catalog: ApiCatalog): VoiceIntent? {
        if (!CommandMatch.isStatusInquiry(phrase) || !CommandMatch.hasPastReport(phrase)) return null
        val spoken = CommandMatch.statusContentTokens(phrase)
        if (spoken.isEmpty()) return null
        var best: CatalogSignal? = null
        var bestScore = 0
        var tie = false
        for (signal in catalog.signals) {
            val text = TextNormalizer.normalize(
                listOf(signal.label).plus(signal.voiceAliasesRu).joinToString(" "),
            )
            val tokens = text.split(' ').filter { it.length >= 4 }
            val score = spoken.count { word -> tokens.any { CommandMatch.sameStem(it, word) } }
            if (score == 0) continue
            if (score > bestScore) {
                best = signal
                bestScore = score
                tie = false
            } else if (score == bestScore && best?.id != signal.id) {
                tie = true
            }
        }
        if (best == null || tie) return null
        return VoiceIntent.QuerySignal(best, matchedAlias = "status", score = 800)
    }

    private fun seatQuery(action: CatalogAction, catalog: ApiCatalog): VoiceIntent {
        val signalId = action.signalId
        val signal = catalog.signals.firstOrNull { it.id == signalId }
        return if (signal != null) {
            VoiceIntent.QuerySignal(signal, matchedAlias = "seat", score = 800)
        } else {
            VoiceIntent.Clarify(SeatGate.CLARIFY)
        }
    }

    const val SOURCE_ALIAS = "alias"
    const val SOURCE_LOCAL = "local"
}
