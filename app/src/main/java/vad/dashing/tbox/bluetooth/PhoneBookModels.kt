package vad.dashing.tbox.bluetooth

/** One phone-book row: a name plus one number. [toString] never prints either. */
data class PhoneContact(
    val name: String,
    val number: String,
) {
    override fun toString(): String = "PhoneContact"
}

/** One call-log row. [toString] never prints the name or number. */
data class PhoneCallLogEntry(
    val name: String,
    val number: String,
    val typeCode: Int,
    val timeMs: Long,
) {
    override fun toString(): String = "PhoneCallLogEntry(typeCode=$typeCode)"
}

enum class PhoneBookFailReason {
    NOT_SUPPORTED,
    NO_PHONE,
    NOT_READY,
    UNAVAILABLE,
    LOADING,
}

sealed class PhoneBookRead<out T> {
    data class Ok<T>(val rows: List<T>, val readAtEpochMs: Long) : PhoneBookRead<T>()
    data class Fail(val reason: PhoneBookFailReason) : PhoneBookRead<Nothing>()
}

data class PhoneLookupMatch(
    val name: String,
    val number: String,
    val match: String,
) {
    override fun toString(): String = "PhoneLookupMatch(match=$match)"
}

data class PhoneLookupRequest(
    val name: String,
    val limit: Int,
) {
    override fun toString(): String = "PhoneLookupRequest(limit=$limit)"
}
