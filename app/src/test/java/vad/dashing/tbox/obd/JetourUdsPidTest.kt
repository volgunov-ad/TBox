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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class JetourUdsNameCatalogTest {
    @Test
    fun assetPath_ruOnly_enAndUnknownUseJsonNm() {
        assertEquals(JetourUdsNameCatalog.ASSET_RU, JetourUdsNameCatalog.assetPathForFlavor("ru"))
        assertEquals(JetourUdsNameCatalog.ASSET_RU, JetourUdsNameCatalog.assetPathForFlavor("RU"))
        assertNull(JetourUdsNameCatalog.assetPathForFlavor("en"))
        assertNull(JetourUdsNameCatalog.assetPathForFlavor("fr"))
        assertNull(JetourUdsNameCatalog.assetPathForFlavor(""))
    }

    @Test
    fun parseTsv_normalizesIds_andSkipsJunk() {
        JetourUdsNameCatalog.resetForTests()
        JetourUdsNameCatalog.loadForTests(
            sequenceOf(
                "uds:7e0:220108\t[ECM] Скорость",
                "# comment",
                "badline",
                "uds:7E0:DEAD\t",
                "P0301\tnot uds",
            ),
        )
        assertEquals("[ECM] Скорость", JetourUdsNameCatalog.name("uds:7E0:220108"))
        assertNull(JetourUdsNameCatalog.name("uds:7E0:DEAD"))
        assertNull(JetourUdsNameCatalog.name("P0301"))
        JetourUdsNameCatalog.resetForTests()
    }

    @Test
    fun applyTo_overlaysRuNames_keepsEnglishWhenEmpty() {
        val json = """[{"HDR":"7E0","CMD":"220108","NM":"Vehicle speed (high res)","BCM":"1001","UN":1}]"""
        val parsed = JetourUdsPidCodec.parseCatalogJson(json)
        assertEquals("Vehicle speed (high res)", parsed.single().name)

        JetourUdsNameCatalog.resetForTests()
        JetourUdsNameCatalog.loadEmptyForTests()
        assertEquals("Vehicle speed (high res)", JetourUdsNameCatalog.applyTo(parsed).single().name)

        JetourUdsNameCatalog.loadForTests(
            sequenceOf("uds:7E0:220108\t[ECM] Скорость (высокое разрешение)"),
        )
        assertEquals(
            "[ECM] Скорость (высокое разрешение)",
            JetourUdsNameCatalog.applyTo(parsed).single().name,
        )
        JetourUdsNameCatalog.resetForTests()
    }

    @Test
    fun elmCatalog_loadWithOverlay_setsLocalizedDisplayName() {
        ElmMetricCatalog.resetForTests()
        JetourUdsNameCatalog.loadForTests(
            sequenceOf("uds:7E0:220108\t[ECM] Скорость (высокое разрешение)"),
        )
        ElmMetricCatalog.loadForTestsWithNameOverlay(
            """[{"HDR":"7E0","CMD":"220108","NM":"Vehicle speed (high res)","BCM":"1001","UN":1}]""",
        )
        val metric = ElmMetricCatalog.fromId("uds:7E0:220108")
        assertTrue(metric is ElmMetric.JetourUds)
        assertEquals(
            "[ECM] Скорость (высокое разрешение)",
            (metric as ElmMetric.JetourUds).pid.name,
        )
        assertEquals(
            "[ECM] Скорость (высокое разрешение)",
            metric.displayNameFallback,
        )
        ElmMetricCatalog.resetForTests()
    }

    @Test
    fun russianAsset_coversEveryJsonPid_andUsesCyrillic() {
        val jsonIds = loadJsonPidIds()
        val map = loadRuNameAsset()
        assertEquals(jsonIds, map.keys)
        assertEquals(96, map.size)
        for ((id, name) in map) {
            assertTrue("$id empty", name.isNotBlank())
            assertTrue(
                "$id has no Cyrillic: $name",
                name.any { it in '\u0400'..'\u04FF' },
            )
        }
        assertTrue(map["uds:7E0:220108"]!!.contains("Скорость"))
        assertTrue(map["uds:720:22300C"]!!.contains("Угол"))
        assertTrue(map["uds:74B:226202"]!!.contains("испарителя"))
        assertTrue(map["uds:740:223404"]!!.contains("Давление"))
    }

    private fun loadRuNameAsset(): Map<String, String> {
        val candidates = listOf(
            java.io.File("src/main/assets/obd/jetour_uds_names_ru.tsv"),
            java.io.File("app/src/main/assets/obd/jetour_uds_names_ru.tsv"),
        )
        val file = candidates.firstOrNull { it.isFile }
        assertTrue("jetour_uds_names_ru.tsv not found in $candidates", file != null)
        return JetourUdsNameCatalog.parseTsv(file!!.readLines().asSequence())
    }

    private fun loadJsonPidIds(): Set<String> {
        val candidates = listOf(
            java.io.File("src/main/assets/obd/jetour_dashing_pids.json"),
            java.io.File("app/src/main/assets/obd/jetour_dashing_pids.json"),
        )
        val file = candidates.firstOrNull { it.isFile }
        assertTrue("jetour_dashing_pids.json not found in $candidates", file != null)
        return JetourUdsPidCodec.parseCatalogJson(file!!.readText()).map { it.id }.toSet()
    }
}
