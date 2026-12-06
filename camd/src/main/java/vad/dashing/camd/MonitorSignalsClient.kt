package vad.dashing.camd

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

data class MonitorSignalSample(
    val id: String,
    val available: Boolean,
    val number: Double? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

class MonitorSignalsHttpException(
    val httpStatus: Int,
    message: String,
) : Exception(message)

/**
 * Minimal HTTP client for `GET /v1/signals` on the same head unit (127.0.0.1).
 * Mirrors the mqtt/voice local Monitor path without pulling OkHttp into `:camd`.
 */
object MonitorSignalsClient {
    fun fetch(
        port: Int,
        token: String,
        ids: List<String>,
        source: String,
    ): List<MonitorSignalSample> {
        require(port > 0) { "port required" }
        require(token.isNotBlank()) { "token required" }
        require(ids.isNotEmpty()) { "ids required" }
        val url = URL(
            "http://127.0.0.1:$port/v1/signals?ids=${ids.joinToString(",")}&source=$source",
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 4_000
            readTimeout = 8_000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { input ->
                BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).readText()
            }.orEmpty()
            if (code !in 200..299) {
                throw MonitorSignalsHttpException(code, errorMessage(body) ?: "HTTP $code")
            }
            return parseSignals(body)
        } finally {
            connection.disconnect()
        }
    }

    fun parseSignals(raw: String): List<MonitorSignalSample> {
        val array = JSONObject(raw).optJSONArray("signals") ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                add(parseOne(item))
            }
        }
    }

    private fun parseOne(item: JSONObject): MonitorSignalSample {
        val available = item.optBoolean("available")
        var number: Double? = null
        var latitude: Double? = null
        var longitude: Double? = null
        if (available && !item.isNull("value")) {
            when (val raw = item.opt("value")) {
                is Number -> number = raw.toDouble()
                is JSONObject -> {
                    latitude = raw.optDoubleOrNull("latitude")
                    longitude = raw.optDoubleOrNull("longitude")
                }
            }
        }
        return MonitorSignalSample(
            id = item.optString("id"),
            available = available,
            number = number,
            latitude = latitude,
            longitude = longitude,
        )
    }

    private fun errorMessage(raw: String): String? {
        if (raw.isBlank()) return null
        return runCatching {
            val err = JSONObject(raw).optJSONObject("error") ?: return null
            listOf(err.optString("code"), err.optString("message"))
                .filter { it.isNotBlank() }
                .joinToString(": ")
                .ifBlank { null }
        }.getOrNull()
    }

    private fun JSONObject.optDoubleOrNull(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        return optDouble(key).takeIf { !it.isNaN() }
    }
}
