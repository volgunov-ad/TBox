package vad.dashing.voice.nlu

import vad.dashing.voice.api.ApiCatalog
import vad.dashing.voice.api.CatalogAction
import vad.dashing.voice.api.CatalogSignal

/**
 * Side check for seat heat and ventilation.
 * «подогрев сиденья» may mean the driver seat. A named side
 * (passenger, rear, right, left, second row, behind / beside the driver)
 * must hit that seat, or be refused when the side is ambiguous or missing.
 * «подогрев пассажира» and «подогрев кресла» count even without «сиденье».
 */
internal object SeatGate {
    const val CLARIFY = "Уточните какое сиденье"

    data class Sides(
        val front: Boolean = false,
        val rear: Boolean = false,
        val left: Boolean = false,
        val right: Boolean = false,
    ) {
        fun any(): Boolean = front || rear || left || right

        fun coveredBy(action: Sides): Boolean =
            (!front || action.front) &&
                (!rear || action.rear) &&
                (!left || action.left) &&
                (!right || action.right)
    }

    sealed class Choice {
        data class Unique(val action: CatalogAction) : Choice()
        data object Ambiguous : Choice()
        data object None : Choice()
    }

    /**
     * Heat or vent of a seat: the noun «сиденье» / «кресло», a heat or vent word
     * plus a side, or a seat noun on its own («сиденье пассажира включено»).
     * A seat noun that is only the negated side of a contrast («а не сиденья»)
     * is not a seat command. Steering-wheel heat and glass heat are not seats.
     */
    fun mentionsSeat(phrase: String): Boolean {
        val tokens = tokensOf(phrase)
        if (tokens.isEmpty()) return false
        val negated = CommandMatch.contrastNegatedTokens(phrase)
        val positiveSeat = tokens.any { isSeatNoun(it) && it !in negated }
        val heat = tokens.any { CommandMatch.isHeatWord(it) }
        val vent = tokens.any { isVentWord(it) }
        val positiveNonSeat = tokens.any { isNonSeatHeatTarget(it) && it !in negated }
        if (!positiveSeat && positiveNonSeat) return false
        if (positiveSeat && (heat || vent)) return true
        if ((heat || vent) && (sidesOf(phrase).any() || wantsAllSeats(phrase))) return true
        // «сиденье пассажира включено» names a seat without a heat word.
        // A lone «сиденье» does not: a tool slot still applies to that phrase.
        if (positiveSeat && sidesOf(phrase).any()) return true
        return positiveSeat && CommandMatch.isStatusInquiry(phrase)
    }

    fun sidesOf(raw: String): Sides {
        val tokens = tokensOf(raw)
        val skip = BooleanArray(tokens.size)
        var front = false
        var rear = false
        var left = false
        var right = false
        var index = 0
        while (index < tokens.size) {
            val relation = relationOf(tokens[index])
            val person = if (relation == null) null else personIndex(tokens, index + 1)
            if (relation != null && person != null) {
                skip[index] = true
                skip[person] = true
                val driver = tokens[person].startsWith("водител")
                when (relation) {
                    Relation.Behind -> {
                        rear = true
                        if (driver) left = true else right = true
                    }
                    Relation.Beside -> {
                        front = true
                        if (driver) right = true else left = true
                    }
                }
                index = person + 1
                continue
            }
            index++
        }
        var driver = false
        var passenger = false
        for (at in tokens.indices) {
            if (skip[at]) continue
            when (CommandMatch.sideFamily(tokens[at])) {
                "left" -> left = true
                "right" -> right = true
                "rear" -> rear = true
                "front" -> front = true
                "passenger" -> passenger = true
                "driver" -> driver = true
            }
            when (rowAt(tokens, at)) {
                Row.Second -> rear = true
                Row.First -> front = true
                null -> Unit
            }
        }
        if (driver) {
            left = true
            front = true
        }
        if (passenger) {
            right = true
            if (!rear) front = true
        }
        return Sides(front = front, rear = rear, left = left, right = right)
    }

    /** «всех сидений» / «оба сиденья» — every seat, not the driver alone. */
    fun wantsAllSeats(phrase: String): Boolean {
        val tokens = tokensOf(phrase)
        if (tokens.none { isSeatNoun(it) }) return false
        return tokens.any { isAllWord(it) }
    }

    fun choose(phrase: String, catalog: ApiCatalog): Choice {
        val seats = catalog.actionTypes.filter { isSeat(it) }
        if (seats.isEmpty()) return Choice.None
        if (wantsAllSeats(phrase)) {
            return if (seats.size == 1) Choice.Unique(seats.first()) else Choice.Ambiguous
        }
        val want = sidesOf(phrase)
        if (!want.any()) {
            if (!unsidedSeatHeat(phrase)) return Choice.None
            val drivers = seats.filter { isDriver(it) }
            return when (drivers.size) {
                1 -> Choice.Unique(drivers.first())
                0 -> Choice.None
                else -> Choice.Ambiguous
            }
        }
        val matching = seats.filter { want.coveredBy(actionSides(it)) }
        return when (matching.size) {
            1 -> Choice.Unique(matching.first())
            0 -> Choice.None
            else -> Choice.Ambiguous
        }
    }

    /**
     * Null when [action] may be written for [phrase].
     * A status question or a bare noun (with or without a side) is not a write:
     * the caller turns a unique seat into a query.
     * A side named without the word «сиденье» («пассажира», «заднее правое»)
     * still rejects a different seat.
     */
    fun writeRejection(phrase: String, action: CatalogAction, catalog: ApiCatalog): String? {
        if (CommandMatch.bareSeatCommand(phrase) && isSeat(action)) return CLARIFY
        if (!aboutSeat(phrase, action)) return null
        if (CommandMatch.seatObjectNegated(phrase)) {
            return if (isSeat(action)) CommandMatch.NEGATION_HOLD else null
        }
        if (CommandMatch.isNegatedCommand(phrase)) return CommandMatch.NEGATION_HOLD
        if (CommandMatch.isStatusInquiry(phrase) || CommandMatch.blocksSeatWrite(phrase)) {
            return when (choose(phrase, catalog)) {
                is Choice.Unique -> null
                Choice.Ambiguous -> CLARIFY
                // A status or a bare noun never authorizes a write, even with no side.
                Choice.None -> CLARIFY
            }
        }
        if (!isSeat(action)) return CLARIFY
        return when (val choice = choose(phrase, catalog)) {
            is Choice.Unique -> if (sameTarget(choice.action, action)) null else CLARIFY
            Choice.Ambiguous -> CLARIFY
            Choice.None -> CLARIFY
        }
    }

    /** Status or a bare seat noun reads this seat instead of writing heat_1. */
    fun querySignal(phrase: String, catalog: ApiCatalog): CatalogSignal? {
        if (!mentionsSeat(phrase)) return null
        if (CommandMatch.isNegatedCommand(phrase) || CommandMatch.seatObjectNegated(phrase)) return null
        if (!CommandMatch.isStatusInquiry(phrase) && !CommandMatch.blocksSeatWrite(phrase)) return null
        val action = (choose(phrase, catalog) as? Choice.Unique)?.action ?: return null
        val signalId = action.signalId ?: return null
        return catalog.signals.firstOrNull { it.id == signalId }
    }

    fun isSeat(action: CatalogAction): Boolean {
        if (action.type != "can_command" || action.write == null) return false
        if (RelativeAdjustSolver.hasSeatModes(action.write)) return true
        return action.signalId?.lowercase()?.contains("seat") == true
    }

    fun actionSides(action: CatalogAction): Sides {
        val id = action.signalId?.lowercase().orEmpty()
        val words = sidesOf(textOf(action))
        return Sides(
            front = words.front || id.contains("front"),
            rear = words.rear || id.contains("rear"),
            left = words.left || id.contains("left"),
            right = words.right || id.contains("right"),
        )
    }

    private fun aboutSeat(phrase: String, action: CatalogAction): Boolean {
        if (mentionsSeat(phrase) || wantsAllSeats(phrase)) return true
        return isSeat(action) && sidesOf(phrase).any()
    }

    private fun unsidedSeatHeat(phrase: String): Boolean {
        if (sidesOf(phrase).any() || wantsAllSeats(phrase)) return false
        return mentionsSeat(phrase)
    }

    private fun isDriver(action: CatalogAction): Boolean {
        val sides = actionSides(action)
        return sides.left && sides.front && !sides.right && !sides.rear
    }

    private fun sameTarget(left: CatalogAction, right: CatalogAction): Boolean {
        if (left.propertyId != null && left.propertyId == right.propertyId) return true
        val signal = left.signalId
        return signal != null && signal == right.signalId
    }

    private fun textOf(action: CatalogAction): String =
        listOfNotNull(action.label).plus(action.voiceAliasesRu).joinToString(" ")

    private fun tokensOf(raw: String): List<String> =
        TextNormalizer.normalize(raw).split(' ').filter { it.isNotEmpty() }

    private fun isSeatNoun(token: String): Boolean =
        token.startsWith("сиден") || token.startsWith("кресл")

    /** Seat ventilation. «вентилятор» is the cabin fan. */
    private fun isVentWord(token: String): Boolean =
        token.startsWith("вентиляц") || token.startsWith("охлаж")

    /** Glass, wheel, and mirror heat are not a seat even if a side word is nearby. */
    private fun isNonSeatHeatTarget(token: String): Boolean =
        token.startsWith("рул") ||
            CommandMatch.isGlassWord(token) ||
            token.startsWith("лоб") ||
            token.startsWith("зеркал")

    private enum class Relation { Behind, Beside }

    private enum class Row { First, Second }

    private fun relationOf(token: String): Relation? = when {
        token == "за" || token == "позади" || token == "сзади" -> Relation.Behind
        token == "рядом" || token == "около" || token == "возле" -> Relation.Beside
        else -> null
    }

    /** Person after «за» / «рядом с», skipping the preposition «с». */
    private fun personIndex(tokens: List<String>, from: Int): Int? {
        var index = from
        var hops = 0
        while (index < tokens.size && hops < 3) {
            val token = tokens[index]
            if (token == "с" || token == "со" || token == "у" || token == "от") {
                index++
                hops++
                continue
            }
            if (token.startsWith("водител") || token.startsWith("пассажир")) return index
            return null
        }
        return null
    }

    /** «второго ряда» is the rear bench. «рядом» is beside, not a row. */
    private fun rowAt(tokens: List<String>, index: Int): Row? {
        if (!isRowNoun(tokens[index])) return null
        val from = (index - 2).coerceAtLeast(0)
        val to = (index + 3).coerceAtMost(tokens.size)
        val window = tokens.subList(from, to)
        val second = window.any { it.startsWith("втор") || it.startsWith("задн") }
        val first = window.any { it.startsWith("перв") || it.startsWith("передн") }
        return when {
            second -> Row.Second
            first -> Row.First
            else -> null
        }
    }

    private fun isRowNoun(token: String): Boolean = token in ROW_NOUNS

    private fun isAllWord(token: String): Boolean =
        token == "все" || token == "всех" || token == "всем" || token == "всеми" ||
            token == "оба" || token.startsWith("обоих") || token.startsWith("обоим") ||
            token.startsWith("кажд")

    private val ROW_NOUNS = setOf(
        "ряд",
        "ряда",
        "ряду",
        "ряде",
        "ряды",
        "рядов",
        "рядам",
        "рядами",
    )
}
