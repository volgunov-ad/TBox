package vad.dashing.tbox.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiStaSsidTest {
    @Test
    fun normalize_stripsQuotesAndUnknown() {
        assertEquals("home", WifiStaSsid.normalize("\"home\""))
        assertEquals("home", WifiStaSsid.normalize("  home  "))
        assertNull(WifiStaSsid.normalize(null))
        assertNull(WifiStaSsid.normalize(""))
        assertNull(WifiStaSsid.normalize("\"\""))
        assertNull(WifiStaSsid.normalize("<unknown ssid>"))
        assertNull(WifiStaSsid.normalize("none"))
    }

    @Test
    fun matches_ignoresQuotesAndCase() {
        assertTrue(WifiStaSsid.matches("\"Home\"", "home"))
        assertFalse(WifiStaSsid.matches("home", "office"))
        assertFalse(WifiStaSsid.matches(null, "home"))
    }

    @Test
    fun findSavedNetworkId_returnsFirstMatch() {
        val networks = listOf(
            3 to "\"office\"",
            7 to "\"Home\"",
            9 to "\"home\"",
        )
        assertEquals(7, WifiStaSsid.findSavedNetworkId(networks, "home"))
        assertNull(WifiStaSsid.findSavedNetworkId(networks, "guest"))
        assertNull(WifiStaSsid.findSavedNetworkId(networks, "none"))
    }

    @Test
    fun uniqueSsids_dropsEmptyAndDedupes() {
        assertEquals(
            listOf("home", "office"),
            WifiStaSsid.uniqueSsids(listOf("\"home\"", "HOME", "\"office\"", "<unknown ssid>", "")),
        )
    }

    @Test
    fun snapshot_publishesExplicitOffAndNone() {
        val off = WifiStaSnapshot(radioEnabled = false, associated = false, ssid = null)
        assertEquals("off", off.radioState())
        assertEquals("off", off.associatedState())
        assertEquals(WifiStaSsid.NONE, off.ssidState())

        val associated = WifiStaSnapshot(radioEnabled = true, associated = true, ssid = "home")
        assertEquals("on", associated.radioState())
        assertEquals("on", associated.associatedState())
        assertEquals("home", associated.ssidState())
    }

    @Test
    fun association_requiresCompletedEvenWhenNetworkIdIsLive() {
        assertFalse(WifiStaSsid.isAssociated(radioEnabled = false, supplicantCompleted = true))
        assertTrue(WifiStaSsid.isAssociated(radioEnabled = true, supplicantCompleted = true))
        assertFalse(WifiStaSsid.isAssociated(radioEnabled = true, supplicantCompleted = false))
    }

    @Test
    fun snapshot_tileIconLevelOnlyWhenAssociated() {
        val off = WifiStaSnapshot(radioEnabled = false, associated = false, ssid = null, signalLevel = 3)
        assertEquals(null, off.tileIconLevel())
        val on = WifiStaSnapshot(radioEnabled = true, associated = false, ssid = null, signalLevel = 3)
        assertEquals(null, on.tileIconLevel())
        val linked = WifiStaSnapshot(radioEnabled = true, associated = true, ssid = null, signalLevel = 9)
        assertEquals(4, linked.tileIconLevel())
        assertEquals(0, WifiStaSsid.clampSignalLevel(-2))
    }

    @Test
    fun automationValue_failedReadIsUnavailableRadioOffStaysNone() {
        val off = WifiStaSnapshot(radioEnabled = false, associated = false, ssid = null)
        assertEquals(
            AutomationSignalValue.State(WifiStaSsid.NONE),
            wifiSsidAutomationValue(off),
        )
        val radioFailed = off.copy(
            radioAvailable = false,
            connectionAvailable = false,
            ssidAvailable = false,
        )
        assertEquals(AutomationSignalValue.Unavailable, wifiSsidAutomationValue(radioFailed))
        assertEquals(AutomationSignalValue.Unavailable, wifiEnabledAutomationValue(radioFailed))
        val connectionFailed = WifiStaSnapshot(
            radioEnabled = true,
            associated = false,
            ssid = null,
            connectionAvailable = false,
            ssidAvailable = false,
        )
        assertEquals(AutomationSignalValue.State("on"), wifiEnabledAutomationValue(connectionFailed))
        assertEquals(AutomationSignalValue.Unavailable, wifiAssociatedAutomationValue(connectionFailed))
        assertEquals(AutomationSignalValue.Unavailable, wifiSsidAutomationValue(connectionFailed))
        val hiddenSsid = WifiStaSnapshot(
            radioEnabled = true,
            associated = true,
            ssid = null,
            ssidAvailable = false,
        )
        assertEquals(AutomationSignalValue.State("on"), wifiEnabledAutomationValue(hiddenSsid))
        assertEquals(AutomationSignalValue.State("on"), wifiAssociatedAutomationValue(hiddenSsid))
        assertEquals(AutomationSignalValue.Unavailable, wifiSsidAutomationValue(hiddenSsid))
    }

    @Test
    fun unknownSsid_isDetectedWithOrWithoutQuotes() {
        assertTrue(WifiStaSsid.isUnknownSsid("<unknown ssid>"))
        assertTrue(WifiStaSsid.isUnknownSsid("\"<unknown ssid>\""))
        assertFalse(WifiStaSsid.isUnknownSsid("home"))
        assertFalse(WifiStaSsid.isUnknownSsid(null))
    }
}
