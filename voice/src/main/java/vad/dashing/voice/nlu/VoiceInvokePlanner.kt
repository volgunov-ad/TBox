package vad.dashing.voice.nlu

import org.json.JSONObject
import vad.dashing.voice.api.ApiCatalog
import vad.dashing.voice.api.CatalogAction
import vad.dashing.voice.api.CatalogWriteSchema
import vad.dashing.voice.api.InvokeActionPayloadBuilder
import vad.dashing.voice.api.SignalReading

/**
 * Turns a matched [CatalogAction] + spoken phrase into an invoke payload,
 * optionally after reading the linked signal (relative adjust).
 */
object VoiceInvokePlanner {
    sealed class Plan {
        data class Immediate(val payload: JSONObject) : Plan()

        data class NeedsSignal(
            val signalId: String,
            val apply: (SignalReading) -> Result<JSONObject>,
        ) : Plan()

        data class Fail(val message: String) : Plan()
    }

    fun plan(
        phrase: String,
        action: CatalogAction,
        catalog: ApiCatalog,
        slotOverride: VoiceSlotParser.Slot? = null,
    ): Plan {
        if (CommandMatch.isDriveMode(action) && CommandMatch.negatedDriveMode(phrase)) {
            return Plan.Fail(CommandMatch.NEGATION_HOLD)
        }
        if (CommandMatch.rejectsDrivePhrase(action, phrase)) {
            return Plan.Fail(CommandMatch.DRIVE_CLARIFY)
        }
        if (CommandMatch.ambiguousHeatLeave(phrase)) {
            return Plan.Fail(CommandMatch.HEAT_CLARIFY)
        }
        if (CommandMatch.differentSeatLeave(phrase)) {
            return Plan.Fail(SeatGate.CLARIFY)
        }
        if (CommandMatch.bareHeatAfterSeatLeave(phrase)) {
            return Plan.Fail(CommandMatch.HEAT_CLARIFY)
        }
        if (action.actionType == "enable_head_unit_auto_theme" &&
            (!CommandMatch.mentionsTheme(phrase) || CommandMatch.binaryOn(phrase) == false)
        ) {
            return Plan.Fail(CommandMatch.NEGATION_HOLD)
        }
        if (action.actionType == "toggle_app_day_night_theme" &&
            (CommandMatch.rejectsNamedThemeWrite(phrase) ||
                CommandMatch.isHuDayNightPhrase(phrase) ||
                CommandMatch.isStatusInquiry(phrase))
        ) {
            return Plan.Fail(CommandMatch.NEGATION_HOLD)
        }
        if (action.actionType == "set_hu_day_night_theme") {
            if (CommandMatch.isAppThemePhrase(phrase) ||
                CommandMatch.isThemeStatusQuestion(phrase) ||
                CommandMatch.isStatusInquiry(phrase) ||
                CommandMatch.rejectsNamedThemeWrite(phrase) ||
                CommandMatch.skipsHuThemeForDeviceCommand(phrase)
            ) {
                return Plan.Fail(CommandMatch.NEGATION_HOLD)
            }
            val mode = CommandMatch.huDayNightValue(phrase)
                ?: return Plan.Fail("Уточните: дневная или ночная тема")
            val type = action.actionType
            return Plan.Immediate(InvokeActionPayloadBuilder.buildBuiltin(type, stringValue = mode))
        }
        if (CommandMatch.isSteeringHeat(action) && CommandMatch.rejectsWheelTarget(phrase)) {
            return Plan.Fail(CommandMatch.NEGATION_HOLD)
        }
        if (!InvokeActionPayloadBuilder.needsValue(action)) {
            return InvokeActionPayloadBuilder.build(action).fold(
                onSuccess = { Plan.Immediate(it) },
                onFailure = { Plan.Fail(it.message ?: "Нельзя вызвать действие") },
            )
        }

        if (CommandMatch.contrastRejects(action, phrase)) {
            return Plan.Fail(CommandMatch.NEGATION_HOLD)
        }
        // «оставь сиденье, включи руль»: model off must not become heat_1 via «включи».
        if (SeatGate.isSeat(action) && CommandMatch.seatObjectNegated(phrase)) {
            return Plan.Fail(CommandMatch.SEAT_HOLD)
        }
        if (CommandMatch.isUserCancel(phrase) ||
            CommandMatch.isNegatedCommand(phrase) ||
            CommandMatch.isStatusInquiry(phrase)
        ) {
            return Plan.Fail(CommandMatch.NEGATION_HOLD)
        }
        if (SeatGate.isSeat(action) && CommandMatch.rejectsSeatTarget(phrase)) {
            return Plan.Fail(CommandMatch.SEAT_HOLD)
        }

        val write = action.write
            ?: return Plan.Fail("У действия нет схемы записи")
        if (RelativeAdjustSolver.hasSeatModes(write) && CommandMatch.blocksSeatWrite(phrase)) {
            return Plan.Fail(CommandMatch.SEAT_HOLD)
        }
        if (CommandMatch.featureNegated(action, phrase)) {
            return Plan.Fail(CommandMatch.NEGATION_HOLD)
        }
        val slot = slotOverride ?: VoiceSlotParser.parse(phrase)
        if (slot is VoiceSlotParser.Slot.RepeatLast) {
            return Plan.Fail("Нет предыдущей настройки для «ещё»")
        }

        val numberSlot = if (slotOverride != null) slot else preferAbsoluteNumber(phrase, slot)
        return when (write.kind) {
            CatalogWriteSchema.KIND_BINARY -> planBinary(action, write, slot, phrase)
            CatalogWriteSchema.KIND_PULSE -> planPulse(action, write, slot)
            CatalogWriteSchema.KIND_NUMBER -> {
                val slotted = if (
                    numberSlot is VoiceSlotParser.Slot.None &&
                    VoiceSlotParser.hasExtreme(phrase)
                ) {
                    val normalized = TextNormalizer.normalize(phrase)
                    val useMin = normalized.contains("минимум") || normalized.contains("минимальн")
                    val bound = if (useMin) write.min else write.max
                    if (bound != null) VoiceSlotParser.Slot.AbsoluteNumber(bound) else numberSlot
                } else {
                    numberSlot
                }
                planNumber(action, write, slotted, catalog)
            }
            CatalogWriteSchema.KIND_OPTIONS -> planOptions(action, write, slot, catalog, phrase)
            else -> Plan.Fail("Неизвестный kind записи: ${write.kind}")
        }
    }

    /**
     * «включи обдув на три» has both a binary cue and a number.
     * Number-kind writes take the number; binary/options keep the cue.
     */
    private fun preferAbsoluteNumber(phrase: String, slot: VoiceSlotParser.Slot): VoiceSlotParser.Slot {
        if (slot !is VoiceSlotParser.Slot.Binary && slot !is VoiceSlotParser.Slot.Pulse) return slot
        val number = VoiceSlotParser.extractAbsoluteNumber(phrase) ?: return slot
        return VoiceSlotParser.Slot.AbsoluteNumber(number)
    }

    fun linkedSignalId(action: CatalogAction): String? {
        action.signalId?.takeIf { it.isNotBlank() }?.let { return it }
        return when (action.actionType) {
            "set_media_volume" -> "hu_media_volume"
            "set_hu_screen_brightness" -> "hu_screen_brightness"
            "wifi_set_enabled" -> "wifi_enabled"
            else -> null
        }
    }

    /**
     * Action aliases plus the linked signal. Headlights say «свет» on the
     * action and «свет фар» on the signal.
     */
    private fun commandTexts(action: CatalogAction, catalog: ApiCatalog): List<String> {
        val texts = ArrayList<String>()
        texts.addAll(CommandMatch.actionTexts(action))
        val signalId = linkedSignalId(action) ?: return texts
        catalog.signals.firstOrNull { it.id == signalId }?.let { signal ->
            texts.add(signal.label)
            texts.addAll(signal.voiceAliasesRu)
        }
        return texts
    }

    private fun planBinary(
        action: CatalogAction,
        write: CatalogWriteSchema,
        slot: VoiceSlotParser.Slot,
        phrase: String,
    ): Plan {
        if (CommandMatch.featureNegated(action, phrase)) {
            return Plan.Fail(CommandMatch.NEGATION_HOLD)
        }
        // A model on/off must not override a negation, a question, or a cancel.
        if (CommandMatch.isNegatedCommand(phrase) ||
            CommandMatch.isStatusInquiry(phrase) ||
            CommandMatch.isUserCancel(phrase)
        ) {
            return Plan.Fail(CommandMatch.NEGATION_HOLD)
        }
        if (CommandMatch.isInvertedOff(action)) {
            when (CommandMatch.invertedSwitch(action, phrase)) {
                CommandMatch.InvertedSwitch.On -> return writeBinary(action, write, true)
                CommandMatch.InvertedSwitch.Off -> return writeBinary(action, write, false)
                CommandMatch.InvertedSwitch.Refuse ->
                    return Plan.Fail(CommandMatch.INVERTED_ON_REFUSAL)
                CommandMatch.InvertedSwitch.Absent -> Unit
            }
        }
        val directed = if (CommandMatch.isInvertedOff(action)) {
            null
        } else {
            CommandMatch.directedBinary(action, phrase)
        }
        val on = directed ?: when (slot) {
            is VoiceSlotParser.Slot.Binary -> slot.on
            else -> return Plan.Fail("Скажите «включи» или «выключи»")
        }
        if (CommandMatch.blocksDisablingOn(action, phrase, on)) {
            return Plan.Fail(CommandMatch.INVERTED_ON_REFUSAL)
        }
        return writeBinary(action, write, on)
    }

    private fun writeBinary(action: CatalogAction, write: CatalogWriteSchema, on: Boolean): Plan {
        val solved = RelativeAdjustSolver.binary(on, write)
            ?: return Plan.Fail("Нет значения on/off в каталоге")
        return valuedPayload(action, solved.invokeValue)
    }

    private fun planPulse(
        action: CatalogAction,
        write: CatalogWriteSchema,
        slot: VoiceSlotParser.Slot,
    ): Plan {
        val open = when (slot) {
            is VoiceSlotParser.Slot.Pulse -> slot.open
            is VoiceSlotParser.Slot.Binary -> slot.on
            else -> return Plan.Fail("Скажите «открой» или «закрой»")
        }
        val solved = RelativeAdjustSolver.pulse(open, write)
            ?: return Plan.Fail("Нет значения open/close в каталоге")
        val operation = preferredOperation(action, preferred = "trunk_pulse", fallback = "set")
        return canPayload(action, operation = operation, value = solved.invokeValue)
    }

    private fun planOptions(
        action: CatalogAction,
        write: CatalogWriteSchema,
        slot: VoiceSlotParser.Slot,
        catalog: ApiCatalog,
        phrase: String,
    ): Plan {
        val spokenLevel = VoiceSlotParser.extractAbsoluteNumber(phrase) != null ||
            VoiceSlotParser.hasExtreme(phrase)
        val texts = commandTexts(action, catalog)
        // The verb that names this device. «выключи ночную тему, включи люк»
        // is on for the sunroof even though the global off-first scan is off.
        val aimed = CommandMatch.finitePolarityToward(phrase, texts)
        val polarity = aimed ?: CommandMatch.binaryOn(phrase)
        // «зачем ночная тема, спорт режим», «зачем ночная тема, включи эко»,
        // and «зачем выключать ночную тему, спорт режим» name one catalog state.
        // Two modes clarify in the resolver.
        if (CommandMatch.isDriveMode(action) &&
            CommandMatch.themeQuestionDriveTail(phrase) == CommandMatch.DriveTail.Unique
        ) {
            return planActiveOption(action, write, phrase)
        }
        // «зачем включать фары, выключи» writes OFF. A model AUTO must not stay.
        // «зачем включать фары, выключи музыку» names music, not the headlights.
        // A named level («на два») still wins. Windows and the sunroof use 0%,
        // which is not this off row.
        // polarity follows the clause that names this device, not the first off.
        if (polarity == false && !spokenLevel) {
            if (!RelativeAdjustSolver.hasSeatModes(write) &&
                CommandMatch.finiteOffNamesOtherDevice(phrase, texts)
            ) {
                return Plan.Fail(CommandMatch.NEGATION_HOLD)
            }
            explicitOff(write)?.let { return valuedPayload(action, it) }
        }
        if (RelativeAdjustSolver.hasSeatModes(write)) {
            // «выключи» must not apply a model heat_1. A spoken level beats heat_1.
            // «включи» must not apply a model off: the phrase wins, as it does for the wheel.
            // A left-alone seat («оставь сиденье, включи руль») is not that «включи».
            // A model level (intValue 3) still wins over heat_1 when the phrase has no number.
            if (polarity == false && !spokenLevel) {
                return planClosedOption(action, write)
            }
            if (polarity == true && !spokenLevel && slotCloses(slot)) {
                if (CommandMatch.seatObjectNegated(phrase)) {
                    return Plan.Fail(CommandMatch.SEAT_HOLD)
                }
                return planActiveOption(action, write, phrase)
            }
            if (spokenLevel) {
                RelativeAdjustSolver.matchPhrase(phrase, write)?.let {
                    return valuedPayload(action, it.invokeValue)
                }
            }
        }
        return when (slot) {
            is VoiceSlotParser.Slot.AbsoluteNumber -> {
                if (RelativeAdjustSolver.hasSeatModes(write)) {
                    val spoken = VoiceSlotParser.extractAbsoluteNumber(phrase)
                    val extreme = VoiceSlotParser.hasExtreme(phrase)
                    if (spoken == null && !extreme) {
                        // intValue 3 with no number in the phrase is heat_3, not heat_1.
                        // A value outside 1..3 stays a catalog value (raw 4 is heat_3).
                        RelativeAdjustSolver.seatFromLevel(phrase, slot.value.toInt(), write)?.let {
                            return valuedPayload(action, it.invokeValue)
                        }
                    } else {
                        RelativeAdjustSolver.matchPhrase(phrase, write)?.let {
                            return valuedPayload(action, it.invokeValue)
                        }
                    }
                }
                val solved = RelativeAdjustSolver.absolute(slot.value, write)
                    ?: return Plan.Fail("Значение вне диапазона")
                if (RelativeAdjustSolver.hasSeatModes(write) &&
                    seatModeConflicts(phrase, solved.state.orEmpty())
                ) {
                    return planActiveOption(action, write, phrase)
                }
                valuedPayload(action, solved.invokeValue)
            }
            is VoiceSlotParser.Slot.Option -> {
                if (RelativeAdjustSolver.hasSeatModes(write) &&
                    seatModeConflicts(phrase, slot.state)
                ) {
                    return planActiveOption(action, write, phrase)
                }
                val solved = RelativeAdjustSolver.optionByToken(slot.state, write)
                    ?: return Plan.Fail("Нет положения «${slot.state}»")
                valuedPayload(action, solved.invokeValue)
            }
            is VoiceSlotParser.Slot.Relative -> {
                val signalId = linkedSignalId(action)
                    ?: return Plan.Fail("Нет сигнала для относительной настройки")
                if (catalog.signals.isNotEmpty() && catalog.signals.none { it.id == signalId }) {
                    return Plan.Fail("В каталоге нет сигнала $signalId")
                }
                val steps = slot.steps
                Plan.NeedsSignal(signalId) { reading ->
                    if (!reading.available) {
                        return@NeedsSignal Result.failure(
                            IllegalStateException("Сейчас нет данных по сигналу $signalId"),
                        )
                    }
                    val solved = RelativeAdjustSolver.relativeFromReading(reading.value, write, steps)
                        ?: return@NeedsSignal Result.failure(
                            IllegalStateException("Не удалось подобрать значение"),
                        )
                    runCatching { valuedPayloadJson(action, solved.invokeValue) }
                }
            }
            is VoiceSlotParser.Slot.Binary -> when (polarity) {
                true -> planActiveOption(action, write, phrase)
                false -> planClosedOption(action, write)
                null ->
                    if (slot.on) planActiveOption(action, write, phrase)
                    else planClosedOption(action, write)
            }
            is VoiceSlotParser.Slot.Pulse -> {
                if (slot.open && CommandMatch.isCrackOpen(phrase)) {
                    val partial = RelativeAdjustSolver.partialOpen(write)
                    if (partial != null) return valuedPayload(action, partial.invokeValue)
                }
                if (slot.open) planActiveOption(action, write, phrase) else planClosedOption(action, write)
            }
            VoiceSlotParser.Slot.None -> {
                if (CommandMatch.blocksSeatWrite(phrase)) {
                    return Plan.Fail(CommandMatch.SEAT_HOLD)
                }
                RelativeAdjustSolver.matchPhrase(phrase, write)?.let {
                    return valuedPayload(action, it.invokeValue)
                }
                if (RelativeAdjustSolver.hasSeatModes(write) &&
                    SeatGate.mentionsSeat(phrase) &&
                    SeatGate.sidesOf(phrase).any()
                ) {
                    return planActiveOption(action, write, phrase)
                }
                // «поставь люк» / «сделай окно» name the pane and no percent.
                // Same write as «включи» / «открой»: fully open (100%).
                if (polarity == true &&
                    !spokenLevel &&
                    RelativeAdjustSolver.isPercentPosition(write)
                ) {
                    return planActiveOption(action, write, phrase)
                }
                Plan.Fail("Скажите «открой», «закрой» или число")
            }
            VoiceSlotParser.Slot.RepeatLast ->
                Plan.Fail("Скажите «открой», «закрой» или число")
        }
    }

    /** Model off / close must not override «включи». A spoken level is not a close. */
    private fun slotCloses(slot: VoiceSlotParser.Slot): Boolean = when (slot) {
        is VoiceSlotParser.Slot.Binary -> !slot.on
        is VoiceSlotParser.Slot.Pulse -> !slot.open
        is VoiceSlotParser.Slot.Option -> {
            val state = slot.state.lowercase()
            state == "off" || state == "close" || state == "closed"
        }
        else -> false
    }

    /** Heat in the phrase must not be stored as vent, and the reverse. */
    private fun seatModeConflicts(phrase: String, state: String): Boolean {
        val token = state.lowercase()
        val optionVent = token.startsWith("vent")
        val optionHeat = token.startsWith("heat")
        val phraseVent = RelativeAdjustSolver.mentionsVent(phrase)
        val phraseHeat = RelativeAdjustSolver.mentionsHeat(phrase)
        if (optionVent && phraseHeat && !phraseVent) return true
        return optionHeat && phraseVent && !phraseHeat
    }

    /** Catalog `off` / `close`. `0%` on a window or the sunroof is not this. */
    private fun explicitOff(write: CatalogWriteSchema): Any? {
        val option = write.options.firstOrNull { candidate ->
            val state = candidate.state.trim().lowercase()
            state == "off" || state == "close" || state == "closed"
        } ?: return null
        return option.value
    }

    private fun planClosedOption(action: CatalogAction, write: CatalogWriteSchema): Plan {
        val solved = RelativeAdjustSolver.optionExtreme(false, write)
            ?: return Plan.Fail("Нет положения вкл/выкл")
        return valuedPayload(action, solved.invokeValue)
    }

    /**
     * Named state (спорт, эко, ближний, удержание, вентиляция, в лицо) wins.
     * Seat «включи» without a vent/heat word turns heat_1 on.
     * Vent and heat are not substituted for each other.
     * Other named lists do not fall through to the first non-off row:
     * that made «включи ближний свет» AUTO and «удержание полосы» LDW.
     */
    private fun planActiveOption(
        action: CatalogAction,
        write: CatalogWriteSchema,
        phrase: String,
    ): Plan {
        RelativeAdjustSolver.matchPhrase(phrase, write)?.let {
            return valuedPayload(action, it.invokeValue)
        }
        if (RelativeAdjustSolver.hasSeatModes(write)) {
            when {
                RelativeAdjustSolver.mentionsVent(phrase) -> {
                    val vent = RelativeAdjustSolver.lowestVent(write)
                        ?: return Plan.Fail("Нет режима вентиляции")
                    return valuedPayload(action, vent.invokeValue)
                }
                RelativeAdjustSolver.mentionsHeat(phrase) -> {
                    val heat = RelativeAdjustSolver.lowestHeat(write)
                        ?: return Plan.Fail("Нет режима подогрева")
                    return valuedPayload(action, heat.invokeValue)
                }
                else -> {
                    RelativeAdjustSolver.lowestHeat(write)?.let {
                        return valuedPayload(action, it.invokeValue)
                    }
                }
            }
        }
        val solved = RelativeAdjustSolver.optionExtreme(active = true, write = write, allowUnnamed = false)
            ?: return Plan.Fail("Уточните режим")
        return valuedPayload(action, solved.invokeValue)
    }

    private fun planNumber(
        action: CatalogAction,
        write: CatalogWriteSchema,
        slot: VoiceSlotParser.Slot,
        catalog: ApiCatalog,
    ): Plan {
        return when (slot) {
            is VoiceSlotParser.Slot.AbsoluteNumber -> {
                val solved = RelativeAdjustSolver.absolute(slot.value, write)
                    ?: return Plan.Fail("Значение вне диапазона")
                valuedPayload(action, solved.invokeValue)
            }
            is VoiceSlotParser.Slot.Relative -> {
                val signalId = linkedSignalId(action)
                if (signalId == null) {
                    // cruise_nudge: ±1 is the invoke value itself.
                    return valuedPayload(action, slot.steps)
                }
                if (catalog.signals.isNotEmpty() &&
                    catalog.signals.none { it.id == signalId }
                ) {
                    return Plan.Fail("В каталоге нет сигнала $signalId")
                }
                val steps = slot.steps
                Plan.NeedsSignal(signalId) { reading ->
                    if (!reading.available) {
                        return@NeedsSignal Result.failure(
                            IllegalStateException("Сейчас нет данных по сигналу $signalId"),
                        )
                    }
                    val current = RelativeAdjustSolver.readingToDouble(reading.value)
                        ?: return@NeedsSignal Result.failure(
                            IllegalStateException("Не удалось прочитать текущее значение"),
                        )
                    val solved = RelativeAdjustSolver.relative(current, write, steps)
                        ?: return@NeedsSignal Result.failure(
                            IllegalStateException("Не удалось подобрать значение"),
                        )
                    runCatching { valuedPayloadJson(action, solved.invokeValue) }
                }
            }
            is VoiceSlotParser.Slot.Binary,
            is VoiceSlotParser.Slot.Pulse,
            is VoiceSlotParser.Slot.Option,
            -> Plan.Fail("Для этого действия скажите число или «потеплее» / «тише»")
            VoiceSlotParser.Slot.RepeatLast, VoiceSlotParser.Slot.None ->
                Plan.Fail("Скажите число или «потеплее» / «тише»")
        }
    }

    private fun valuedPayload(action: CatalogAction, value: Any): Plan =
        runCatching { valuedPayloadJson(action, value) }.fold(
            onSuccess = { Plan.Immediate(it) },
            onFailure = { Plan.Fail(it.message ?: "Нельзя собрать команду") },
        )

    private fun valuedPayloadJson(action: CatalogAction, value: Any): JSONObject =
        when (action.type) {
            "builtin" -> {
                val actionType = action.actionType?.takeIf { it.isNotBlank() }
                    ?: error("builtin without actionType")
                when (actionType) {
                    "wifi_set_enabled" -> {
                        val on = when (value) {
                            is Boolean -> value
                            is Number -> value.toInt() != 0
                            is String -> value.equals("on", ignoreCase = true) || value == "1"
                            else -> error("Нужно on/off для Wi‑Fi")
                        }
                        InvokeActionPayloadBuilder.buildBuiltin(actionType, boolValue = on)
                    }
                    else -> {
                        val intValue = when (value) {
                            is Int -> value
                            is Number -> value.toInt()
                            is String -> value.toDoubleOrNull()?.toInt()
                                ?: error("Нужно целое значение")
                            else -> error("Нужно целое значение")
                        }
                        InvokeActionPayloadBuilder.buildBuiltin(actionType, intValue = intValue)
                    }
                }
            }
            "can_command" -> {
                val bus = action.bus?.takeIf { it.isNotBlank() } ?: error("can_command without bus")
                val propertyId = action.propertyId ?: error("can_command without propertyId")
                InvokeActionPayloadBuilder.buildCanCommand(
                    bus = bus,
                    propertyId = propertyId,
                    operation = preferredOperation(action, preferred = "set", fallback = "set"),
                    value = value,
                )
            }
            else -> error("Неподдерживаемый тип для слотов: ${action.type}")
        }

    private fun canPayload(action: CatalogAction, operation: String, value: Any): Plan {
        val bus = action.bus?.takeIf { it.isNotBlank() }
            ?: return Plan.Fail("can_command without bus")
        val propertyId = action.propertyId
            ?: return Plan.Fail("can_command without propertyId")
        return Plan.Immediate(
            InvokeActionPayloadBuilder.buildCanCommand(bus, propertyId, operation, value),
        )
    }

    private fun preferredOperation(
        action: CatalogAction,
        preferred: String,
        fallback: String,
    ): String {
        if (preferred in action.operations) return preferred
        if (fallback in action.operations) return fallback
        return action.operations.firstOrNull() ?: preferred
    }
}
