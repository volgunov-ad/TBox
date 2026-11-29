package vad.dashing.voice.nlu

import vad.dashing.voice.api.ApiCatalog
import vad.dashing.voice.api.CatalogAction
import vad.dashing.voice.api.CatalogSignal

/**
 * Side check for seat heat and ventilation.
 * «подогрев сиденья» may mean the driver seat. A named side
 * (passenger, rear, right, left) must hit that seat, or be refused
 * when the side is ambiguous or missing from the catalog.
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

    fun mentionsSeat(phrase: String): Boolean {
        val tokens = TextNormalizer.normalize(phrase).split(' ').filter { it.isNotEmpty() }
        val seat = tokens.any { it.startsWith("сиден") }
        if (!seat) return false
        return tokens.any {
            it.startsWith("подогрев") ||
                it.startsWith("обогрев") ||
                it.startsWith("нагрев") ||
                it.startsWith("вентиляц") ||
                it.startsWith("вентил")
        }
    }

    fun sidesOf(raw: String): Sides {
        val tokens = TextNormalizer.normalize(raw).split(' ').filter { it.isNotEmpty() }
        var front = false
        var rear = false
        var left = false
        var right = false
        var passenger = false
        var driver = false
        for (token in tokens) {
            when (CommandMatch.sideFamily(token)) {
                "left" -> left = true
                "right" -> right = true
                "rear" -> rear = true
                "front" -> front = true
                "passenger" -> passenger = true
                "driver" -> driver = true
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

    fun choose(phrase: String, catalog: ApiCatalog): Choice {
        if (!mentionsSeat(phrase)) return Choice.None
        val seats = catalog.actionTypes.filter { isSeat(it) }
        val want = sidesOf(phrase)
        if (!want.any()) {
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
     * A status question or a bare unsided noun is not a write rejection:
     * the caller turns those into a query.
     */
    fun writeRejection(phrase: String, action: CatalogAction, catalog: ApiCatalog): String? {
        if (!mentionsSeat(phrase)) return null
        if (CommandMatch.isNegatedCommand(phrase)) return CommandMatch.NEGATION_HOLD
        if (CommandMatch.isStatusInquiry(phrase) || CommandMatch.blocksSeatWrite(phrase)) {
            return when (val choice = choose(phrase, catalog)) {
                is Choice.Unique -> null
                Choice.Ambiguous -> CLARIFY
                Choice.None -> if (sidesOf(phrase).any()) CLARIFY else null
            }
        }
        if (!isSeat(action)) return CLARIFY
        return when (val choice = choose(phrase, catalog)) {
            is Choice.Unique -> if (sameTarget(choice.action, action)) null else CLARIFY
            Choice.Ambiguous -> CLARIFY
            Choice.None -> CLARIFY
        }
    }

    /** Status or bare «подогрев сиденья» reads this seat instead of writing heat_1. */
    fun querySignal(phrase: String, catalog: ApiCatalog): CatalogSignal? {
        if (!mentionsSeat(phrase)) return null
        if (CommandMatch.isNegatedCommand(phrase)) return null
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
}
