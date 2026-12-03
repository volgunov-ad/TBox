package vad.dashing.tbox.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObdPidDecodeTest {
    @Test
    fun decodeMode01_everyPid_knownInput() {
        val cases = listOf(
            sample(ObdPid.ENGINE_LOAD, 128 * 100.0 / 255.0, 128),
            sample(ObdPid.COOLANT_TEMP, 88.0, 128),
            sample(ObdPid.SHORT_FUEL_TRIM_B1, 0.0, 128),
            sample(ObdPid.LONG_FUEL_TRIM_B1, 0.0, 128),
            sample(ObdPid.SHORT_FUEL_TRIM_B2, 0.0, 128),
            sample(ObdPid.LONG_FUEL_TRIM_B2, 0.0, 128),
            sample(ObdPid.FUEL_PRESSURE, 30.0, 10),
            sample(ObdPid.MAP, 101.0, 101),
            sample(ObdPid.RPM, 1726.0, 0x1A, 0xF8),
            sample(ObdPid.SPEED, 60.0, 60),
            sample(ObdPid.TIMING_ADVANCE, 0.0, 128),
            sample(ObdPid.IAT, 50.0, 90),
            sample(ObdPid.MAF, 3.0, 1, 44),
            sample(ObdPid.THROTTLE, 100.0, 255),
            sample(ObdPid.O2_B1S1_VOLTAGE, 1.0, 200),
            sample(ObdPid.RUNTIME, 256.0, 1, 0),
            sample(ObdPid.DISTANCE_WITH_MIL, 10.0, 0, 10),
            sample(ObdPid.FUEL_RAIL_REL, 7.9, 0, 100),
            sample(ObdPid.FUEL_RAIL_GAUGE, 100.0, 0, 10),
            sample(ObdPid.COMMANDED_EGR, 100.0, 255),
            sample(ObdPid.EGR_ERROR, 0.0, 128),
            sample(ObdPid.EVAP_PURGE, 0.0, 0),
            sample(ObdPid.FUEL_LEVEL, 128 * 100.0 / 255.0, 128),
            sample(ObdPid.DISTANCE_SINCE_CODES_CLEARED, 258.0, 1, 2),
            sample(ObdPid.BARO, 100.0, 100),
            sample(ObdPid.CATALYST_TEMP_B1S1, 0.0, 1, 144),
            sample(ObdPid.CATALYST_TEMP_B1S2, 15.6, 2, 44),
            sample(ObdPid.CATALYST_TEMP_B2S1, 15.6, 2, 44),
            sample(ObdPid.CATALYST_TEMP_B2S2, 15.6, 2, 44),
            sample(ObdPid.CONTROL_MODULE_VOLTAGE, 4.0, 0x0F, 0xA0),
            sample(ObdPid.ABSOLUTE_LOAD, 100.0, 0, 255),
            sample(ObdPid.COMMANDED_EQ_RATIO, 1.0, 0x80, 0),
            sample(ObdPid.RELATIVE_THROTTLE, 128 * 100.0 / 255.0, 128),
            sample(ObdPid.AMBIENT_AIR_TEMP, 40.0, 80),
            sample(ObdPid.ABS_THROTTLE_B, 0.0, 0),
            sample(ObdPid.ABS_THROTTLE_C, 100.0, 255),
            sample(ObdPid.ACCEL_PEDAL, 128 * 100.0 / 255.0, 128),
            sample(ObdPid.ACCEL_PEDAL_D, 0.0, 0),
            sample(ObdPid.ACCEL_PEDAL_E, 100.0, 255),
            sample(ObdPid.COMMANDED_THROTTLE, 128 * 100.0 / 255.0, 128),
            sample(ObdPid.ETHANOL_PCT, 100.0, 255),
            sample(ObdPid.FUEL_RAIL_ABS, 50.0, 0, 5),
            sample(ObdPid.REL_ACCEL_PEDAL, 0.0, 0),
            sample(ObdPid.HYBRID_BATTERY, 128 * 100.0 / 255.0, 128),
            sample(ObdPid.OIL_TEMP, 60.0, 100),
            sample(ObdPid.FUEL_RATE, 12.8, 1, 0),
        )
        val covered = cases.map { it.pid }.toSet()
        assertEquals(ObdPid.entries.filter { it.mode01Pid != null }.toSet(), covered)
        for (row in cases) {
            assertEquals(row.pid.id, row.expected, row.pid.decodeMode01(row.data)!!, 1e-9)
        }
        assertNull(ObdPid.ADAPTER_VOLTAGE.decodeMode01(byteArrayOf(128.toByte())))
    }

    private fun sample(pid: ObdPid, expected: Double, vararg raw: Int): Sample =
        Sample(pid, expected, raw.map { it.toByte() }.toByteArray())

    private data class Sample(val pid: ObdPid, val expected: Double, val data: ByteArray)
}
