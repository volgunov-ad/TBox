package vad.dashing.tbox.uda

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vad.dashing.tbox.obd.JetourUdsPidCodec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class UdaUdsProbeTest {
    @Test
    fun catalogRows_matchJetourAsset() {
        val catalog = JetourUdsPidCodec.parseCatalogJson(loadCatalogJson())
        TrialUdsCatalog.probed.forEach { param ->
            assertTrue(param.id, TrialUdsCatalog.matchesCatalogRow(param, catalog))
        }
        assertNull(catalog.firstOrNull { it.name.contains("Engine speed", ignoreCase = true) })
        assertNull(
            catalog.firstOrNull {
                it.hdr == "7E0" && it.name.contains("rpm", ignoreCase = true) &&
                    !it.name.contains("misfire", ignoreCase = true)
            },
        )
        assertEquals("7E0", TrialUdsCatalog.BATTERY_VOLTAGE.hdr)
        assertEquals("22010A", TrialUdsCatalog.BATTERY_VOLTAGE.cmd)
        assertEquals("220108", TrialUdsCatalog.SPEED_HIGH_RES.cmd)
        assertEquals("220148", TrialUdsCatalog.SPEED_SCAN_TOOL.cmd)
    }

    @Test
    fun udsRequest_isService22PlusCatalogDid() {
        assertArrayEquals(
            byteArrayOf(0x22, 0x01, 0x0A),
            UdaUdsProbe.udsRequestBytes(TrialUdsCatalog.BATTERY_VOLTAGE),
        )
        assertArrayEquals(
            byteArrayOf(0x22, 0x01, 0x08),
            UdaUdsProbe.udsRequestBytes(TrialUdsCatalog.SPEED_HIGH_RES),
        )
        assertArrayEquals(
            byteArrayOf(0x03, 0x22, 0x01, 0x48),
            UdaUdsProbe.isoTpSingleFrame(TrialUdsCatalog.SPEED_SCAN_TOOL),
        )
    }

    @Test
    fun buildReadDidProbe_usesKnownEnvelopeAndDidBytes() {
        val buf = UdaUdsProbe.buildReadDidProbe(TrialUdsCatalog.BATTERY_VOLTAGE)
        assertEquals(UdaProtocol.DIAG_HEADER_SIZE + 2, buf.size)
        assertEquals(UdaProtocol.DiagType.ReadDid.code, buf[UdaProtocol.DIAG_OFF_TYPE].toInt())
        assertEquals(TrialUdsCatalog.EMS_ECU_ID, buf[UdaProtocol.DIAG_OFF_ECU_PARAM].toInt() and 0xFF)
        assertEquals(2, buf[UdaProtocol.DIAG_OFF_DATA_LEN].toInt() and 0xFF)
        assertArrayEquals(
            byteArrayOf(0x01, 0x0A),
            buf.copyOfRange(UdaProtocol.DIAG_OFF_PAYLOAD, buf.size),
        )
        assertFalse(UdaUdsProbe.READ_DID_PAYLOAD_KNOWN)
        assertFalse(UdaUdsProbe.CANTP_SEND_PATH_IN_APP)
    }

    @Test
    fun decode_onlyPositive62DidWithCatalogWidth() {
        val battery = TrialUdsCatalog.BATTERY_VOLTAGE
        val raw = byteArrayOf(0x62, 0x01, 0x0A, 0x7D, 0x00)
        val value = UdaUdsProbe.decodeIfCatalogMatch(battery, raw)
        assertNotNull(value)
        assertEquals(32000 * 0.0391 / 100.0, value!!, 0.0001)

        val speed = TrialUdsCatalog.SPEED_HIGH_RES
        val speedRaw = byteArrayOf(0x00, 0x62, 0x01, 0x08, 0x32, 0x00)
        assertEquals(12800 * 78.12 / 10000.0, UdaUdsProbe.decodeIfCatalogMatch(speed, speedRaw)!!, 0.0001)

        assertNull(UdaUdsProbe.decodeIfCatalogMatch(battery, byteArrayOf(0x7D, 0x00)))
        assertNull(UdaUdsProbe.decodeIfCatalogMatch(battery, byteArrayOf(0x62, 0x01, 0x08, 0x7D, 0x00)))
        assertNull(UdaUdsProbe.decodeIfCatalogMatch(battery, byteArrayOf(0x7F, 0x22, 0x31)))
        assertNull(UdaUdsProbe.decodeIfCatalogMatch(battery, byteArrayOf(0x62, 0x01, 0x0A, 0x7D)))
    }

    @Test
    fun trace_keepsRawWhenReplyDoesNotMatch() {
        UdaUdsProbeTrace.resetForTest()
        val param = TrialUdsCatalog.BATTERY_VOLTAGE
        val request = UdaUdsProbe.buildReadDidProbe(param)
        UdaUdsProbeTrace.arm(param, request, nowMs = 1_000L)
        UdaUdsProbeTrace.onPacket(0x86, byteArrayOf(0x01, 0x02, 0x03), nowMs = 1_100L)
        val snap = UdaUdsProbeTrace.snapshot.value!!
        assertEquals(1, snap.packets.size)
        assertNull(snap.decoded)
        assertEquals("raw", snap.decodeNote)
        UdaUdsProbeTrace.resetForTest()
    }

    private fun loadCatalogJson(): String {
        val candidates = listOf(
            java.io.File("src/main/assets/obd/jetour_dashing_pids.json"),
            java.io.File("app/src/main/assets/obd/jetour_dashing_pids.json"),
        )
        val file = candidates.firstOrNull { it.isFile }
        assertTrue("jetour_dashing_pids.json not found in $candidates", file != null)
        return file!!.readText()
    }
}
