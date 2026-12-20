package vad.dashing.tbox

import java.util.Locale
import vad.dashing.tbox.location.GeoCoordinateParse

internal enum class HttpRequestYandexNaviKind {
    BUILD_ROUTE,
    SHOW_POINT,
}

/**
 * Rewrite the HTTP-widget YAML from clipboard text: raw coordinates or a
 * Yandex Maps link. Returns null when lat/lon cannot be extracted.
 */
internal fun httpRequestYamlFromClipboardCoordinates(
    clipboard: String?,
    kind: HttpRequestYandexNaviKind,
): String? {
    val point = GeoCoordinateParse.parse(clipboard) ?: return null
    val lat = formatHttpRequestClipboardCoord(point.lat)
    val lon = formatHttpRequestClipboardCoord(point.lon)
    val url = when (kind) {
        HttpRequestYandexNaviKind.BUILD_ROUTE ->
            "yandexnavi://build_route_on_map?lat_to=$lat&lon_to=$lon"
        HttpRequestYandexNaviKind.SHOW_POINT ->
            "yandexnavi://show_point_on_map?lat=$lat&lon=$lon"
    }
    return "url: \"$url\""
}

internal fun formatHttpRequestClipboardCoord(value: Double): String {
    val raw = String.format(Locale.US, "%.8f", value).trimEnd('0').trimEnd('.')
    return if (raw == "-0") "0" else raw
}
