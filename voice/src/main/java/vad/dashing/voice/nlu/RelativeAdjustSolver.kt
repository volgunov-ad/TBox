package vad.dashing.voice.nlu

import vad.dashing.voice.api.CatalogWriteOption
import vad.dashing.voice.api.CatalogWriteSchema
import kotlin.math.abs
import kotlin.math.round

/**
 * Maps a current signal reading + relative/absolute request onto a write option
 * or a continuous number suitable for External API invoke.
 */
object RelativeAdjustSolver {
    data class Solved(
        /** Human-facing state label when known (e.g. "22.5", "on"). */
        val state: String?,
        /** Value for can_command `value` or builtin intValue source. */
        val invokeValue: Any,
    )

    fun relative(
        current: Double,
        write: CatalogWriteSchema,
        steps: Int,
    ): Solved? {
        if (useOptionIndex(write)) {
            return relativeFromReading(current, write, steps)
        }
        val step = write.step ?: defaultStep(write)
        val desired = current + steps * step
        return absolute(desired, write)
    }

    /**
     * Options (windows, sunroof, seats) move by list index.
     * Numeric HVAC options keep the step path in [relative].
     */
    fun relativeFromReading(
        current: Any?,
        write: CatalogWriteSchema,
        steps: Int,
    ): Solved? {
        if (!useOptionIndex(write)) {
            val number = readingToDouble(current) ?: return null
            val step = write.step ?: defaultStep(write)
            return absolute(number + steps * step, write)
        }
        val index = indexOfReading(current, write.options)
        if (index < 0) return null
        val next = steppedIndex(write.options, index, steps)
        return toSolved(write.options[next])
    }

    /**
     * Named option from the phrase (sport, eco, ближний, удержание, vent, face, heat_2, …).
     * Null when the phrase only says включи/выключи, or two different named states
     * compete («спорт и эко»). The caller then uses [optionExtreme] for open/on/100%
     * or asks to clarify instead of taking the first non-off row.
     */
    fun matchPhrase(phrase: String, write: CatalogWriteSchema): Solved? {
        val norm = normalizePhrase(phrase)
        if (norm.isEmpty() || write.options.isEmpty()) return null
        bestCueOption(norm, write.options)?.let { return toSolved(it) }
        return matchSeatGroup(norm, write.options)
    }

    /** Cloud / tool value such as "sport", "face", "heat_1", "legs". */
    fun optionByToken(raw: String, write: CatalogWriteSchema): Solved? {
        val token = canonicalToken(raw)
        if (token.isEmpty() || write.options.isEmpty()) return null
        write.options.firstOrNull { optionMatches(it, token) }?.let { return toSolved(it) }
        val states = TOKEN_TO_STATES[token] ?: return null
        return write.options.firstOrNull { canonicalToken(it.state) in states }?.let { toSolved(it) }
    }

    /**
     * Tool `intValue` 1..3 is a heat/vent level when the phrase did not say a number.
     * 3 is heat_3, not the first heat row.
     */
    fun seatFromLevel(phrase: String, level: Int, write: CatalogWriteSchema): Solved? {
        if (level !in 1..3 || !hasSeatModes(write)) return null
        val useVent = mentionsVent(phrase) && !mentionsHeat(phrase)
        val prefix = if (useVent) "vent" else "heat"
        val wanted = "$prefix $level"
        return write.options.firstOrNull { canonicalToken(it.state) == wanted }?.let { toSolved(it) }
    }

    private fun optionMatches(option: CatalogWriteOption, token: String): Boolean {
        if (canonicalToken(option.state) == token) return true
        if (normalizeState(option.state) == normalizeState(token)) return true
        val value = option.value as? String ?: return false
        return canonicalToken(value) == token || normalizeState(value) == normalizeState(token)
    }

    fun hasSeatModes(write: CatalogWriteSchema): Boolean =
        write.options.any { isHeatState(it.state) || isVentState(it.state) }

    /**
     * Windows, the sunroof, and the shade: a percent ladder (0%…100%),
     * sometimes plus tilt or vent. Drive modes, headlights, and seats are not.
     * True only when a full open (`100%` or `open`) exists, so «поставь» can write it.
     */
    fun isPercentPosition(write: CatalogWriteSchema): Boolean {
        if (write.kind != CatalogWriteSchema.KIND_OPTIONS || hasSeatModes(write)) return false
        val hasPercent = write.options.any { option ->
            val number = parseStateNumber(option.state)
            number != null && number in 0.0..100.0
        }
        if (!hasPercent) return false
        return optionExtreme(active = true, write = write, allowUnnamed = false) != null
    }

    fun mentionsVent(phrase: String): Boolean = ventCueAt(normalizePhrase(phrase)) >= 0

    fun mentionsHeat(phrase: String): Boolean = heatCueAt(normalizePhrase(phrase)) >= 0

    fun lowestHeat(write: CatalogWriteSchema): Solved? = lowestInGroup(write, ::isHeatState)

    fun lowestVent(write: CatalogWriteSchema): Solved? = lowestInGroup(write, ::isVentState)

    /**
     * open/on → state `open`, else `100%`, else `on`.
     * With [allowUnnamed], also the first state that is not off/close.
     * Named modes (headlights, lane, drive) pass false so «включи» does not
     * become AUTO / LDW / ECO just because that row is first.
     * close/off → `close`/`off`/`0%`.
     */
    fun optionExtreme(
        active: Boolean,
        write: CatalogWriteSchema,
        allowUnnamed: Boolean = true,
    ): Solved? {
        val options = write.options
        if (options.isEmpty()) return null
        if (active) {
            options.firstOrNull { normalizeState(it.state) == "open" }?.let { return toSolved(it) }
            options.firstOrNull { parseStateNumber(it.state) == 100.0 }?.let { return toSolved(it) }
            options.firstOrNull { (it.value as? String)?.let { raw -> normalizeState(raw) == "open" } == true }
                ?.let { return toSolved(it) }
            options.firstOrNull { normalizeState(it.state) == "on" }?.let { return toSolved(it) }
            if (allowUnnamed) {
                options.firstOrNull { !isClosed(it) }?.let { return toSolved(it) }
            }
        } else {
            options.firstOrNull { normalizeState(it.state) in CLOSED_STATES }?.let { return toSolved(it) }
            options.firstOrNull { parseStateNumber(it.state) == 0.0 }?.let { return toSolved(it) }
            options.firstOrNull { (it.value as? String)?.let { raw -> normalizeState(raw) in CLOSED_STATES } == true }
                ?.let { return toSolved(it) }
        }
        return null
    }

    fun absolute(desired: Double, write: CatalogWriteSchema): Solved? {
        if (write.options.isNotEmpty()) {
            val nearest = nearestOption(write.options, desired) ?: return null
            return Solved(state = nearest.state, invokeValue = nearest.value)
        }
        // Continuous number (set_media_volume): clamp to min/max, round to step.
        val step = write.step ?: 1.0
        val min = write.min ?: Double.NEGATIVE_INFINITY
        val max = write.max ?: Double.POSITIVE_INFINITY
        var value = desired.coerceIn(min, max)
        if (step > 0) {
            value = round(value / step) * step
            value = value.coerceIn(min, max)
        }
        val asInt = if (abs(value - value.toLong()) < 1e-6) value.toLong().toInt() else null
        return if (asInt != null) {
            Solved(state = asInt.toString(), invokeValue = asInt)
        } else {
            Solved(state = formatNumber(value), invokeValue = value)
        }
    }

    fun binary(on: Boolean, write: CatalogWriteSchema): Solved? {
        val state = if (on) "on" else "off"
        val option = write.options.firstOrNull { it.state == state } ?: return null
        return Solved(state = option.state, invokeValue = option.value)
    }

    fun pulse(open: Boolean, write: CatalogWriteSchema): Solved? {
        val state = if (open) "open" else "close"
        val option = write.options.firstOrNull { it.state == state } ?: return null
        return Solved(state = option.state, invokeValue = option.value)
    }

    fun readingToDouble(value: Any?): Double? =
        when (value) {
            is Number -> value.toDouble()
            is String -> value.replace(',', '.').toDoubleOrNull()
            else -> null
        }

    /**
     * Seat heat and vent are separate ladders. heat_3+1 stays on heat_3;
     * it does not walk into vent_1. From off, a positive step turns heat on.
     */
    private fun steppedIndex(
        options: List<CatalogWriteOption>,
        index: Int,
        steps: Int,
    ): Int {
        val state = options[index].state
        val seat = options.any { isHeatState(it.state) || isVentState(it.state) }
        return when {
            isHeatState(state) -> stepWithin(options, index, steps, ::isHeatState)
            isVentState(state) -> stepWithin(options, index, steps, ::isVentState)
            seat && isClosed(options[index]) -> stepFromOff(options, index, steps)
            else -> (index + steps).coerceIn(0, options.lastIndex)
        }
    }

    private fun stepWithin(
        options: List<CatalogWriteOption>,
        index: Int,
        steps: Int,
        inGroup: (String) -> Boolean,
    ): Int {
        val group = options.indices.filter { inGroup(options[it].state) }
        val pos = group.indexOf(index)
        if (pos < 0) return index
        return group[(pos + steps).coerceIn(0, group.lastIndex)]
    }

    private fun stepFromOff(
        options: List<CatalogWriteOption>,
        index: Int,
        steps: Int,
    ): Int {
        if (steps <= 0) return index
        val group = options.indices.filter { isHeatState(options[it].state) }
            .ifEmpty { options.indices.filter { isVentState(options[it].state) } }
        if (group.isEmpty()) return (index + steps).coerceIn(0, options.lastIndex)
        return group[(steps - 1).coerceIn(0, group.lastIndex)]
    }

    private fun lowestInGroup(
        write: CatalogWriteSchema,
        inGroup: (String) -> Boolean,
    ): Solved? {
        val group = write.options.filter { inGroup(it.state) }
        if (group.isEmpty()) return null
        return toSolved(group.minBy { levelNumber(it) })
    }

    private fun matchSeatGroup(
        phrase: String,
        options: List<CatalogWriteOption>,
    ): Solved? {
        val heats = options.filter { isHeatState(it.state) }
        val vents = options.filter { isVentState(it.state) }
        if (heats.isEmpty() && vents.isEmpty()) return null
        val ventAt = ventCueAt(phrase)
        val heatAt = heatCueAt(phrase)
        if (ventAt < 0 && heatAt < 0) return null
        val useVent = when {
            ventAt >= 0 && heatAt < 0 -> true
            heatAt >= 0 && ventAt < 0 -> false
            else -> ventAt <= heatAt
        }
        val group = if (useVent) vents else heats
        if (group.isEmpty()) return null
        if (isMaxPhrase(phrase)) return toSolved(group.maxBy { levelNumber(it) })
        if (isMinPhrase(phrase)) return toSolved(group.minBy { levelNumber(it) })
        val level = VoiceSlotParser.extractAbsoluteNumber(phrase)?.toInt()
        if (level != null && level in 1..3) {
            val prefix = if (useVent) "vent" else "heat"
            group.firstOrNull { canonicalToken(it.state) == "$prefix $level" }?.let { return toSolved(it) }
        }
        // No spoken level: «включи» uses [lowestHeat] / [lowestVent]. A bare noun must not
        // become heat_1 from this path.
        return null
    }

    /**
     * «приоткрой»: catalog `vent` / `tilt`, else the smallest opening that is not 100%.
     * Null when the catalog only has closed and fully open.
     */
    fun partialOpen(write: CatalogWriteSchema): Solved? {
        val options = write.options
        if (options.isEmpty()) return null
        options.firstOrNull { isNamed(it, "vent") }?.let { return toSolved(it) }
        options.firstOrNull { isNamed(it, "tilt") }?.let { return toSolved(it) }
        val partial = options.mapNotNull { option ->
            val number = parseStateNumber(option.state) ?: return@mapNotNull null
            if (number > 0.0 && number < 100.0) option to number else null
        }.minByOrNull { it.second }?.first
        return partial?.let { toSolved(it) }
    }

    private fun isNamed(option: CatalogWriteOption, name: String): Boolean {
        if (normalizeState(option.state) == name) return true
        val value = option.value as? String ?: return false
        return normalizeState(value) == name
    }

    private data class CueHit(
        val option: CatalogWriteOption,
        val cue: String,
        val start: Int,
        val end: Int,
    )

    /**
     * Longest cue wins when spans overlap («лицо и ноги» beats «на лицо»).
     * Two different named states («спорт» and «эко») are ambiguous: null, so the
     * caller clarifies instead of keeping whichever word came first.
     * The same cue on synonym states (ноги → foot and legs) keeps catalog order.
     */
    private fun bestCueOption(
        phrase: String,
        options: List<CatalogWriteOption>,
    ): CatalogWriteOption? {
        val hits = ArrayList<CueHit>()
        for (option in options) {
            for (cue in cuesFor(option)) {
                val at = indexOfCue(phrase, cue)
                if (at < 0) continue
                hits.add(CueHit(option, cue, at, at + cue.length))
            }
        }
        if (hits.isEmpty()) return null
        val pool = hits.filter { hit ->
            hits.none { other ->
                other.end - other.start > hit.end - hit.start &&
                    hit.start < other.end &&
                    other.start < hit.end
            }
        }
        if (pool.isEmpty()) return null
        val distinct = LinkedHashMap<String, CueHit>()
        for (hit in pool) {
            val key = canonicalToken(hit.option.state)
            val previous = distinct[key]
            if (previous == null || hit.end - hit.start > previous.end - previous.start) {
                distinct[key] = hit
            }
        }
        if (distinct.size > 1) {
            val cues = distinct.values.map { it.cue }.toSet()
            if (cues.size != 1) return null
            val cue = cues.first()
            return options.firstOrNull { option ->
                distinct[canonicalToken(option.state)]?.cue == cue
            }
        }
        var best = pool.first()
        for (hit in pool) {
            val longer = hit.end - hit.start > best.end - best.start
            if (hit.start < best.start || (hit.start == best.start && longer)) {
                best = hit
            }
        }
        return best.option
    }

    private fun cuesFor(option: CatalogWriteOption): List<String> {
        val state = canonicalToken(option.state)
        if (state.length < 2) return emptyList()
        val cues = LinkedHashSet<String>()
        cues.add(state)
        for ((cue, states) in TOKEN_TO_STATES) {
            if (state in states && cue.length >= 2) cues.add(cue)
        }
        return cues.toList()
    }

    private fun indexOfCue(phrase: String, cue: String): Int {
        if (cue.length < 2) return -1
        if (cue.any { it == ' ' }) return phrase.indexOf(cue)
        val latin = cue.all { it in 'a'..'z' || it in '0'..'9' }
        if (latin) {
            val regex = Regex("(?<![a-z0-9])${Regex.escape(cue)}(?![a-z0-9])")
            return regex.find(phrase)?.range?.first ?: -1
        }
        var from = 0
        while (from < phrase.length) {
            val at = phrase.indexOf(cue, from)
            if (at < 0) return -1
            // «дальн» is дальний свет, not the media word «дальше».
            if (cue == "дальн" &&
                (phrase.startsWith("дальше", at) || phrase.startsWith("дальней", at))
            ) {
                from = at + cue.length
                continue
            }
            return at
        }
        return -1
    }

    private fun isMaxPhrase(phrase: String): Boolean =
        phrase.contains("максимум") || phrase.contains("максимальн") ||
            phrase.contains("на полную") || phrase.contains("на всю")

    private fun isMinPhrase(phrase: String): Boolean =
        phrase.contains("минимум") || phrase.contains("минимальн")

    private fun ventCueAt(phrase: String): Int =
        indexOfAny(withoutContrastNegation(withoutFan(phrase)), listOf("вентиляц", "охлаж", "vent"))

    private fun heatCueAt(phrase: String): Int =
        indexOfAny(withoutContrastNegation(phrase), listOf("подогрев", "обогрев", "нагрев", "heat"))

    /** «вентилятор» is cabin fan speed, not seat ventilation. */
    private fun withoutFan(phrase: String): String =
        phrase.replace(Regex("вентилятор\\p{L}*"), " ")

    /** «а не подогрев» must not count as a heat request. */
    private fun withoutContrastNegation(phrase: String): String {
        val negated = CommandMatch.contrastNegatedTokens(phrase)
        if (negated.isEmpty()) return phrase
        return phrase.split(' ').filter { it !in negated }.joinToString(" ")
    }

    private fun indexOfAny(phrase: String, cues: List<String>): Int {
        var best = -1
        for (cue in cues) {
            val at = indexOfCue(phrase, cue)
            if (at >= 0 && (best < 0 || at < best)) best = at
        }
        return best
    }

    private fun isHeatState(state: String): Boolean {
        val token = canonicalToken(state)
        return token.startsWith("heat ")
    }

    private fun isVentState(state: String): Boolean {
        val token = canonicalToken(state)
        return token.startsWith("vent ")
    }

    private fun levelNumber(option: CatalogWriteOption): Int =
        canonicalToken(option.state).substringAfterLast(' ').toIntOrNull() ?: Int.MAX_VALUE

    private fun normalizePhrase(phrase: String): String =
        VoiceSlotParser.replaceSpokenNumbers(TextNormalizer.normalize(phrase))

    private fun canonicalToken(raw: String): String =
        TextNormalizer.normalize(raw)

    private fun nearestOption(
        options: List<CatalogWriteOption>,
        desired: Double,
    ): CatalogWriteOption? =
        options
            .mapNotNull { option ->
                val number = parseStateNumber(option.state) ?: return@mapNotNull null
                option to abs(number - desired)
            }
            .minByOrNull { it.second }
            ?.first

    private fun useOptionIndex(write: CatalogWriteSchema): Boolean =
        write.kind == CatalogWriteSchema.KIND_OPTIONS && write.options.isNotEmpty()

    private fun toSolved(option: CatalogWriteOption): Solved =
        Solved(state = option.state, invokeValue = option.value)

    private fun isClosed(option: CatalogWriteOption): Boolean {
        val state = normalizeState(option.state)
        if (state in CLOSED_STATES) return true
        return parseStateNumber(option.state) == 0.0
    }

    private fun indexOfReading(current: Any?, options: List<CatalogWriteOption>): Int {
        if (current == null || options.isEmpty()) return -1
        when (current) {
            is Number -> {
                val number = current.toDouble()
                options.indexOfFirst { valuesEqual(it.value, number) }
                    .takeIf { it >= 0 }
                    ?.let { return it }
                options.indexOfFirst { parseStateNumber(it.state)?.let { state -> abs(state - number) < 0.051 } == true }
                    .takeIf { it >= 0 }
                    ?.let { return it }
                return options.mapIndexedNotNull { index, option ->
                    parseStateNumber(option.state)?.let { state -> index to abs(state - number) }
                }.minByOrNull { it.second }?.first ?: -1
            }
            is String -> {
                val token = normalizeState(current)
                options.indexOfFirst { normalizeState(it.state) == token }
                    .takeIf { it >= 0 }
                    ?.let { return it }
                options.indexOfFirst { (it.value as? String)?.let { raw -> normalizeState(raw) == token } == true }
                    .takeIf { it >= 0 }
                    ?.let { return it }
                val number = parseStateNumber(current) ?: return -1
                return indexOfReading(number, options)
            }
            else -> return -1
        }
    }

    private fun valuesEqual(value: Any, number: Double): Boolean =
        when (value) {
            is Number -> abs(value.toDouble() - number) < 0.051
            is String -> parseStateNumber(value)?.let { abs(it - number) < 0.051 } == true
            else -> false
        }

    /** Strips a trailing percent so `50%` and `50` compare as the same level. */
    private fun parseStateNumber(state: String): Double? =
        normalizeState(state).replace(',', '.').toDoubleOrNull()

    private fun normalizeState(raw: String): String =
        raw.trim().lowercase().removeSuffix("%").trim()

    private val CLOSED_STATES = setOf("off", "close", "closed", "0")

    private fun defaultStep(write: CatalogWriteSchema): Double =
        when (write.kind) {
            CatalogWriteSchema.KIND_NUMBER -> 1.0
            else -> 1.0
        }

    private fun formatNumber(value: Double): String {
        val nearest = round(value * 10.0) / 10.0
        return if (abs(nearest - nearest.toLong()) < 0.001) {
            nearest.toLong().toString()
        } else {
            String.format("%.1f", nearest)
        }
    }

    private val TOKEN_TO_STATES: Map<String, Set<String>> = buildTokenStates()

    private fun buildTokenStates(): Map<String, Set<String>> = buildMap {
        fun add(cues: List<String>, states: Set<String>) {
            val canonicalStates = states.map { canonicalToken(it) }.toSet()
            for (cue in cues) {
                put(canonicalToken(cue), canonicalStates)
            }
        }
        add(listOf("sport", "spt", "спорт", "спортивный", "спортив"), setOf("spt", "sport"))
        add(listOf("eco", "эко", "эконом", "экономичный", "экономич"), setOf("eco"))
        add(listOf("normal", "nor", "нормальный", "норма", "обычный"), setOf("nor", "normal"))
        add(listOf("sand", "песок", "песчаный"), setOf("sand"))
        add(listOf("mud", "грязь", "грязевой"), setOf("mud"))
        add(listOf("snow", "снег", "снежный"), setOf("snow"))
        add(listOf("face", "лицо", "в лицо", "на лицо"), setOf("face"))
        add(listOf("foot", "legs", "ноги", "в ноги", "на ноги"), setOf("foot", "legs"))
        add(listOf("face foot", "лицо и ноги", "лицо ноги"), setOf("face foot"))
        add(listOf("defrost", "лобовое", "на стекло", "на лобовое"), setOf("defrost"))
        add(listOf("defrost foot", "лобовое и ноги"), setOf("defrost foot"))
        add(listOf("comfort", "комфорт", "комфортный"), setOf("comfort"))
        add(listOf("strong", "сильный"), setOf("strong"))
        add(listOf("ldw", "предупрежд", "предупреждение полосы"), setOf("ldw"))
        add(listOf("lka", "удержан", "удержание полосы"), setOf("lka"))
        add(listOf("low", "ближн", "ближний свет"), setOf("low"))
        add(listOf("high", "дальн", "дальний свет"), setOf("high"))
        add(listOf("auto", "авто", "автосвет"), setOf("auto"))
        add(listOf("park", "габарит"), setOf("park"))
        for (level in 1..3) {
            add(
                listOf("подогрев $level", "обогрев $level", "нагрев $level"),
                setOf("heat $level"),
            )
            add(
                listOf("вентиляция $level", "вентиляцию $level"),
                setOf("vent $level"),
            )
        }
    }
}
