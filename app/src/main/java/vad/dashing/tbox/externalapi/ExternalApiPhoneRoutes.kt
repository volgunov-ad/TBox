package vad.dashing.tbox.externalapi

import org.json.JSONArray
import org.json.JSONObject
import vad.dashing.tbox.bluetooth.PhoneBookCalls
import vad.dashing.tbox.bluetooth.PhoneBookFailReason
import vad.dashing.tbox.bluetooth.PhoneBookLookup
import vad.dashing.tbox.bluetooth.PhoneBookLookupSnapshot
import vad.dashing.tbox.bluetooth.PhoneBookRepository
import vad.dashing.tbox.bluetooth.PhoneBookSnapshot
import vad.dashing.tbox.bluetooth.PhoneCallLogEntry
import vad.dashing.tbox.bluetooth.PhoneContact

/**
 * Phone-book HTTP routes. Error text is fixed and never echoes names, numbers or exception messages.
 */
class ExternalApiPhoneRoutes(
    private val repository: PhoneBookRepository,
) {
    fun contacts(query: Map<String, String>): ExternalApiHttpResponse = guarded {
        val offset = parseOptionalInt(query["offset"], min = 0, max = Int.MAX_VALUE) ?: return@guarded invalid()
        val limit = if (query["limit"].isNullOrBlank()) {
            null
        } else {
            parseOptionalInt(query["limit"], min = 1, max = ExternalApiConstants.PHONE_CONTACTS_MAX_LIMIT)
                ?: return@guarded invalid()
        }
        when (val snapshot = repository.contacts()) {
            is PhoneBookSnapshot.Fail -> fail(snapshot.reason)
            is PhoneBookSnapshot.Ok -> {
                val page = page(snapshot.rows, offset ?: 0, limit)
                val array = JSONArray()
                page.forEach { contact ->
                    array.put(
                        JSONObject()
                            .put("name", contact.name)
                            .put("number", contact.number),
                    )
                }
                ok(
                    JSONObject()
                        .put("contacts", array)
                        .put("total", snapshot.rows.size)
                        .put("offset", offset ?: 0)
                        .put("readAt", snapshot.readAtEpochMs),
                )
            }
        }
    }

    fun calls(query: Map<String, String>): ExternalApiHttpResponse = guarded {
        val limit = if (query["limit"].isNullOrBlank()) {
            null
        } else {
            parseOptionalInt(query["limit"], min = 1, max = ExternalApiConstants.PHONE_CALLS_MAX_LIMIT)
                ?: return@guarded invalid()
        }
        when (val snapshot = repository.calls()) {
            is PhoneBookSnapshot.Fail -> fail(snapshot.reason)
            is PhoneBookSnapshot.Ok -> {
                val rows = if (limit == null) snapshot.rows else snapshot.rows.take(limit)
                val array = JSONArray()
                rows.forEach { call -> array.put(callJson(call)) }
                ok(
                    JSONObject()
                        .put("calls", array)
                        .put("total", snapshot.rows.size)
                        .put("readAt", snapshot.readAtEpochMs),
                )
            }
        }
    }

    fun lookup(body: String): ExternalApiHttpResponse = guarded {
        val json = try {
            JSONObject(body.ifBlank { "{}" })
        } catch (_: Exception) {
            return@guarded invalid()
        }
        val rawName = json.opt("name") as? String ?: return@guarded invalid()
        val normalized = PhoneBookLookup.normalize(rawName)
        if (!PhoneBookLookup.nameAccepted(normalized)) {
            return@guarded invalid()
        }
        val limit = if (!json.has("limit") || json.isNull("limit")) {
            PhoneBookLookup.DEFAULT_LIMIT
        } else {
            val value = json.optInt("limit", Int.MIN_VALUE)
            if (value < PhoneBookLookup.MIN_LIMIT || value > PhoneBookLookup.MAX_LIMIT) {
                return@guarded invalid()
            }
            value
        }
        when (val snapshot = repository.lookup(normalized, limit)) {
            is PhoneBookLookupSnapshot.Fail -> fail(snapshot.fail.reason)
            is PhoneBookLookupSnapshot.Ok -> {
                val array = JSONArray()
                snapshot.matches.forEach { match ->
                    array.put(
                        JSONObject()
                            .put("name", match.name)
                            .put("number", match.number)
                            .put("match", match.match),
                    )
                }
                ok(
                    JSONObject()
                        .put("matches", array)
                        .put("total", snapshot.total)
                        .put("readAt", snapshot.readAtEpochMs),
                )
            }
        }
    }

    private fun callJson(call: PhoneCallLogEntry): JSONObject {
        val time = PhoneBookCalls.formatTime(call.timeMs)
        return JSONObject()
            .put("name", call.name)
            .put("number", call.number)
            .put("type", PhoneBookCalls.typeName(call.typeCode))
            .put("typeCode", call.typeCode)
            .put("time", time ?: JSONObject.NULL)
            .put("timeMs", call.timeMs)
            .put("timeRaw", PhoneBookCalls.timeRaw(call.timeMs))
    }

    private fun page(rows: List<PhoneContact>, offset: Int, limit: Int?): List<PhoneContact> {
        if (offset >= rows.size) return emptyList()
        val from = offset.coerceAtLeast(0)
        val to = if (limit == null) rows.size else (from + limit).coerceAtMost(rows.size)
        return rows.subList(from, to)
    }

    private fun parseOptionalInt(raw: String?, min: Int, max: Int): Int? {
        if (raw.isNullOrBlank()) return if (min == 0) 0 else null
        val value = raw.toIntOrNull() ?: return null
        if (value < min || value > max) return null
        return value
    }

    private fun fail(reason: PhoneBookFailReason): ExternalApiHttpResponse = when (reason) {
        PhoneBookFailReason.NOT_SUPPORTED ->
            error(501, "not_supported", "Phone book is not supported on this head unit")
        PhoneBookFailReason.NO_PHONE ->
            error(409, "phone_not_connected", "Phone is not connected")
        PhoneBookFailReason.NOT_READY ->
            error(409, "phonebook_not_ready", "Phone book is not ready")
        PhoneBookFailReason.LOADING ->
            error(503, "phonebook_loading", "Phone book is still loading", retryAfter = "3")
        PhoneBookFailReason.UNAVAILABLE ->
            error(503, "phonebook_unavailable", "Phone book is unavailable")
    }

    private fun invalid(): ExternalApiHttpResponse =
        error(400, "invalid_request", "Invalid phone request")

    private fun ok(json: JSONObject): ExternalApiHttpResponse =
        ExternalApiHttpResponse(
            status = 200,
            body = json.toString(),
            headers = NO_STORE,
        )

    private fun error(
        status: Int,
        code: String,
        message: String,
        retryAfter: String? = null,
    ): ExternalApiHttpResponse {
        val headers = if (retryAfter == null) {
            NO_STORE
        } else {
            NO_STORE + ("Retry-After" to retryAfter)
        }
        return ExternalApiHttpResponse(
            status = status,
            body = JSONObject()
                .put("error", JSONObject().put("code", code).put("message", message))
                .toString(),
            headers = headers,
        )
    }

    private inline fun guarded(block: () -> ExternalApiHttpResponse): ExternalApiHttpResponse =
        try {
            block()
        } catch (_: Exception) {
            error(503, "phonebook_unavailable", "Phone book is unavailable")
        }

    companion object {
        private val NO_STORE = mapOf("Cache-Control" to "no-store")
    }
}
