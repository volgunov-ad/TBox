package vad.dashing.tbox.radio

/**
 * Line protocol between TBox and the privileged A9 radio helper.
 * Band ids match Broadcast Radio / IWTRadioService: 0 AM, 1 FM.
 */
internal object A9RadioHalProtocol {
    const val PORT = 8771
    const val HELPER_NAME = "a9radio"
    const val MAIN_CLASS = "vad.dashing.tbox.radio.A9RadioHalMain"
    const val HELPER_VERSION = "1"

    data class Snapshot(
        val available: Boolean,
        val band: RadioBand,
        val frequencyRaw: Int,
        val muted: Boolean,
        val stationName: String?,
        val bandConfirmed: Boolean,
        val error: String? = null,
    )

    fun snapshotCommand(): String = "SNAPSHOT"
    fun muteCommand(muted: Boolean): String = "MUTE ${if (muted) 1 else 0}"
    fun seekCommand(next: Boolean): String = "SEEK ${if (next) 1 else 0}"
    fun bandCommand(band: RadioBand): String =
        "BAND ${if (band == RadioBand.AM) 0 else 1}"
    fun closeCommand(): String = "CLOSE"
    fun pingCommand(): String = "PING"

    fun parseSnapshot(line: String?): Snapshot {
        val text = line?.trim().orEmpty()
        if (!text.startsWith("OK ")) {
            return Snapshot(
                available = false,
                band = RadioBand.FM,
                frequencyRaw = 0,
                muted = true,
                stationName = null,
                bandConfirmed = false,
                error = text.removePrefix("ERR ").ifBlank { "no helper reply" },
            )
        }
        val fields = linkedMapOf<String, String>()
        text.removePrefix("OK ").split(' ').forEach { token ->
            val eq = token.indexOf('=')
            if (eq > 0) {
                fields[token.substring(0, eq)] = token.substring(eq + 1)
            }
        }
        val bandValue = fields["band"]?.toIntOrNull()
        val band = if (bandValue == 0) RadioBand.AM else RadioBand.FM
        val name = fields["name"]?.replace('_', ' ')?.trim()?.takeIf { it.isNotEmpty() && it != "-" }
        return Snapshot(
            available = fields["available"] == "1",
            band = band,
            frequencyRaw = fields["freq"]?.toIntOrNull() ?: 0,
            muted = fields["muted"] != "0",
            stationName = name,
            bandConfirmed = bandValue == 0 || bandValue == 1,
        )
    }

    fun encodeSnapshot(snapshot: Snapshot): String {
        if (!snapshot.available) {
            return "ERR ${snapshot.error ?: "unavailable"}"
        }
        val name = snapshot.stationName?.trim()?.replace(' ', '_')?.ifBlank { "-" } ?: "-"
        val band = if (snapshot.band == RadioBand.AM) 0 else 1
        return "OK available=1 band=$band freq=${snapshot.frequencyRaw} " +
            "muted=${if (snapshot.muted) 1 else 0} name=$name"
    }
}
