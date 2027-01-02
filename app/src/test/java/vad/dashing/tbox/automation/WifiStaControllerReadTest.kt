package vad.dashing.tbox.automation

import android.content.Context
import android.net.wifi.SupplicantState
import android.net.wifi.WifiManager
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class WifiStaControllerReadTest {
    private lateinit var context: Context
    private lateinit var wifi: WifiManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        wifi = context.getSystemService(Context.WIFI_SERVICE) as WifiManager
        WifiStaController.resetForTests()
        WifiStaController.radioEnabledReaderForTests = { true }
    }

    @After
    fun tearDown() {
        WifiStaController.resetForTests()
    }

    @Test
    fun readSnapshot_radioOnKeepsWifiEnabledWhenConnectionInfoFails() {
        WifiStaController.connectionInfoReaderForTests = { error("connectionInfo") }
        val snap = WifiStaController.snapshot(context)
        assertTrue(snap.radioEnabled)
        assertTrue(snap.radioAvailable)
        assertFalse(snap.connectionAvailable)
        assertEquals(AutomationSignalValue.State("on"), wifiEnabledAutomationValue(snap))
        assertEquals(AutomationSignalValue.Unavailable, wifiAssociatedAutomationValue(snap))
        assertEquals(AutomationSignalValue.Unavailable, wifiSsidAutomationValue(snap))
    }

    @Test
    fun readSnapshot_radioReadFailureHidesWifiEnabledAndKeepsWidgetOff() {
        WifiStaController.radioEnabledReaderForTests = { error("isWifiEnabled") }
        val snap = WifiStaController.snapshot(context)
        assertFalse(snap.radioEnabled)
        assertFalse(snap.radioAvailable)
        assertEquals(AutomationSignalValue.Unavailable, wifiEnabledAutomationValue(snap))
        assertEquals(AutomationSignalValue.Unavailable, wifiSsidAutomationValue(snap))
    }

    @Test
    fun readSnapshot_hiddenSsidWhileAssociatedIsUnavailableNotNone() {
        val info = wifi.connectionInfo
        shadowOf(info).setSSID("<unknown ssid>")
        shadowOf(info).setSupplicantState(SupplicantState.COMPLETED)
        WifiStaController.connectionInfoReaderForTests = { info }
        val snap = WifiStaController.snapshot(context)
        assertTrue(snap.radioEnabled)
        assertTrue(snap.associated)
        assertFalse(snap.ssidAvailable)
        assertEquals(AutomationSignalValue.State("on"), wifiEnabledAutomationValue(snap))
        assertEquals(AutomationSignalValue.State("on"), wifiAssociatedAutomationValue(snap))
        assertEquals(AutomationSignalValue.Unavailable, wifiSsidAutomationValue(snap))
    }

    @Test
    fun readSnapshot_radioOffStaysExplicitNone() {
        WifiStaController.radioEnabledReaderForTests = { false }
        val snap = WifiStaController.snapshot(context)
        assertFalse(snap.radioEnabled)
        assertTrue(snap.radioAvailable)
        assertEquals(AutomationSignalValue.State("off"), wifiEnabledAutomationValue(snap))
        assertEquals(AutomationSignalValue.State(WifiStaSsid.NONE), wifiSsidAutomationValue(snap))
    }
}
