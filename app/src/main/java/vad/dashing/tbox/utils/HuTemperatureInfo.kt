package vad.dashing.tbox.utils

import vad.dashing.tbox.HeadUnitCanMode
import java.util.Locale

/**
 * Which HU thermal readouts the Info tab shows, and how to format °C values.
 * Readings themselves come from [SystemMetricsReader] (same path as the temperature widgets).
 */
object HuTemperatureInfo {

    enum class Sensor {
        CPU,
        GPU,
        SOC,
    }

    data class Reading(
        val cpuCelsius: Float? = null,
        val gpuCelsius: Float? = null,
        val socCelsius: Float? = null,
    )

    /** A9: CPU + GPU + SoC. A10: SoC only (`cls0`); CPU/GPU zones are absent. */
    fun sensorsFor(mode: HeadUnitCanMode): List<Sensor> = when (mode) {
        HeadUnitCanMode.Android9MbCan -> listOf(Sensor.CPU, Sensor.GPU, Sensor.SOC)
        HeadUnitCanMode.Android10Vhal -> listOf(Sensor.SOC)
    }

    fun read(mode: HeadUnitCanMode, thermalClassDir: String? = null): Reading {
        val sensors = sensorsFor(mode)
        return Reading(
            cpuCelsius = if (Sensor.CPU in sensors) {
                readCpu(thermalClassDir)
            } else {
                null
            },
            gpuCelsius = if (Sensor.GPU in sensors) {
                readGpu(thermalClassDir)
            } else {
                null
            },
            socCelsius = if (Sensor.SOC in sensors) {
                readSoc(thermalClassDir)
            } else {
                null
            },
        )
    }

    fun celsiusOf(reading: Reading, sensor: Sensor): Float? = when (sensor) {
        Sensor.CPU -> reading.cpuCelsius
        Sensor.GPU -> reading.gpuCelsius
        Sensor.SOC -> reading.socCelsius
    }

    /** One decimal place, or `null` when the zone is missing / unreadable. */
    fun formatCelsius(temp: Float?): String? {
        if (temp == null) return null
        return String.format(Locale.US, "%.1f", temp)
    }

    const val SAMPLE_PERIOD_MS = 3_000L

    private fun readCpu(thermalClassDir: String?): Float? =
        if (thermalClassDir == null) {
            SystemMetricsReader.readCpuTemperature()
        } else {
            SystemMetricsReader.readCpuTemperature(thermalClassDir)
        }

    private fun readGpu(thermalClassDir: String?): Float? =
        if (thermalClassDir == null) {
            SystemMetricsReader.readGpuTemperature()
        } else {
            SystemMetricsReader.readGpuTemperature(thermalClassDir)
        }

    private fun readSoc(thermalClassDir: String?): Float? =
        if (thermalClassDir == null) {
            SystemMetricsReader.readSocTemperature()
        } else {
            SystemMetricsReader.readSocTemperature(thermalClassDir)
        }
}
