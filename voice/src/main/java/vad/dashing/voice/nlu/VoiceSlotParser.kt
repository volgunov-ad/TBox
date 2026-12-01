package vad.dashing.voice.nlu

/**
 * Extracts absolute / relative / on-off / open-close / repeat slots from a RU voice phrase.
 * Used with catalog [vad.dashing.voice.api.CatalogWriteSchema] to build invoke values.
 */
object VoiceSlotParser {
    sealed class Slot {
        data class Relative(val steps: Int) : Slot()
        data class AbsoluteNumber(val value: Double) : Slot()
        data class Binary(val on: Boolean) : Slot()
        data class Pulse(val open: Boolean) : Slot()

        /** Catalog option state: "sport", "face", "heat_1". */
        data class Option(val state: String) : Slot()
        /** «ещё» / «ещё раз» — replay last relative adjust. */
        data object RepeatLast : Slot()
        data object None : Slot()
    }

    fun parse(phrase: String): Slot {
        val normalized = replaceSpokenNumbers(normalizeKeepingDecimals(phrase))
        if (normalized.isEmpty()) return Slot.None

        // «ещё потеплее» → relative; bare «ещё» → repeat last.
        relativeSteps(normalized)?.let { return Slot.Relative(it) }
        if (isRepeatCue(normalized)) return Slot.RepeatLast
        pulseCue(normalized)?.let { return Slot.Pulse(it) }
        binaryCue(normalized)?.let { return Slot.Binary(it) }
        absoluteNumber(normalized)?.let { return Slot.AbsoluteNumber(it) }
        return Slot.None
    }

    /**
     * Clarify follow-up keeps slots from the first phrase («температура двадцать два» + «слева»).
     */
    fun combineClarify(original: String, reply: String): String {
        val left = original.trim()
        val right = reply.trim()
        return when {
            left.isEmpty() -> right
            right.isEmpty() -> left
            else -> "$left $right"
        }
    }

    /** Digits or spoken numbers, even when the phrase also says включи/выключи. */
    fun extractAbsoluteNumber(phrase: String): Double? {
        val normalized = replaceSpokenNumbers(normalizeKeepingDecimals(phrase))
        if (normalized.isEmpty()) return null
        return absoluteNumber(normalized)
    }

    fun isRepeatCue(phrase: String): Boolean {
        val normalized = normalizeKeepingDecimals(phrase)
        if (normalized.isEmpty()) return false
        return normalized == "еще" ||
            normalized == "еще раз" ||
            normalized == "еще чуть" ||
            normalized == "еще немножко" ||
            normalized == "еще немного" ||
            normalized.startsWith("еще ")
    }

    /** Like [TextNormalizer], but keeps `.` / `,` so «22.5» stays one token. */
    private fun normalizeKeepingDecimals(raw: String): String =
        raw.lowercase()
            .replace('ё', 'е')
            .replace(Regex("[^\\p{L}\\p{N}\\s.,]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun relativeSteps(phrase: String): Int? {
        val warmer = listOf("потеплее", "теплее", "погорячее", "горячее")
        val cooler = listOf("похолоднее", "холоднее", "попрохладнее", "прохладнее")
        val louder = listOf("громче", "погромче")
        val quieter = listOf("тише", "потише")
        val brighter = listOf("ярче", "посветлее", "светлее")
        val darker = listOf("темнее", "потемнее")
        val fanUp = listOf("сильнее обдув", "обдув сильнее", "вентилятор сильнее")
        val fanDown = listOf("слабее обдув", "обдув слабее", "вентилятор слабее")
        val cruiseUp = listOf(
            "круиз плюс",
            "плюс круиз",
            "увеличь круиз",
            "быстрее круиз",
            "круиз выше",
        )
        val cruiseDown = listOf(
            "круиз минус",
            "минус круиз",
            "убавь круиз",
            "медленнее круиз",
            "круиз ниже",
        )
        return when {
            warmer.any { phrase.contains(it) } || louder.any { phrase.contains(it) } ||
                brighter.any { phrase.contains(it) } || fanUp.any { phrase.contains(it) } ||
                cruiseUp.any { phrase.contains(it) } -> +1
            cooler.any { phrase.contains(it) } || quieter.any { phrase.contains(it) } ||
                darker.any { phrase.contains(it) } || fanDown.any { phrase.contains(it) } ||
                cruiseDown.any { phrase.contains(it) } -> -1
            else -> null
        }
    }

    private fun binaryCue(phrase: String): Boolean? = CommandMatch.binaryOn(phrase)

    private fun pulseCue(phrase: String): Boolean? = CommandMatch.pulseOpen(phrase)

    private fun absoluteNumber(phrase: String): Double? {
        val match = Regex("""(?<![а-яa-z])(\d+(?:[.,]\d+)?)(?![а-яa-z])""")
            .findAll(phrase)
            .mapNotNull { it.groupValues[1].replace(',', '.').toDoubleOrNull() }
            .toList()
        if (match.isEmpty()) return null
        return match.last()
    }

    /**
     * Vosk often spells numbers («двадцать два», «сто пятьдесят»).
     * Covers 0–31 (volume/brightness) and tens through 150 (cruise).
     */
    internal fun replaceSpokenNumbers(phrase: String): String {
        if (phrase.isEmpty()) return phrase
        val tokens = phrase.split(' ')
        val out = ArrayList<String>(tokens.size)
        var index = 0
        while (index < tokens.size) {
            val consumed = consumeSpokenNumber(tokens, index)
            if (consumed == null) {
                out.add(tokens[index])
                index++
            } else {
                out.add(consumed.first.toString())
                index = consumed.second
            }
        }
        return out.joinToString(" ")
    }

    /** Returns value and the index after the number span, or null if [start] is not a number word. */
    private fun consumeSpokenNumber(tokens: List<String>, start: Int): Pair<Int, Int>? {
        var index = start
        var value = 0
        var any = false
        if (index < tokens.size && tokens[index] == "сто") {
            value += 100
            index++
            any = true
        }
        val token = tokens.getOrNull(index)
        if (token != null && token in TEENS) {
            value += TEENS.getValue(token)
            return value to index + 1
        }
        if (token != null && token in TENS) {
            value += TENS.getValue(token)
            index++
            any = true
            val unit = tokens.getOrNull(index)
            if (unit != null && unit in UNITS) {
                value += UNITS.getValue(unit)
                index++
            }
            return value to index
        }
        if (token != null && token in UNITS) {
            value += UNITS.getValue(token)
            return value to index + 1
        }
        return if (any) value to index else null
    }

    /**
     * Cardinals and bare digits are a level («на три», «на 3»), not the device.
     * [CommandMatch] must not treat them as an object that breaks alias overlap.
     */
    /** «на три» / «на максимум» — a level, not a device name. */
    fun hasLevelCue(phrase: String): Boolean =
        extractAbsoluteNumber(phrase) != null || hasExtreme(phrase)

    fun hasExtreme(phrase: String): Boolean {
        val normalized = TextNormalizer.normalize(phrase)
        if (normalized.isEmpty()) return false
        return normalized.contains("максимум") ||
            normalized.contains("максимальн") ||
            normalized.contains("минимум") ||
            normalized.contains("минимальн") ||
            normalized.contains("на полную") ||
            normalized.contains("на всю")
    }

    internal fun isQuantityToken(token: String): Boolean {
        if (token.isEmpty()) return false
        if (token.all { it.isDigit() }) return true
        if (token == "максимум" || token == "минимум") return true
        if (token.startsWith("максимальн") || token.startsWith("минимальн")) return true
        return token in UNITS || token in TEENS || token in TENS || token == "сто"
    }

    private val UNITS = mapOf(
        "ноль" to 0,
        "один" to 1,
        "одна" to 1,
        "одно" to 1,
        "два" to 2,
        "две" to 2,
        "три" to 3,
        "четыре" to 4,
        "пять" to 5,
        "шесть" to 6,
        "семь" to 7,
        "восемь" to 8,
        "девять" to 9,
    )
    private val TEENS = mapOf(
        "десять" to 10,
        "одиннадцать" to 11,
        "двенадцать" to 12,
        "тринадцать" to 13,
        "четырнадцать" to 14,
        "пятнадцать" to 15,
        "шестнадцать" to 16,
        "семнадцать" to 17,
        "восемнадцать" to 18,
        "девятнадцать" to 19,
    )
    private val TENS = mapOf(
        "двадцать" to 20,
        "тридцать" to 30,
        "сорок" to 40,
        "пятьдесят" to 50,
        "шестьдесят" to 60,
        "семьдесят" to 70,
        "восемьдесят" to 80,
        "девяносто" to 90,
    )
}
