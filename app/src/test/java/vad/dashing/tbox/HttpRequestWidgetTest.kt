package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpRequestWidgetTest {

    @Test
    fun parseHttpRequestWidgetYaml_appliesDefaults() {
        val cfg = parseHttpRequestWidgetYaml("url: 'http://example.com'").getOrThrow()
        assertEquals("http://example.com", cfg.url)
        assertEquals("get", cfg.method)
        assertEquals(DEFAULT_HTTP_REQUEST_TIMEOUT_SECONDS, cfg.timeoutSeconds)
        assertTrue(cfg.verifySsl)
    }

    @Test
    fun parseHttpRequestWidgetYaml_parsesHeadersPayloadAndOptions() {
        val cfg = parseHttpRequestWidgetYaml(
            """
            url: 'https://example.com/api'
            method: POST
            headers:
                authorization: 'Bearer token'
                content-type: 'application/json'
            payload: '{"entity_id":"timer.test"}'
            timeout: 3
            verify_ssl: false
            insecure_cipher: true
            skip_url_encoding: true
            """.trimIndent()
        ).getOrThrow()

        assertEquals("post", cfg.method)
        assertEquals("Bearer token", cfg.headers["authorization"])
        assertEquals("application/json", cfg.headers["content-type"])
        assertEquals("""{"entity_id":"timer.test"}""", cfg.payload)
        assertEquals(3, cfg.timeoutSeconds)
        assertFalse(cfg.verifySsl)
        assertTrue(cfg.insecureCipher)
        assertTrue(cfg.skipUrlEncoding)
    }

    @Test
    fun parseHttpRequestWidgetYaml_rejectsDefaultUrl() {
        val result = parseHttpRequestWidgetYaml(DEFAULT_HTTP_REQUEST_WIDGET_YAML)
        assertTrue(result.isFailure)
    }

    @Test
    fun httpRequestWidgetIsSuccess_onlyAcceptsSuccessResult() {
        assertTrue(httpRequestWidgetIsSuccess(HttpRequestWidgetResult.Success(204)))
        assertFalse(httpRequestWidgetIsSuccess(HttpRequestWidgetResult.Failure("HTTP 500", 500)))
    }

    @Test
    fun httpRequestYamlFromClipboardCoordinates_rewritesRawCoordinates() {
        assertEquals(
            "url: \"yandexnavi://build_route_on_map?lat_to=57.650525&lon_to=39.824286\"",
            httpRequestYamlFromClipboardCoordinates(
                "57.650525, 39.824286",
                HttpRequestYandexNaviKind.BUILD_ROUTE,
            ),
        )
        assertEquals(
            "url: \"yandexnavi://show_point_on_map?lat=57.650525&lon=39.824286\"",
            httpRequestYamlFromClipboardCoordinates(
                "57.650525 39.824286",
                HttpRequestYandexNaviKind.SHOW_POINT,
            ),
        )
    }

    @Test
    fun httpRequestYamlFromClipboardCoordinates_rewritesYandexMapsLinks() {
        assertEquals(
            "url: \"yandexnavi://build_route_on_map?lat_to=57.650525&lon_to=39.824286\"",
            httpRequestYamlFromClipboardCoordinates(
                "https://yandex.ru/maps/?ll=39.824286%2C57.650525&z=16",
                HttpRequestYandexNaviKind.BUILD_ROUTE,
            ),
        )
        assertEquals(
            "url: \"yandexnavi://show_point_on_map?lat=57.650525&lon=39.824286\"",
            httpRequestYamlFromClipboardCoordinates(
                "https://yandex.ru/maps/?pt=39.824286,57.650525",
                HttpRequestYandexNaviKind.SHOW_POINT,
            ),
        )
    }

    @Test
    fun httpRequestYamlFromClipboardCoordinates_rejectsUnrecognizedClipboard() {
        assertEquals(
            null,
            httpRequestYamlFromClipboardCoordinates(null, HttpRequestYandexNaviKind.BUILD_ROUTE),
        )
        assertEquals(
            null,
            httpRequestYamlFromClipboardCoordinates("", HttpRequestYandexNaviKind.SHOW_POINT),
        )
        assertEquals(
            null,
            httpRequestYamlFromClipboardCoordinates("hello", HttpRequestYandexNaviKind.BUILD_ROUTE),
        )
        assertEquals(
            null,
            httpRequestYamlFromClipboardCoordinates(
                "https://example.com/not-a-map",
                HttpRequestYandexNaviKind.SHOW_POINT,
            ),
        )
    }

    @Test
    fun httpRequestYamlNeedsOverwriteConfirm_skipsDefaultAndBlank() {
        assertFalse(httpRequestYamlNeedsOverwriteConfirm(DEFAULT_HTTP_REQUEST_WIDGET_YAML))
        assertFalse(httpRequestYamlNeedsOverwriteConfirm("  $DEFAULT_HTTP_REQUEST_WIDGET_YAML  "))
        assertFalse(httpRequestYamlNeedsOverwriteConfirm(""))
        assertFalse(httpRequestYamlNeedsOverwriteConfirm("   \n"))
    }

    @Test
    fun httpRequestYamlNeedsOverwriteConfirm_requiresConfirmForEditedYaml() {
        assertTrue(
            httpRequestYamlNeedsOverwriteConfirm(
                "url: \"https://example.com/api\"\nmethod: POST",
            ),
        )
        assertTrue(
            httpRequestYamlNeedsOverwriteConfirm(
                "url: \"yandexnavi://build_route_on_map?lat_to=57.65&lon_to=39.82\"",
            ),
        )
    }
}
