package vad.dashing.tbox.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.automation.AutomationSignalId
import vad.dashing.tbox.automation.AutomationSignalStateEncoding
import vad.dashing.tbox.automation.AutomationSignalValue
import vad.dashing.tbox.automation.bluetoothConnectedAutomationValue
import vad.dashing.tbox.automation.bluetoothDeviceAutomationValue
import vad.dashing.tbox.automation.bluetoothEnabledAutomationValue

class BluetoothRadioLogicTest {
    private val phone = BluetoothBondedDevice("AA:BB:CC:DD:EE:01", "Phone")
    private val elm = BluetoothBondedDevice("AA:BB:CC:DD:EE:02", "ELM")

    @Test
    fun merge_radioOffIsEmpty() {
        val merged = BluetoothRadioLogic.mergeConnected(
            radioEnabled = false,
            bondedConnected = listOf(phone),
            aclConnected = listOf(elm),
            hfpConnected = true,
            hfpDevice = phone,
        )
        assertTrue(merged.isEmpty())
    }

    @Test
    fun merge_unionsBondedAclAndHfpFallback() {
        val merged = BluetoothRadioLogic.mergeConnected(
            radioEnabled = true,
            bondedConnected = listOf(phone),
            aclConnected = listOf(elm),
            hfpConnected = true,
            hfpDevice = phone,
        )
        assertEquals(listOf(phone.address, elm.address), merged.map { it.address })
    }

    @Test
    fun tileVisual_threeStates() {
        assertEquals(
            BluetoothTileVisual.OFF,
            BluetoothRadioLogic.tileVisual(BluetoothRadioSnapshot(false, emptyList())),
        )
        assertEquals(
            BluetoothTileVisual.ON,
            BluetoothRadioLogic.tileVisual(BluetoothRadioSnapshot(true, emptyList())),
        )
        assertEquals(
            BluetoothTileVisual.CONNECTED,
            BluetoothRadioLogic.tileVisual(BluetoothRadioSnapshot(true, listOf(phone))),
        )
        assertEquals(WifiTileVisual.OFF, WifiRadioLogic.tileVisual(false, false))
        assertEquals(WifiTileVisual.ON, WifiRadioLogic.tileVisual(true, false))
        assertEquals(WifiTileVisual.CONNECTED, WifiRadioLogic.tileVisual(true, true))
    }

    @Test
    fun deviceMatch_membershipAndNone() {
        val actual = BluetoothRadioSnapshot(true, listOf(phone, elm)).connectedAddressesState()
        assertTrue(BluetoothDeviceMatch.stateMatches(actual, phone.address.lowercase()))
        assertFalse(BluetoothDeviceMatch.stateMatches(actual, "AA:BB:CC:DD:EE:99"))
        assertFalse(BluetoothDeviceMatch.stateMatches(actual, BluetoothDeviceAddress.NONE))
        assertTrue(
            BluetoothDeviceMatch.stateMatches(
                BluetoothRadioSnapshot(true, emptyList()).connectedAddressesState(),
                BluetoothDeviceAddress.NONE,
            ),
        )
        assertTrue(
            AutomationSignalStateEncoding.stateMatches(
                AutomationSignalId.BLUETOOTH_DEVICE,
                actual,
                elm.address,
            ),
        )
        assertEquals(
            AutomationSignalValue.Unavailable,
            bluetoothDeviceAutomationValue(
                BluetoothRadioSnapshot(
                    enabled = false,
                    connected = emptyList(),
                    radioAvailable = false,
                    devicesAvailable = false,
                ),
            ),
        )
        assertEquals(
            AutomationSignalValue.State(BluetoothDeviceAddress.NONE),
            bluetoothDeviceAutomationValue(
                BluetoothRadioSnapshot(enabled = false, connected = emptyList()),
            ),
        )
        val listFailed = BluetoothRadioSnapshot(
            enabled = true,
            connected = emptyList(),
            devicesAvailable = false,
        )
        assertEquals(AutomationSignalValue.State("on"), bluetoothEnabledAutomationValue(listFailed))
        assertEquals(AutomationSignalValue.Unavailable, bluetoothConnectedAutomationValue(listFailed))
        assertEquals(AutomationSignalValue.Unavailable, bluetoothDeviceAutomationValue(listFailed))
        assertTrue(listFailed.enabled)

        assertFalse(
            AutomationSignalStateEncoding.stateMatches(
                AutomationSignalId.BLUETOOTH_DEVICE,
                actual,
                "AA:BB:CC:DD:EE:99",
            ),
        )
    }

    @Test
    fun addressNormalize_acceptsColonsAndRejectsNone() {
        assertEquals("AA:BB:CC:DD:EE:01", BluetoothDeviceAddress.normalize("aa-bb-cc-dd-ee-01"))
        assertEquals(null, BluetoothDeviceAddress.normalize("none"))
        assertEquals(null, BluetoothDeviceAddress.normalize("not-a-mac"))
    }
}
