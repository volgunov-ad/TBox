package vad.dashing.tbox.automation

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.HeadUnitCanMode
import vad.dashing.tbox.externalapi.ExternalApiVoiceAliasesRu
import vad.dashing.tbox.ruEn
import vad.dashing.tbox.utils.HuTemperatureInfo
import java.io.File

class HuTemperatureSignalsTest {

    @Test
    fun catalog_exposesAppTemperaturesInAppGroup() {
        val ids = listOf(
            AutomationSignalId.HU_SOC_TEMPERATURE to "hu_soc_temperature",
            AutomationSignalId.HU_CPU_TEMPERATURE to "hu_cpu_temperature",
            AutomationSignalId.HU_GPU_TEMPERATURE to "hu_gpu_temperature",
        )
        ids.forEach { (id, storageKey) ->
            val descriptor = AutomationSignalCatalog.get(id)
            assertEquals(storageKey, id.storageKey)
            assertEquals(AutomationSignalValueType.NUMBER, id.valueType)
            assertEquals(setOf(AutomationSignalSource.APP), descriptor.sources)
            assertEquals(AutomationSignalGroup.APP, descriptor.group)
            assertEquals("°C", descriptor.unit)
            assertTrue(descriptor.valueHint(), descriptor.valueHint().contains("Android 10"))
            assertNotNull(
                AutomationSignalReads.flowFor(
                    AutomationSignalKey(id, AutomationSignalSource.APP),
                ),
            )
        }
        assertEquals(
            ruEn("Температура SoC ГУ", "HU SoC temperature"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.HU_SOC_TEMPERATURE),
        )
        assertEquals(
            ruEn("Температура CPU ГУ", "HU CPU temperature"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.HU_CPU_TEMPERATURE),
        )
        assertEquals(
            ruEn("Температура GPU ГУ", "HU GPU temperature"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.HU_GPU_TEMPERATURE),
        )
        assertTrue(AutomationSignalCatalog.signalKeywords(AutomationSignalId.HU_SOC_TEMPERATURE).contains("soc"))
        assertTrue(AutomationSignalCatalog.signalKeywords(AutomationSignalId.HU_CPU_TEMPERATURE).contains("cpu"))
        assertTrue(AutomationSignalCatalog.signalKeywords(AutomationSignalId.HU_GPU_TEMPERATURE).contains("gpu"))
    }

    @Test
    fun a9_readsSocCpuGpuFromThermalZones() {
        val dir = tempThermal()
        try {
            writeZone(dir, "thermal_zone1", "aoss-usr", 48200)
            writeZone(dir, "thermal_zone6", "cpu-1-0-usr", 48500)
            writeZone(dir, "thermal_zone10", "gpu-usr", 47600)
            val reading = HuTemperatureInfo.read(HeadUnitCanMode.Android9MbCan, dir.absolutePath)
            assertCelsius(48.2, reading, AutomationSignalId.HU_SOC_TEMPERATURE)
            assertCelsius(48.5, reading, AutomationSignalId.HU_CPU_TEMPERATURE)
            assertCelsius(47.6, reading, AutomationSignalId.HU_GPU_TEMPERATURE)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun a10_cpuAndGpuUnavailableEvenWhenZonesExist() {
        val dir = tempThermal()
        try {
            writeZone(dir, "thermal_zone0", "cls0", 36000)
            writeZone(dir, "thermal_zone6", "cpu-1-0-usr", 48500)
            writeZone(dir, "thermal_zone10", "gpu-usr", 47600)
            val reading = HuTemperatureInfo.read(HeadUnitCanMode.Android10Vhal, dir.absolutePath)
            assertCelsius(36.0, reading, AutomationSignalId.HU_SOC_TEMPERATURE)
            assertUnavailable(reading, AutomationSignalId.HU_CPU_TEMPERATURE)
            assertUnavailable(reading, AutomationSignalId.HU_GPU_TEMPERATURE)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun missingZones_areUnavailable() {
        val dir = tempThermal()
        try {
            val reading = HuTemperatureInfo.read(HeadUnitCanMode.Android9MbCan, dir.absolutePath)
            assertUnavailable(reading, AutomationSignalId.HU_SOC_TEMPERATURE)
            assertUnavailable(reading, AutomationSignalId.HU_CPU_TEMPERATURE)
            assertUnavailable(reading, AutomationSignalId.HU_GPU_TEMPERATURE)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun flow_emitsMappedSampleImmediately() = runBlocking {
        val reading = HuTemperatureInfo.Reading(
            cpuCelsius = null,
            gpuCelsius = 41.5f,
            socCelsius = 40f,
        )
        val soc = huTemperatureFlow(
            AutomationSignalId.HU_SOC_TEMPERATURE,
            read = { reading },
        ).first()
        val cpu = huTemperatureFlow(
            AutomationSignalId.HU_CPU_TEMPERATURE,
            read = { reading },
        ).first()
        assertEquals(40.0, (soc as AutomationSignalValue.Number).value, 0.001)
        assertEquals(AutomationSignalValue.Unavailable, cpu)
    }

    @Test
    fun voiceAliases_includeSpokenTemperatures() {
        val soc = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.HU_SOC_TEMPERATURE,
            "Температура SoC ГУ",
        )
        assertTrue(soc.contains("температура soc"))
        assertTrue(soc.contains("температура чипа"))
        val cpu = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.HU_CPU_TEMPERATURE,
            "Температура CPU ГУ",
        )
        assertTrue(cpu.contains("температура процессора"))
        val gpu = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.HU_GPU_TEMPERATURE,
            "Температура GPU ГУ",
        )
        assertTrue(gpu.contains("температура видеокарты"))
    }

    private fun assertCelsius(
        expected: Double,
        reading: HuTemperatureInfo.Reading,
        signal: AutomationSignalId,
    ) {
        val value = huTemperatureSignalValue(huTemperatureCelsius(reading, signal))
        assertEquals(expected, (value as AutomationSignalValue.Number).value, 0.001)
    }

    private fun assertUnavailable(reading: HuTemperatureInfo.Reading, signal: AutomationSignalId) {
        assertEquals(
            AutomationSignalValue.Unavailable,
            huTemperatureSignalValue(huTemperatureCelsius(reading, signal)),
        )
    }

    private fun tempThermal(): File =
        File.createTempFile("hu_temp_sig_", "").let { file ->
            assertTrue(file.delete())
            assertTrue(file.mkdirs())
            file
        }

    private fun writeZone(root: File, name: String, type: String, milli: Int) {
        val zone = File(root, name)
        assertTrue(zone.mkdirs())
        File(zone, "type").writeText(type)
        File(zone, "temp").writeText(milli.toString())
    }
}
