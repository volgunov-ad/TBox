package vad.dashing.tbox.esp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class EspCompanionRepositoryBleTest {
    @Before
    fun reset() {
        EspBleRosterStore.resetTestStore()
        EspBleRosterStore.useTestStore()
        EspCompanionRepository.updateConnected(true)
        EspCompanionRepository.updateConnected(false)
        EspCompanionRepository.clearOtaUiState()
    }

    @Test
    fun applyBleBtn_updatesPerMacBatteryAndLastEvent() {
        EspCompanionRepository.updateConnected(true)
        EspCompanionRepository.applyBleStatus(
            on = true,
            learn = false,
            macs = listOf("AA:BB:CC:DD:EE:01", "aa:bb:cc:dd:ee:02"),
        )
        EspCompanionRepository.applyBleBtn(
            EspBleBtnEvent(
                mac = "AA:BB:CC:DD:EE:01",
                btn = 1,
                act = "press",
                bat = 88,
                rssi = -55,
            ),
        )
        val d1 = EspCompanionRepository.bleDevices.value["aa:bb:cc:dd:ee:01"]
        assertEquals(88, d1?.batteryPercent)
        assertEquals(1, d1?.lastBtn)
        assertEquals("press", d1?.lastAct)
        assertEquals(-55, d1?.lastRssi)
        assertNull(EspCompanionRepository.bleDevices.value["aa:bb:cc:dd:ee:02"]?.batteryPercent)
    }

    @Test
    fun applyBleStatus_lastMacUpdatesBattery() {
        EspCompanionRepository.updateConnected(true)
        EspCompanionRepository.applyBleStatus(
            on = true,
            learn = false,
            macs = listOf("11:22:33:44:55:66"),
            lastBat = 42,
            lastRssi = -70,
            lastMac = "11:22:33:44:55:66",
        )
        assertEquals(
            42,
            EspCompanionRepository.bleDevices.value["11:22:33:44:55:66"]?.batteryPercent,
        )
        assertEquals(
            -70,
            EspCompanionRepository.bleDevices.value["11:22:33:44:55:66"]?.lastRssi,
        )
    }

    @Test
    fun applyBleStatus_onlineRelaySeedsMaskWithoutWaitingForRelayDev() {
        EspCompanionRepository.updateConnected(true)
        EspCompanionRepository.applyBleStatus(
            on = true,
            learn = false,
            macs = emptyList(),
            relays = listOf(
                EspRelayDevice(id = "AABBCCDD", name = "Gate", online = true, mask = 1),
            ),
        )
        assertEquals(1, EspCompanionRepository.bleRelayMask("aabbccdd"))
        assertTrue(EspCompanionRepository.bleRelayOnline("aabbccdd"))
        EspCompanionRepository.applyBleStatus(
            on = true,
            learn = false,
            macs = emptyList(),
            relays = listOf(
                EspRelayDevice(id = "aabbccdd", name = "Gate", online = false, mask = 1),
            ),
        )
        assertFalse(EspCompanionRepository.bleRelayOnline("aabbccdd"))
    }

    @Test
    fun softDisconnect_keepsBleRosterUntilFullClear() {
        EspCompanionRepository.updateConnected(true)
        EspCompanionRepository.updateDeviceInfo(
            EspDeviceInfo(ble = true, bleOn = true, bleMacs = listOf("aa:bb:cc:dd:ee:01")),
        )
        EspCompanionRepository.applyBleStatus(
            on = true,
            learn = false,
            macs = listOf("aa:bb:cc:dd:ee:01"),
            phones = listOf(EspPhoneDevice(id = "c3aa1f4d", name = "Redmi")),
            relays = listOf(
                EspRelayDevice(id = "cede0b7a", name = "Relay-0B7A", online = true, mask = 1),
            ),
        )
        EspCompanionRepository.updateConnected(false, clearBleRoster = false)
        assertFalse(EspCompanionRepository.connected.value)
        assertTrue(EspCompanionRepository.bleOn.value)
        assertEquals(listOf("aa:bb:cc:dd:ee:01"), EspCompanionRepository.bleMacs.value)
        assertEquals(1, EspCompanionRepository.phones.value.size)
        assertEquals(1, EspCompanionRepository.bleRelays.value.size)
        assertEquals("cede0b7a", EspCompanionRepository.bleRelays.value[0].id)

        // Full clear runs on the connected→disconnected edge (stop / real unplug).
        EspCompanionRepository.updateConnected(true)
        EspCompanionRepository.updateConnected(false, clearBleRoster = true)
        assertFalse(EspCompanionRepository.bleOn.value)
        assertTrue(EspCompanionRepository.bleMacs.value.isEmpty())
        assertTrue(EspCompanionRepository.phones.value.isEmpty())
        assertTrue(EspCompanionRepository.bleRelays.value.isEmpty())
    }

    @Test
    fun needsBleStatusRefresh_afterHelloWithoutStatus() {
        EspCompanionRepository.updateConnected(true)
        EspCompanionRepository.updateDeviceInfo(EspDeviceInfo(ble = true, bleOn = true))
        EspCompanionRepository.markBleStatusNeeded()
        assertFalse(
            EspCompanionRepository.needsBleStatusRefresh(System.currentTimeMillis()),
        )
        assertTrue(
            EspCompanionRepository.needsBleStatusRefresh(
                System.currentTimeMillis() + BLE_STATUS_REFRESH_AFTER_MS + 1,
            ),
        )
        EspCompanionRepository.applyBleStatus(on = true, learn = false, macs = emptyList())
        assertFalse(
            EspCompanionRepository.needsBleStatusRefresh(
                System.currentTimeMillis() + BLE_STATUS_REFRESH_AFTER_MS + 1,
            ),
        )
    }

    @Test
    fun usbSoftDisconnect_keepsRoster_andRelayDevSeedsUnknownBoard() {
        EspCompanionRepository.updateConnected(true)
        EspCompanionRepository.updateDeviceInfo(
            EspDeviceInfo(ble = true, bleOn = true, bleRelay = true),
        )
        EspCompanionRepository.applyBleStatus(
            on = true,
            learn = false,
            macs = listOf("aa:bb:cc:dd:ee:01"),
            phones = listOf(EspPhoneDevice(id = "c3aa1f4d", name = "Redmi")),
            relays = listOf(
                EspRelayDevice(id = "cede0b7a", name = "Relay-0B7A", online = true, mask = 1),
            ),
        )
        // USB drop callback path (not only watchdog) must soft-clear.
        EspCompanionRepository.updateConnected(false, clearBleRoster = false)
        assertEquals(1, EspCompanionRepository.phones.value.size)
        assertEquals(1, EspCompanionRepository.bleRelays.value.size)

        EspCompanionRepository.updateConnected(true)
        EspCompanionRepository.updateConnected(false) // full clear like stop()
        assertTrue(EspCompanionRepository.bleRelays.value.isEmpty())

        // After cold start with empty RAM, relayDev alone must seed a row.
        EspCompanionRepository.updateConnected(true)
        EspCompanionRepository.applyRelayDev("cede0b7a", mask = 2, flags = 0, uptimeS = 10)
        assertEquals(1, EspCompanionRepository.bleRelays.value.size)
        assertEquals("cede0b7a", EspCompanionRepository.bleRelays.value[0].id)
        assertEquals(2, EspCompanionRepository.bleRelayMask("cede0b7a"))
        assertTrue(EspCompanionRepository.bleRelayOnline("cede0b7a"))
        assertTrue(EspCompanionRepository.bleOn.value)
    }

    @Test
    fun restoreBleRoster_fromDiskUntilLiveStatus() {
        val snap = EspBleRosterSnapshot(
            bleOn = true,
            macs = listOf("11:22:33:44:55:66"),
            phones = listOf(EspPhoneDevice(id = "aabbccdd", name = "Phone")),
            relays = listOf(EspRelayDevice(id = "cede0b7a", name = "Gate", mask = 1)),
        )
        EspBleRosterStore.save(snap)
        EspCompanionRepository.restoreBleRoster(EspBleRosterStore.load())
        assertTrue(EspCompanionRepository.bleRosterRestoredFromDisk())
        assertEquals(listOf("11:22:33:44:55:66"), EspCompanionRepository.bleMacs.value)
        assertEquals(1, EspCompanionRepository.phones.value.size)
        assertEquals(1, EspCompanionRepository.bleRelays.value.size)

        EspCompanionRepository.applyBleStatus(
            on = true,
            learn = false,
            macs = listOf("aa:bb:cc:dd:ee:ff"),
            phones = emptyList(),
            relays = emptyList(),
        )
        assertFalse(EspCompanionRepository.bleRosterRestoredFromDisk())
        assertEquals(listOf("aa:bb:cc:dd:ee:ff"), EspCompanionRepository.bleMacs.value)
        assertTrue(EspCompanionRepository.phones.value.isEmpty())
        // Live empty phones/relays overwrite the disk cache.
        val saved = EspBleRosterStore.load()
        assertEquals(listOf("aa:bb:cc:dd:ee:ff"), saved.macs)
        assertTrue(saved.phones.isEmpty())
    }

    @Test
    fun needsBleStatusRefresh_stopsAfterMaxAttempts() {
        EspCompanionRepository.updateConnected(true)
        EspCompanionRepository.updateDeviceInfo(EspDeviceInfo(ble = true, bleOn = true))
        EspCompanionRepository.markBleStatusNeeded()
        val base = System.currentTimeMillis() + BLE_STATUS_REFRESH_AFTER_MS + 1
        assertTrue(EspCompanionRepository.needsBleStatusRefresh(base))
        repeat(BLE_STATUS_REFRESH_MAX_ATTEMPTS) {
            EspCompanionRepository.noteBleStatusRefreshAttempt()
        }
        assertEquals(
            BLE_STATUS_REFRESH_MAX_ATTEMPTS,
            EspCompanionRepository.bleStatusRefreshAttemptCount(),
        )
        assertFalse(
            EspCompanionRepository.needsBleStatusRefresh(
                System.currentTimeMillis() + BLE_STATUS_REFRESH_AFTER_MS + 1,
            ),
        )
    }

    @Test
    fun applyBleStatus_chunksMergeWithoutWipingAbsentKeys() {
        EspCompanionRepository.updateConnected(true)
        EspCompanionRepository.applyBleStatus(
            on = true,
            learn = false,
            macs = listOf("aa:bb:cc:dd:ee:01"),
            hasPhones = false,
            hasRelays = false,
        )
        assertEquals(listOf("aa:bb:cc:dd:ee:01"), EspCompanionRepository.bleMacs.value)
        assertTrue(EspCompanionRepository.phones.value.isEmpty())

        EspCompanionRepository.applyBleStatus(
            on = false,
            learn = false,
            macs = emptyList(),
            phones = listOf(EspPhoneDevice(id = "c3aa1f4d", name = "Redmi")),
            hasOn = false,
            hasLearn = false,
            hasMacs = false,
            hasKeyed = false,
            hasPhones = true,
            hasRelays = false,
        )
        assertTrue(EspCompanionRepository.bleOn.value)
        assertEquals(listOf("aa:bb:cc:dd:ee:01"), EspCompanionRepository.bleMacs.value)
        assertEquals(1, EspCompanionRepository.phones.value.size)

        EspCompanionRepository.applyBleStatus(
            on = false,
            learn = false,
            macs = emptyList(),
            relays = listOf(EspRelayDevice(id = "cede0b7a", name = "Gate", mask = 1)),
            hasOn = false,
            hasLearn = false,
            hasMacs = false,
            hasKeyed = false,
            hasPhones = false,
            hasRelays = true,
        )
        assertEquals(1, EspCompanionRepository.phones.value.size)
        assertEquals(1, EspCompanionRepository.bleRelays.value.size)
        assertEquals("cede0b7a", EspCompanionRepository.bleRelays.value[0].id)
    }

    @Test
    fun rosterCodec_roundTrip() {
        val snap = EspBleRosterSnapshot(
            bleOn = true,
            macs = listOf("AA:BB:CC:DD:EE:01"),
            keyed = listOf("aa:bb:cc:dd:ee:01"),
            phones = listOf(EspPhoneDevice(id = "C3AA1F4D", name = " Redmi ")),
            relays = listOf(EspRelayDevice(id = "CEDE0B7A", name = "Gate", mask = 3)),
        )
        val decoded = EspBleRosterCodec.decode(EspBleRosterCodec.encode(snap))
        assertTrue(decoded.bleOn)
        assertEquals(listOf("aa:bb:cc:dd:ee:01"), decoded.macs)
        assertEquals("c3aa1f4d", decoded.phones[0].id)
        assertEquals("Redmi", decoded.phones[0].name)
        assertEquals("cede0b7a", decoded.relays[0].id)
        assertEquals(3, decoded.relays[0].mask)
    }

    @Test
    fun finishOta_successIncrementsEpochAndClearResetsProgress() {
        val before = EspCompanionRepository.otaSuccessEpoch.value
        EspCompanionRepository.beginOta()
        EspCompanionRepository.updateOtaProgress(50)
        EspCompanionRepository.finishOta(null)
        assertEquals(100, EspCompanionRepository.otaProgress.value)
        assertTrue(EspCompanionRepository.otaSuccessEpoch.value > before)
        EspCompanionRepository.clearOtaUiState()
        assertEquals(0, EspCompanionRepository.otaProgress.value)
        assertNull(EspCompanionRepository.otaError.value)
    }

    @Test
    fun namesCodec_roundTrip() {
        val encoded = EspBleDeviceNamesCodec.encode(
            mapOf("AA:BB:CC:DD:EE:FF" to "  Kitchen  ", "" to "x"),
        )
        val decoded = EspBleDeviceNamesCodec.decode(encoded)
        assertEquals(mapOf("aa:bb:cc:dd:ee:ff" to "Kitchen"), decoded)
        assertEquals(
            "Kitchen (aa:bb:cc:dd:ee:ff)",
            EspBleDeviceNamesCodec.label("AA:BB:CC:DD:EE:FF", decoded),
        )
    }
}
