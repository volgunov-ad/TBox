package vad.dashing.tbox.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.mbcan.MbCanSignal

class CarSettingsMbCanSignalsTest {
    @Test
    fun carSettingsTabMbCanSignals_coversAudioAndAdasCfgTypes() {
        val signals = carSettingsTabMbCanSignals()
        assertTrue(signals.contains(MbCanSignal.AudioVolumeSpeed))
        assertTrue(signals.contains(MbCanSignal.TjaIca))
        assertTrue(signals.contains(MbCanSignal.LasModeSelection))
        assertTrue(signals.contains(MbCanSignal.BodyComfort))
        assertFalse(signals.contains(MbCanSignal.SpeedLimiter))
        assertTrue(signals.any { it.subscribeDataTypes.contains("eMBCAN_CFG_AUDIO") })
        assertTrue(signals.any { it.subscribeDataTypes.contains("eMBCAN_CFG_VEHICLE") })
        // Union is larger than any single section (Audio has 9 CAN signals after platform mixer).
        assertTrue(signals.size > 20)
    }
}
