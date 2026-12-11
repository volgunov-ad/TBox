package vad.dashing.tbox.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vad.dashing.tbox.automation.AutomationSignalId
import vad.dashing.tbox.automation.automationElmPidIdOrNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class JetourUdsPidTest {
    @Test
    fun parseCatalog_buildsStableIds() {
        val json = """
            [
              {"HDR":"7E0","CMD":"220108","NM":"Engine coolant","BCM":"1001","MUL":1,"DIV":1,"OFS":-40,"DL":1,"UN":15},
              {"HDR":"7E0","CMD":"220108","NM":"dup ignored","BCM":"1001"}
            ]
        """.trimIndent()
        val list = JetourUdsPidCodec.parseCatalogJson(json)
        assertEquals(1, list.size)
        assertEquals("uds:7E0:220108", list.single().id)
    }

    @Test
    fun decodeValue_appliesMulDivOfs() {
        val pid = JetourUdsPid(
            id = "uds:7E0:220108",
            hdr = "7E0",
            cmd = "220108",
            name = "coolant",
            bcm = "1001",
            acm = "",
            mul = 1.0,
            div = 1.0,
            ofs = -40.0,
            dl = 1,
            fr = null,
            unitIndex = 15,
        )
        assertEquals(50.0, JetourUdsPidCodec.decodeValue(pid, listOf(0x5A))!!, 0.001)
    }

    @Test
    fun decodeValue_frIfEquals() {
        val pid = JetourUdsPid(
            id = "uds:720:22ABCD",
            hdr = "720",
            cmd = "22ABCD",
            name = "flag",
            bcm = "",
            acm = "",
            mul = null,
            div = null,
            ofs = null,
            dl = 1,
            fr = "if(A=1;0;A)",
            unitIndex = null,
        )
        assertEquals(0.0, JetourUdsPidCodec.decodeValue(pid, listOf(1))!!, 0.0)
        assertEquals(2.0, JetourUdsPidCodec.decodeValue(pid, listOf(2))!!, 0.0)
    }

    @Test
    fun elmCatalog_unifiesMode01AndUds() {
        ElmMetricCatalog.resetForTests()
        ElmMetricCatalog.loadForTests(
            """[{"HDR":"7E0","CMD":"220108","NM":"Coolant","BCM":"1001","UN":15}]""",
        )
        assertTrue(ElmMetricCatalog.fromId("rpm") is ElmMetric.Mode01)
        val uds = ElmMetricCatalog.fromId("uds:7E0:220108")
        assertTrue(uds is ElmMetric.JetourUds)
        assertEquals("uds:7E0:220108", ElmMetricCatalog.normalizeId("uds:7E0:220108"))
        assertNull(ElmMetricCatalog.fromId("uds:7E0:dead"))
        ElmMetricCatalog.resetForTests()
    }

    @Test
    fun normalizeId_preservesUdsBeforeCatalogLoad_unlikeObdPid() {
        ElmMetricCatalog.resetForTests()
        val udsId = "uds:7E0:220108"
        assertEquals(ObdPid.RPM.id, ObdPid.normalizeId(udsId))
        assertEquals(udsId, ElmMetricCatalog.normalizeId(udsId))
        ElmMetricCatalog.resetForTests()
    }

    @Test
    fun repositoryValueId_preservesUds_whileFromIdOrDefaultFallsBackToRpm() {
        ElmMetricCatalog.resetForTests()
        val udsId = "uds:7E0:220108"
        // Widget must look up ObdRepository by repositoryValueId, not fromIdOrDefault().id.
        assertEquals(ObdPid.RPM.id, ElmMetricCatalog.fromIdOrDefault(udsId).id)
        assertEquals(udsId, ElmMetricCatalog.repositoryValueId(udsId))
        assertNull(ElmMetricCatalog.resolveForDisplay(udsId))
        ElmMetricCatalog.loadForTests(
            """[{"HDR":"7E0","CMD":"220108","NM":"Coolant","BCM":"1001","UN":15}]""",
        )
        assertEquals(udsId, ElmMetricCatalog.repositoryValueId(udsId))
        val resolved = ElmMetricCatalog.resolveForDisplay(udsId)
        assertTrue(resolved is ElmMetric.JetourUds)
        assertEquals(udsId, resolved!!.id)
        ElmMetricCatalog.resetForTests()
    }

    @Test
    fun resolveForDisplay_mode01_withoutCatalog() {
        ElmMetricCatalog.resetForTests()
        val metric = ElmMetricCatalog.resolveForDisplay("coolant_temp")
        assertTrue(metric is ElmMetric.Mode01)
        assertEquals(ObdPid.COOLANT_TEMP.id, metric!!.id)
        ElmMetricCatalog.resetForTests()
    }

    @Test
    fun automationElmPidId_preservesUdsBeforeCatalogLoad() {
        ElmMetricCatalog.resetForTests()
        val udsId = "uds:7E0:220108"
        assertEquals(
            udsId,
            automationElmPidIdOrNull(AutomationSignalId.ELM327_METRIC, udsId),
        )
        ElmMetricCatalog.loadForTests(
            """[{"HDR":"7E0","CMD":"220108","NM":"Coolant","BCM":"1001","UN":15}]""",
        )
        assertEquals(
            udsId,
            automationElmPidIdOrNull(AutomationSignalId.ELM327_METRIC, udsId),
        )
        assertNull(
            automationElmPidIdOrNull(AutomationSignalId.ELM327_METRIC, "uds:7E0:DEAD00"),
        )
        ElmMetricCatalog.resetForTests()
    }
}
