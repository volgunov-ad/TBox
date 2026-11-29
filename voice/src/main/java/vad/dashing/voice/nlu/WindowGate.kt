package vad.dashing.voice.nlu

import vad.dashing.voice.api.ApiCatalog
import vad.dashing.voice.api.CatalogAction

/**
 * Side and object check for window commands.
 * Local matching and the cloud tool path both use it: a model that returns
 * rear-left for «открой заднее стекло», or the sunroof for «открой окна»,
 * must not write.
 */
internal object WindowGate {
    const val CLARIFY = "Уточните какое стекло"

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

    /** Null when [action] may be written for [phrase]. */
    fun rejection(phrase: String, action: CatalogAction, catalog: ApiCatalog): String? {
        if (!mentionsWindowPosition(phrase)) return null
        if (isSunroof(action) || isTrunk(action)) return CLARIFY
        val panes = catalog.actionTypes.filter { isPane(it) }
        val want = sidesOf(phrase)
        if (isPluralGlass(phrase) && !want.any()) {
            return if (isAllWindows(action)) null else CLARIFY
        }
        if (want.any()) {
            val matching = panes.filter { want.coveredBy(actionSides(it)) }
            if (matching.size != 1) return CLARIFY
            if (matching.first().propertyId != action.propertyId) return CLARIFY
            return null
        }
        if (isAllWindows(action)) return null
        if (panes.size > 1) return CLARIFY
        if (panes.size == 1 && panes.first().propertyId == action.propertyId) return null
        return CLARIFY
    }

    fun isPane(action: CatalogAction): Boolean {
        if (action.type != "can_command" || action.write == null) return false
        val id = action.signalId?.lowercase().orEmpty()
        if (id.startsWith("window_") && id != "window_pos") return true
        val text = textOf(action)
        if (text.contains("обогрев") || text.contains("подогрев")) return false
        if (text.split(' ').any { it == "все" }) return false
        val glass = text.split(' ').any { it.startsWith("стекл") || it.startsWith("окн") }
        return glass && actionSides(action).any()
    }

    fun sidesOf(raw: String): Sides {
        val tokens = TextNormalizer.normalize(raw).split(' ').filter { it.isNotEmpty() }
        fun has(prefix: String) = tokens.any { it.startsWith(prefix) }
        val driver = has("водител")
        val passenger = has("пассажир")
        return Sides(
            front = has("перед") || driver || passenger,
            rear = has("задн"),
            left = has("лев") || driver,
            right = has("прав") || passenger,
        )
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

    private fun mentionsWindowPosition(phrase: String): Boolean {
        val tokens = TextNormalizer.normalize(phrase).split(' ').filter { it.isNotEmpty() }
        val glass = tokens.any { it.startsWith("стекл") || it.startsWith("окн") || it == "окон" }
        if (!glass) return false
        val heatOrBlow = tokens.any {
            it.startsWith("обогрев") || it.startsWith("подогрев") || it.startsWith("обдув")
        }
        if (!heatOrBlow) return true
        return tokens.any { wordMatchesOpen(it) }
    }

    private fun wordMatchesOpen(token: String): Boolean =
        token.startsWith("откро") || token.startsWith("приоткро") ||
            token.startsWith("закро") || token.startsWith("закры")

    private fun isPluralGlass(phrase: String): Boolean {
        val tokens = TextNormalizer.normalize(phrase).split(' ')
        return tokens.any { it == "окна" || it == "стекла" || it == "окон" }
    }

    private fun isAllWindows(action: CatalogAction): Boolean {
        if (action.type != "can_command" || action.write == null) return false
        if (isPane(action) || isSunroof(action)) return false
        val text = textOf(action)
        val tokens = text.split(' ')
        val glass = tokens.any { it.startsWith("стекл") || it.startsWith("окн") }
        if (!glass) return false
        if (tokens.any { it == "все" }) return true
        return !sidesOf(text).any()
    }

    private fun isSunroof(action: CatalogAction): Boolean {
        val id = action.signalId?.lowercase().orEmpty()
        if (id == "sunroof" || id.contains("sunroof")) return true
        return textOf(action).split(' ').any { it.startsWith("люк") }
    }

    private fun isTrunk(action: CatalogAction): Boolean {
        val id = action.signalId?.lowercase().orEmpty()
        if (id.contains("trunk")) return true
        return textOf(action).split(' ').any { it.startsWith("багажник") }
    }

    private fun textOf(action: CatalogAction): String =
        TextNormalizer.normalize(
            listOfNotNull(action.label).plus(action.voiceAliasesRu).joinToString(" "),
        )
}
