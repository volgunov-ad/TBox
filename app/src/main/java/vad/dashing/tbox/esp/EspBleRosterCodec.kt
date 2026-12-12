package vad.dashing.tbox.esp

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Last-known companion BLE roster (buttons / phones / relays) for UI after HU reboot
 * when a truncated `bleStatus` never lands. Not written to companion NVS.
 */
data class EspBleRosterSnapshot(
    val bleOn: Boolean = false,
    val macs: List<String> = emptyList(),
    val keyed: List<String> = emptyList(),
    val phones: List<EspPhoneDevice> = emptyList(),
    val relays: List<EspRelayDevice> = emptyList(),
) {
    val isEmpty: Boolean
        get() = macs.isEmpty() && phones.isEmpty() && relays.isEmpty() && !bleOn
}

object EspBleRosterCodec {
    fun encode(snapshot: EspBleRosterSnapshot): String {
        val o = JSONObject()
        o.put("bleOn", snapshot.bleOn)
        o.put("macs", JSONArray(snapshot.macs.map(::normalizeEspBleMac).filter { it.isNotEmpty() }))
        o.put(
            "keyed",
            JSONArray(snapshot.keyed.map(::normalizeEspBleMac).filter { it.isNotEmpty() }),
        )
        val phones = JSONArray()
        for (phone in snapshot.phones) {
            val id = phone.id.trim().lowercase(Locale.US)
            if (id.isEmpty()) continue
            phones.put(
                JSONObject()
                    .put("id", id)
                    .put("name", phone.name.trim()),
            )
        }
        o.put("phones", phones)
        val relays = JSONArray()
        for (relay in snapshot.relays) {
            val id = relay.id.trim().lowercase(Locale.US)
            if (id.isEmpty()) continue
            relays.put(
                JSONObject()
                    .put("id", id)
                    .put("name", relay.name.trim())
                    .put("mask", relay.mask and 0xFF),
            )
        }
        o.put("relays", relays)
        return o.toString()
    }

    fun decode(raw: String): EspBleRosterSnapshot {
        if (raw.isBlank()) return EspBleRosterSnapshot()
        return runCatching {
            val o = JSONObject(raw)
            val macs = parseStringList(o.optJSONArray("macs")).map(::normalizeEspBleMac)
                .filter { it.isNotEmpty() }
                .distinct()
            val keyed = parseStringList(o.optJSONArray("keyed")).map(::normalizeEspBleMac)
                .filter { it.isNotEmpty() }
                .distinct()
            val phones = ArrayList<EspPhoneDevice>()
            val phonesArr = o.optJSONArray("phones")
            if (phonesArr != null) {
                for (i in 0 until phonesArr.length()) {
                    val item = phonesArr.optJSONObject(i) ?: continue
                    val id = item.optString("id", "").trim().lowercase(Locale.US)
                    if (id.isEmpty()) continue
                    phones.add(
                        EspPhoneDevice(
                            id = id,
                            name = item.optString("name", "").trim().ifBlank { id },
                        ),
                    )
                }
            }
            val relays = ArrayList<EspRelayDevice>()
            val relaysArr = o.optJSONArray("relays")
            if (relaysArr != null) {
                for (i in 0 until relaysArr.length()) {
                    val item = relaysArr.optJSONObject(i) ?: continue
                    val id = item.optString("id", "").trim().lowercase(Locale.US)
                    if (id.isEmpty()) continue
                    relays.add(
                        EspRelayDevice(
                            id = id,
                            name = item.optString("name", "").trim().ifBlank {
                                defaultRelayName(id)
                            },
                            online = false,
                            mask = item.optInt("mask", 0) and 0xFF,
                        ),
                    )
                }
            }
            EspBleRosterSnapshot(
                bleOn = o.optBoolean("bleOn", false),
                macs = macs,
                keyed = keyed,
                phones = phones,
                relays = relays,
            )
        }.getOrDefault(EspBleRosterSnapshot())
    }

    fun defaultRelayName(id: String): String {
        val tail = id.trim().lowercase(Locale.US).takeLast(4)
        return if (tail.isEmpty()) "Relay" else "Relay-${tail.uppercase(Locale.US)}"
    }

    private fun parseStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }
}
