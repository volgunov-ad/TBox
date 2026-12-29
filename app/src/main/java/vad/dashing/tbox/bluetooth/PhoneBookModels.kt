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

/** What the stock service reports right now. Cheap to read; decides whether cached rows still apply. */
sealed class PhoneBookLink {
    data object NoPhone : PhoneBookLink()
    data object Unavailable : PhoneBookLink()

    /**
     * [deviceKey] identifies the connected phone and stays in memory only.
     * A mark is the row count, or [NOT_READY] while that list is missing or loading.
     */
    data class Connected(
        val deviceKey: String,
        val contactsMark: Int,
        val callsMark: Int,
    ) : PhoneBookLink() {
        override fun toString(): String = "Connected"
    }

    companion object {
        const val NOT_READY = -1
    }
}
