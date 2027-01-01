package vad.dashing.tbox.externalapi

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vad.dashing.tbox.bluetooth.ContactsSyncAutomation
import vad.dashing.tbox.bluetooth.PhoneBookFailReason
import vad.dashing.tbox.bluetooth.PhoneBookLink
import vad.dashing.tbox.bluetooth.PhoneBookRead
import vad.dashing.tbox.bluetooth.PhoneBookRepository
import vad.dashing.tbox.bluetooth.PhoneBookSource
import vad.dashing.tbox.bluetooth.PhoneCallLogEntry
import vad.dashing.tbox.bluetooth.PhoneContact
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ExternalApiPhoneRoutesTest {
    @Test
    fun phoneRoutes_requireBearerAndNoStore() {
        val router = router(FakeSource())
        val unauthorized = router.handle(
            "GET",
            ExternalApiConstants.PATH_PHONE_CONTACTS,
            emptyMap(),
            emptyMap(),
            "",
        )
        assertEquals(401, unauthorized.status)
        assertEquals("no-store", unauthorized.headers["Cache-Control"])
    }

    @Test
    fun contacts_pagesAndWorksWithDangerousOff() {
        val source = FakeSource()
        val router = router(source, dangerous = false)
        val response = authorized(
            router,
            "GET",
            ExternalApiConstants.PATH_PHONE_CONTACTS,
            mapOf("offset" to "1", "limit" to "1"),
        )
        assertEquals(200, response.status)
        assertEquals("no-store", response.headers["Cache-Control"])
        val json = JSONObject(response.body)
        assertEquals(2, json.getInt("total"))
        assertEquals(1, json.getInt("offset"))
        assertEquals(1, json.getJSONArray("contacts").length())
        assertEquals("Beta", json.getJSONArray("contacts").getJSONObject(0).getString("name"))
        assertEquals(0, source.syncCalls.get())
    }

    @Test
    fun calls_mapTypesAndUnixTime() {
        val router = router(FakeSource())
        val response = authorized(router, "GET", ExternalApiConstants.PATH_PHONE_CALLS, emptyMap())
        assertEquals(200, response.status)
        val call = JSONObject(response.body).getJSONArray("calls").getJSONObject(0)
        assertEquals("incoming", call.getString("type"))
        assertEquals(1, call.getInt("typeCode"))
        assertEquals(1_798_485_780_000L, call.getLong("timeMs"))
        assertFalse(call.isNull("time"))
    }

    @Test
    fun lookup_returnsMatchesWithoutDangerousToggle() {
        val router = router(FakeSource(), dangerous = false)
        val response = authorized(
            router,
            "POST",
            ExternalApiConstants.PATH_PHONE_CONTACTS_LOOKUP,
            emptyMap(),
            """{"name":"Alpha","limit":5}""",
        )
        assertEquals(200, response.status)
        val json = JSONObject(response.body)
        assertEquals(1, json.getInt("total"))
        assertEquals("exact", json.getJSONArray("matches").getJSONObject(0).getString("match"))
    }

    @Test
    fun lookup_invalidName_doesNotEchoInput() {
        val router = router(FakeSource())
        val secret = "ZedSecret"
        val response = authorized(
            router,
            "POST",
            ExternalApiConstants.PATH_PHONE_CONTACTS_LOOKUP,
            emptyMap(),
            """{"name":"Z"}""",
        )
        assertEquals(400, response.status)
        assertFalse(response.body.contains(secret))
        assertFalse(response.body.contains("\"Z\""))
        val tooShort = authorized(
            router,
            "POST",
            ExternalApiConstants.PATH_PHONE_CONTACTS_LOOKUP,
            emptyMap(),
            """{"name":"$secret"}""",
        )
        // valid length; this assertion is about the short-name error above
        assertEquals(200, tooShort.status)
        assertFalse(
            authorized(
                router,
                "POST",
                ExternalApiConstants.PATH_PHONE_CONTACTS_LOOKUP,
                emptyMap(),
                """{"name":"Q"}""",
            ).body.contains("Q"),
        )
    }

    @Test
    fun lookup_nonStringNameIs400() {
        val source = FakeSource()
        val router = router(source)
        listOf("""{"name":null}""", """{"name":123}""", "{}", "[", """{"name":["Alpha"]}""").forEach { body ->
            val response = authorized(
                router,
                "POST",
                ExternalApiConstants.PATH_PHONE_CONTACTS_LOOKUP,
                emptyMap(),
                body,
            )
            assertEquals(body, 400, response.status)
        }
        assertEquals(0, source.contactReads.get())
    }

    @Test
    fun errors_coverReadyPhoneAndSupport() {
        val disconnected = FakeSource().apply { connected = false }
        val noPhone = authorized(
            router(disconnected),
            "GET",
            ExternalApiConstants.PATH_PHONE_CONTACTS,
            emptyMap(),
        )
        assertEquals(409, noPhone.status)
        assertEquals("phone_not_connected", JSONObject(noPhone.body).getJSONObject("error").getString("code"))

        val missing = authorized(
            router(FakeSource().apply { serviceMissing = true }),
            "GET",
            ExternalApiConstants.PATH_PHONE_CONTACTS,
            emptyMap(),
        )
        assertEquals(503, missing.status)
        assertEquals("phonebook_unavailable", JSONObject(missing.body).getJSONObject("error").getString("code"))

        val notReady = FakeSource().apply { contactFail = PhoneBookFailReason.NOT_READY }
        val ready = authorized(
            router(notReady),
            "GET",
            ExternalApiConstants.PATH_PHONE_CONTACTS,
            emptyMap(),
        )
        assertEquals(409, ready.status)
        assertEquals("phonebook_not_ready", JSONObject(ready.body).getJSONObject("error").getString("code"))

        val a10 = FakeSource().apply { kind = ContactsSyncAutomation.HeadUnitKind.A10 }
        val a10Router = router(a10)
        val a10Contacts = authorized(
            a10Router,
            "GET",
            ExternalApiConstants.PATH_PHONE_CONTACTS,
            emptyMap(),
        )
        assertEquals(200, a10Contacts.status)
        assertEquals(2, JSONObject(a10Contacts.body).getInt("total"))
        val a10Lookup = authorized(
            a10Router,
            "POST",
            ExternalApiConstants.PATH_PHONE_CONTACTS_LOOKUP,
            emptyMap(),
            """{"name":"Alpha","limit":5}""",
        )
        assertEquals(200, a10Lookup.status)
        assertEquals(1, JSONObject(a10Lookup.body).getInt("total"))
        val unsupported = authorized(
            a10Router,
            "GET",
            ExternalApiConstants.PATH_PHONE_CALLS,
            emptyMap(),
        )
        assertEquals(501, unsupported.status)
        assertEquals("not_supported", JSONObject(unsupported.body).getJSONObject("error").getString("code"))
        assertTrue(a10.contactReads.get() >= 1)
        assertEquals(0, a10.callReads.get())

        val unknown = FakeSource().apply { kind = ContactsSyncAutomation.HeadUnitKind.UNKNOWN }
        val unknownContacts = authorized(
            router(unknown),
            "GET",
            ExternalApiConstants.PATH_PHONE_CONTACTS,
            emptyMap(),
        )
        assertEquals(501, unknownContacts.status)
        assertEquals(0, unknown.contactReads.get())
    }

    @Test
    fun invalidPaging_is400() {
        val router = router(FakeSource())
        val response = authorized(
            router,
            "GET",
            ExternalApiConstants.PATH_PHONE_CONTACTS,
            mapOf("limit" to "0"),
        )
        assertEquals(400, response.status)
        assertEquals("no-store", response.headers["Cache-Control"])
    }

    private fun authorized(
        router: ExternalApiRouter,
        method: String,
        path: String,
        query: Map<String, String>,
        body: String = "",
    ) = router.handle(method, path, query, mapOf("authorization" to "Bearer phone-token"), body)

    private fun router(source: FakeSource, dangerous: Boolean = false): ExternalApiRouter {
        val repo = PhoneBookRepository(source, log = {}, syncGeneration = { 0L })
        return ExternalApiRouter(
            appVersion = "test",
            serverEnabled = { true },
            pairingSession = ExternalApiPairingSession(),
            pairedClients = {
                listOf(
                    ExternalApiPairedClient(
                        clientId = "phone",
                        clientName = "Phone",
                        tokenHash = ExternalApiAuth.sha256Hex("phone-token"),
                        createdAtEpochMs = 1L,
                    ),
                )
            },
            dangerousEnabled = { dangerous },
            signalReader = ExternalApiSignalReader(),
            automationsProvider = { emptyList() },
            executeActions = { emptyList() },
            runAutomationNow = { null },
            phoneRoutes = ExternalApiPhoneRoutes(repo),
        )
    }

    private class FakeSource : PhoneBookSource {
        var kind = ContactsSyncAutomation.HeadUnitKind.A9
        var connected = true
        var serviceMissing = false
        var contactFail: PhoneBookFailReason? = null
        val contactReads = AtomicInteger(0)
        val callReads = AtomicInteger(0)
        val syncCalls = AtomicInteger(0)

        override fun kind(): ContactsSyncAutomation.HeadUnitKind = kind
        override fun link(): PhoneBookLink = when {
            serviceMissing -> PhoneBookLink.Unavailable
            connected -> PhoneBookLink.Connected("phone", 2, 1)
            else -> PhoneBookLink.NoPhone
        }

        override fun readContacts(): PhoneBookRead<PhoneContact> {
            contactReads.incrementAndGet()
            contactFail?.let { return PhoneBookRead.Fail(it) }
            return PhoneBookRead.Ok(
                listOf(PhoneContact("Alpha", "100"), PhoneContact("Beta", "101")),
                42L,
            )
        }

        override fun readCalls(): PhoneBookRead<PhoneCallLogEntry> {
            callReads.incrementAndGet()
            return PhoneBookRead.Ok(
                listOf(PhoneCallLogEntry("Alpha", "100", 1, 1_798_485_780_000L)),
                42L,
            )
        }
    }
}
