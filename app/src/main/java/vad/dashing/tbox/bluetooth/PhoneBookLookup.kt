package vad.dashing.tbox.bluetooth

/**
 * Name search over already-read phone-book rows. Does not pick a single number.
 * Empty names never match. Cases, diminutives and fuzzy search are out of scope.
 */
object PhoneBookLookup {
    const val MIN_NAME_CHARS = 2
    const val MAX_NAME_CHARS = 100
    const val DEFAULT_LIMIT = 5
    const val MIN_LIMIT = 1
    const val MAX_LIMIT = 50

    private val punctuation = Regex("[\\p{Punct}«»„“”]+")
    private val spaces = Regex("\\s+")

    fun normalize(raw: String): String {
        val lowered = raw.lowercase().replace('ё', 'е')
        val stripped = punctuation.replace(lowered, " ")
        return spaces.replace(stripped, " ").trim()
    }

    fun nameAccepted(normalized: String): Boolean =
        normalized.length in MIN_NAME_CHARS..MAX_NAME_CHARS

    fun search(
        contacts: List<PhoneContact>,
        query: String,
        limit: Int,
    ): Pair<List<PhoneLookupMatch>, Int> {
        val needle = normalize(query)
        if (!nameAccepted(needle)) return emptyList<PhoneLookupMatch>() to 0
        val needleWords = words(needle)
        val ranked = ArrayList<PhoneLookupMatch>()
        val seen = HashSet<String>()
        for (contact in contacts) {
            if (contact.name.isBlank()) continue
            val hay = normalize(contact.name)
            if (hay.isEmpty()) continue
            val rank = rank(hay, needle, needleWords) ?: continue
            val key = contact.name + "\u0000" + contact.number + "\u0000" + rank
            if (!seen.add(key)) continue
            ranked.add(PhoneLookupMatch(contact.name, contact.number, rank))
        }
        ranked.sortWith(compareBy({ rankOrder(it.match) }, { it.name }, { it.number }))
        val total = ranked.size
        val capped = limit.coerceIn(MIN_LIMIT, MAX_LIMIT)
        return ranked.take(capped) to total
    }

    internal fun rank(hay: String, needle: String, needleWords: List<String>): String? {
        if (hay == needle) return "exact"
        val hayWords = words(hay)
        if (needleWords.isNotEmpty() && needleWords.all { it in hayWords }) return "words"
        if (needleWords.isNotEmpty() && needleWords.all { word -> hayWords.any { it.startsWith(word) } }) {
            return "prefix"
        }
        if (hay.contains(needle)) return "contains"
        return null
    }

    private fun words(normalized: String): List<String> =
        if (normalized.isEmpty()) emptyList() else normalized.split(' ')

    private fun rankOrder(match: String): Int = when (match) {
        "exact" -> 0
        "words" -> 1
        "prefix" -> 2
        "contains" -> 3
        else -> 4
    }
}
