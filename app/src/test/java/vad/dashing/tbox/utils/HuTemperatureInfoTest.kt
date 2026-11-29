package vad.dashing.tbox.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.HeadUnitCanMode
import java.io.File

class HuTemperatureInfoTest {

    @Test
    fun sensorsFor_a9ShowsCpuGpuSoc() {
        assertEquals(
            listOf(
                HuTemperatureInfo.Sensor.CPU,
                HuTemperatureInfo.Sensor.GPU,
                HuTemperatureInfo.Sensor.SOC,
            ),
            HuTemperatureInfo.sensorsFor(HeadUnitCanMode.Android9MbCan),
        )
    }

    @Test
    fun sensorsFor_a10ShowsSocOnly() {
        assertEquals(
            listOf(HuTemperatureInfo.Sensor.SOC),
            HuTemperatureInfo.sensorsFor(HeadUnitCanMode.Android10Vhal),
        )
    }

    @Test
    fun formatCelsius_oneDecimalOrNull() {
        assertEquals("47.9", HuTemperatureInfo.formatCelsius(47.9f))
        assertEquals("25.0", HuTemperatureInfo.formatCelsius(25f))
        assertNull(HuTemperatureInfo.formatCelsius(null))
    }

    @Test
    fun samplePeriod_isThreeSeconds() {
        assertEquals(3_000L, HuTemperatureInfo.SAMPLE_PERIOD_MS)
    }

    @Test
    fun read_a9PicksZonesFromThermalClass() {
        val dir = File.createTempFile("hu_temp_a9_", "").let {
            assertTrue(it.delete())
            assertTrue(it.mkdirs())
            it
        }
        try {
            writeZone(dir, "thermal_zone1", "aoss-usr", 48200)
            writeZone(dir, "thermal_zone6", "cpu-1-0-usr", 48500)
            writeZone(dir, "thermal_zone10", "gpu-usr", 47600)
            val reading = HuTemperatureInfo.read(
                HeadUnitCanMode.Android9MbCan,
                dir.absolutePath,
            )
            assertEquals(48.5f, reading.cpuCelsius!!, 0.001f)
            assertEquals(47.6f, reading.gpuCelsius!!, 0.001f)
            assertEquals(48.2f, reading.socCelsius!!, 0.001f)
            assertEquals(
                48.5f,
                HuTemperatureInfo.celsiusOf(reading, HuTemperatureInfo.Sensor.CPU)!!,
                0.001f,
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun read_a10ReadsSocOnly() {
        val dir = File.createTempFile("hu_temp_a10_", "").let {
            assertTrue(it.delete())
            assertTrue(it.mkdirs())
            it
        }
        try {
            writeZone(dir, "thermal_zone0", "cls0", 36000)
            writeZone(dir, "thermal_zone6", "cpu-1-0-usr", 48500)
            writeZone(dir, "thermal_zone10", "gpu-usr", 47600)
            val reading = HuTemperatureInfo.read(
                HeadUnitCanMode.Android10Vhal,
                dir.absolutePath,
            )
            assertNull(reading.cpuCelsius)
            assertNull(reading.gpuCelsius)
            assertEquals(36f, reading.socCelsius!!, 0.001f)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun writeZone(root: File, name: String, type: String, milli: Int?) {
        val zone = File(root, name)
        assertTrue(zone.mkdirs())
        File(zone, "type").writeText(type)
        if (milli != null) {
            File(zone, "temp").writeText(milli.toString())
        }
    }
}
