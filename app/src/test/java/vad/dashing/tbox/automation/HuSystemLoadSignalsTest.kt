package vad.dashing.tbox.automation

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.externalapi.ExternalApiConstants
import vad.dashing.tbox.externalapi.ExternalApiVoiceAliasesRu
import vad.dashing.tbox.ruEn
import vad.dashing.tbox.utils.SystemMetricsReader

class HuSystemLoadSignalsTest {

    @Test
    fun catalog_exposesLoadPercentsInAppGroup() {
        val ids = listOf(
            AutomationSignalId.CPU_USAGE_PERCENT to "cpu_usage_percent",
            AutomationSignalId.FREE_RAM_PERCENT to "free_ram_percent",
            AutomationSignalId.DATA_FILL_PERCENT to "data_fill_percent",
        )
        ids.forEach { (id, storageKey) ->
            val descriptor = AutomationSignalCatalog.get(id)
            assertEquals(storageKey, id.storageKey)
            assertEquals(AutomationSignalValueType.NUMBER, id.valueType)
            assertEquals(setOf(AutomationSignalSource.APP), descriptor.sources)
            assertEquals(AutomationSignalGroup.APP, descriptor.group)
            assertEquals("%", descriptor.unit)
            assertTrue(descriptor.valueHint().contains("4"))
            assertNotNull(
                AutomationSignalReads.flowFor(
                    AutomationSignalKey(id, AutomationSignalSource.APP),
                ),
            )
        }
        assertEquals(14, ExternalApiConstants.CATALOG_VERSION)
        assertEquals(4_000L, HuSystemLoadSignals.SAMPLE_PERIOD_MS)
        assertTrue(HuSystemLoadSignals.CPU_PAIR_GAP_MS in 1L..499L)
        assertEquals(
            ruEn("Загрузка CPU ГУ", "HU CPU usage"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.CPU_USAGE_PERCENT),
        )
        assertEquals(
            ruEn("Свободная RAM ГУ", "HU free RAM"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.FREE_RAM_PERCENT),
        )
        assertEquals(
            ruEn("Заполнение /data", "/data fill"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.DATA_FILL_PERCENT),
        )
        assertTrue(
            AutomationSignalCatalog.signalKeywords(AutomationSignalId.CPU_USAGE_PERCENT)
                .contains("cpu"),
        )
        assertTrue(
            AutomationSignalCatalog.signalKeywords(AutomationSignalId.DATA_FILL_PERCENT)
                .contains("data"),
        )
    }

    @Test
    fun cpuFlow_externalApiFirstReadIsNumberWhenStatReadableTwice() = runBlocking {
        val snaps = ArrayDeque(
            listOf(
                SystemMetricsReader.CpuSnapshot(totalTicks = 100, idleTicks = 100),
                SystemMetricsReader.CpuSnapshot(totalTicks = 200, idleTicks = 150),
            ),
        )
        val value = withTimeoutOrNull(500) {
            huSystemLoadFlow(
                AutomationSignalId.CPU_USAGE_PERCENT,
                readCpu = { snaps.removeFirstOrNull() },
                periodMs = 60_000L,
                cpuPairGapMs = HuSystemLoadSignals.CPU_PAIR_GAP_MS,
            ).first()
        }
        assertEquals(50.0, (value as AutomationSignalValue.Number).value, 0.01)
        assertTrue(snaps.isEmpty())
    }

    @Test
    fun cpuFlow_secondReadMissingStaysUnavailable() = runBlocking {
        val snaps = ArrayDeque(
            listOf(SystemMetricsReader.CpuSnapshot(totalTicks = 100, idleTicks = 100)),
        )
        val value = withTimeoutOrNull(500) {
            huSystemLoadFlow(
                AutomationSignalId.CPU_USAGE_PERCENT,
                readCpu = { snaps.removeFirstOrNull() },
                periodMs = 60_000L,
                cpuPairGapMs = 0L,
            ).first()
        }
        assertEquals(AutomationSignalValue.Unavailable, value)
    }

    @Test
    fun cpuFlow_unreadableStatStaysUnavailable() = runBlocking {
        val value = huSystemLoadFlow(
            AutomationSignalId.CPU_USAGE_PERCENT,
            readCpu = { null },
            periodMs = 60_000L,
        ).first()
        assertEquals(AutomationSignalValue.Unavailable, value)
    }

    @Test
    fun ramAndDisk_emitReaderPercentOrUnavailable() = runBlocking {
        val ram = huSystemLoadFlow(
            AutomationSignalId.FREE_RAM_PERCENT,
            readFreeRamPercent = { 25f },
            periodMs = 60_000L,
        ).first()
        val disk = huSystemLoadFlow(
            AutomationSignalId.DATA_FILL_PERCENT,
            readDataFillPercent = { 80f },
            periodMs = 60_000L,
        ).first()
        val missing = huSystemLoadFlow(
            AutomationSignalId.DATA_FILL_PERCENT,
            readDataFillPercent = { null },
            periodMs = 60_000L,
        ).first()
        assertEquals(25.0, (ram as AutomationSignalValue.Number).value, 0.01)
        assertEquals(80.0, (disk as AutomationSignalValue.Number).value, 0.01)
        assertEquals(AutomationSignalValue.Unavailable, missing)
    }

    @Test
    fun voiceAliases_includeSpokenLoad() {
        val cpu = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.CPU_USAGE_PERCENT,
            "Загрузка CPU ГУ",
        )
        assertTrue(cpu.contains("загрузка процессора"))
        val ram = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.FREE_RAM_PERCENT,
            "Свободная RAM ГУ",
        )
        assertTrue(ram.contains("свободная память"))
        val disk = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.DATA_FILL_PERCENT,
            "Заполнение /data",
        )
        assertTrue(disk.contains("заполнение диска"))
    }
}
