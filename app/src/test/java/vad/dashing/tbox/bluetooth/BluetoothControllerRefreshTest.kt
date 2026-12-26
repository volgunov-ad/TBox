package vad.dashing.tbox.bluetooth

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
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
import vad.dashing.tbox.automation.AutomationSignalValue
import vad.dashing.tbox.automation.bluetoothConnectedAutomationValue
import vad.dashing.tbox.automation.bluetoothDeviceAutomationValue
import vad.dashing.tbox.automation.bluetoothEnabledAutomationValue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BluetoothControllerRefreshTest {
    private lateinit var context: Context
    private lateinit var adapter: BluetoothAdapter

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        adapter = BluetoothAdapter.getDefaultAdapter()
        BluetoothController.resetForTests()
        shadowOf(adapter).setEnabled(true)
        BluetoothController.start(context)
    }

    @After
    fun tearDown() {
        BluetoothController.resetForTests()
    }

    @Test
    fun refresh_listReadFailureKeepsRadioOnAndHidesDeviceSignals() {
        BluetoothController.bondedDevicesReaderForTests = { error("bondedDevices") }
        BluetoothController.refresh()
        val snap = BluetoothController.snapshot.value
        assertTrue(snap.enabled)
        assertTrue(snap.radioAvailable)
        assertFalse(snap.devicesAvailable)
        assertEquals(AutomationSignalValue.State("on"), bluetoothEnabledAutomationValue(snap))
        assertEquals(AutomationSignalValue.Unavailable, bluetoothConnectedAutomationValue(snap))
        assertEquals(AutomationSignalValue.Unavailable, bluetoothDeviceAutomationValue(snap))
    }

    @Test
    fun refresh_isConnectedFailureKeepsRadioOnAndHidesDeviceSignals() {
        val device: BluetoothDevice = adapter.getRemoteDevice("AA:BB:CC:DD:EE:01")
        BluetoothController.bondedDevicesReaderForTests = { setOf(device) }
        BluetoothController.deviceConnectedReaderForTests = { null }
        BluetoothController.refresh()
        val snap = BluetoothController.snapshot.value
        assertTrue(snap.enabled)
        assertTrue(snap.radioAvailable)
        assertFalse(snap.devicesAvailable)
        assertEquals(AutomationSignalValue.State("on"), bluetoothEnabledAutomationValue(snap))
        assertEquals(AutomationSignalValue.Unavailable, bluetoothConnectedAutomationValue(snap))
        assertEquals(AutomationSignalValue.Unavailable, bluetoothDeviceAutomationValue(snap))
    }

    @Test
    fun refresh_radioReadFailureHidesAllBluetoothSignals() {
        BluetoothController.radioEnabledReaderForTests = { error("isEnabled") }
        BluetoothController.refresh()
        val snap = BluetoothController.snapshot.value
        assertFalse(snap.enabled)
        assertFalse(snap.radioAvailable)
        assertEquals(AutomationSignalValue.Unavailable, bluetoothEnabledAutomationValue(snap))
        assertEquals(AutomationSignalValue.Unavailable, bluetoothDeviceAutomationValue(snap))
    }

    @Test
    fun refresh_radioOffStaysExplicitNone() {
        shadowOf(adapter).setEnabled(false)
        BluetoothController.refresh()
        val snap = BluetoothController.snapshot.value
        assertFalse(snap.enabled)
        assertTrue(snap.radioAvailable)
        assertTrue(snap.devicesAvailable)
        assertEquals(AutomationSignalValue.State("off"), bluetoothEnabledAutomationValue(snap))
        assertEquals(
            AutomationSignalValue.State(BluetoothDeviceAddress.NONE),
            bluetoothDeviceAutomationValue(snap),
        )
    }
}
