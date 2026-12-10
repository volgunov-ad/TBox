package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.internet.HuInternetStatus
import vad.dashing.tbox.wifimodem.ModemStatusCodes
import vad.dashing.tbox.wifimodem.WifiModemLinkStatus

class TboxRepositoryResetConnectionDataTest {
    @Test
    fun resetWipesModemMirrorByDefault() {
        seedWifiMirror()
        try {
            TboxRepository.updateTboxConnected(true)
            TboxRepository.resetConnectionData()

            assertFalse(TboxRepository.tboxConnected.value)
            assertEquals(99, TboxRepository.netState.value.csq)
            assertEquals(0, TboxRepository.netState.value.signalLevel)
            assertEquals("", TboxRepository.netState.value.regStatus)
            assertEquals(null, TboxRepository.apnState.value.apnStatus)
            assertEquals("", TboxRepository.apnState.value.apnIP)
            assertFalse(TboxRepository.apnStatus.value)
            assertEquals(WifiModemLinkStatus.IDLE, TboxRepository.wifiModemLinkStatus.value)
            assertEquals(HuInternetStatus.UNKNOWN, TboxRepository.huInternetStatus.value)
        } finally {
            TboxRepository.resetConnectionData()
        }
    }

    @Test
    fun resetPreservesWifiModemMirrorWhenRequested() {
        seedWifiMirror()
        try {
            TboxRepository.updateTboxConnected(true)
            TboxRepository.resetConnectionData(preserveWifiModemMirror = true)

            assertFalse(TboxRepository.tboxConnected.value)
            assertEquals(21, TboxRepository.netState.value.csq)
            assertEquals(3, TboxRepository.netState.value.signalLevel)
            assertEquals(ModemStatusCodes.REG_HOME, TboxRepository.netState.value.regStatus)
            assertEquals(true, TboxRepository.apnState.value.apnStatus)
            assertEquals("10.0.0.2", TboxRepository.apnState.value.apnIP)
            assertTrue(TboxRepository.apnStatus.value)
            assertEquals(WifiModemLinkStatus.OK, TboxRepository.wifiModemLinkStatus.value)
            // HU probe is not owned by the Wi‑Fi modem poller; still reset.
            assertEquals(HuInternetStatus.UNKNOWN, TboxRepository.huInternetStatus.value)
        } finally {
            TboxRepository.resetConnectionData()
        }
    }

    private fun seedWifiMirror() {
        TboxRepository.updateNetState(
            NetState(
                csq = 21,
                signalLevel = 3,
                netStatus = "4G",
                regStatus = ModemStatusCodes.REG_HOME,
                simStatus = ModemStatusCodes.SIM_READY,
            ),
        )
        TboxRepository.updateAPNState(
            APNState(apnStatus = true, apnIP = "10.0.0.2", apnType = "default"),
        )
        TboxRepository.updateAPN2State(APNState())
        TboxRepository.updateAPNStatus(true)
        TboxRepository.updateWifiModemLinkStatus(WifiModemLinkStatus.OK)
        TboxRepository.updateHuInternetStatus(HuInternetStatus.ONLINE)
    }
}
