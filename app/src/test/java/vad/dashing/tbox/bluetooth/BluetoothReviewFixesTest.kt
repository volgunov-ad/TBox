package vad.dashing.tbox.bluetooth

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import androidx.core.content.ContextCompat
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BluetoothReviewFixesTest {
    @Test
    fun receiverPolicy_exportsProtectedBluetoothBroadcasts() {
        assertEquals(ContextCompat.RECEIVER_EXPORTED, BluetoothReceiverPolicy.REGISTER_FLAGS)
        assertTrue(BluetoothReceiverPolicy.ACTIONS.contains(BluetoothDevice.ACTION_ACL_CONNECTED))
        assertTrue(BluetoothReceiverPolicy.ACTIONS.contains(BluetoothDevice.ACTION_ACL_DISCONNECTED))
        assertTrue(BluetoothReceiverPolicy.ACTIONS.contains(BluetoothDevice.ACTION_BOND_STATE_CHANGED))
        assertTrue(BluetoothReceiverPolicy.ACTIONS.contains(BluetoothAdapter.ACTION_STATE_CHANGED))
    }

    @Test
    fun waitUntil_succeedsBeforeTimeoutAndFailsAfter() = runBlocking {
        var now = 0L
        val ok = BluetoothWait.until(
            timeoutMs = 1_000L,
            pollMs = 200L,
            nowMs = { now },
            delayMs = { now += it },
            predicate = { now >= 400L },
        )
        assertTrue(ok)

        now = 0L
        val timedOut = BluetoothWait.until(
            timeoutMs = 1_000L,
            pollMs = 200L,
            nowMs = { now },
            delayMs = { now += it },
            predicate = { false },
        )
        assertFalse(timedOut)
        assertTrue(now >= 1_000L)
    }

    @Test
    fun profileLink_connectNeedsHeadsetConnectedDisconnectNeedsBothDown() {
        assertFalse(BluetoothProfileLink.headsetConnected(BluetoothProfileLink.STATE_CONNECTING))
        assertTrue(BluetoothProfileLink.headsetConnected(BluetoothProfileLink.STATE_CONNECTED))
        assertFalse(
            BluetoothProfileLink.profilesDown(
                headsetState = BluetoothProfileLink.STATE_DISCONNECTED,
                a2dpState = BluetoothProfileLink.STATE_CONNECTED,
            ),
        )
        assertTrue(
            BluetoothProfileLink.profilesDown(
                headsetState = BluetoothProfileLink.STATE_DISCONNECTED,
                a2dpState = BluetoothProfileLink.STATE_DISCONNECTED,
            ),
        )
        assertFalse(
            BluetoothProfileLink.profilesDown(
                headsetState = BluetoothProfileLink.STATE_UNKNOWN,
                a2dpState = BluetoothProfileLink.STATE_DISCONNECTED,
            ),
        )
        assertFalse(BluetoothProfileLink.profilesKnown(BluetoothProfileLink.STATE_UNKNOWN, BluetoothProfileLink.STATE_DISCONNECTED))
        assertFalse(
            BluetoothProfileLink.alreadyDisconnected(
                headsetState = BluetoothProfileLink.STATE_UNKNOWN,
                a2dpState = BluetoothProfileLink.STATE_UNKNOWN,
                linkRemains = false,
                monitorDirectLinkOnly = false,
            ),
        )
        assertTrue(
            BluetoothProfileLink.alreadyDisconnected(
                headsetState = BluetoothProfileLink.STATE_DISCONNECTED,
                a2dpState = BluetoothProfileLink.STATE_DISCONNECTED,
                linkRemains = false,
                monitorDirectLinkOnly = false,
            ),
        )
    }

    @Test
    fun disconnectRepeat_sameRuleWhenMonitorLinkRemainsAndFailsWhenOtherLinkRemains() {
        val down = BluetoothProfileLink.STATE_DISCONNECTED
        assertTrue(
            BluetoothProfileLink.disconnectSettled(
                down,
                down,
                linkRemains = true,
                monitorDirectLinkOnly = true,
            ),
        )
        assertEquals(
            BluetoothProfileLink.disconnectSettled(down, down, linkRemains = true, monitorDirectLinkOnly = true),
            BluetoothProfileLink.alreadyDisconnected(down, down, linkRemains = true, monitorDirectLinkOnly = true),
        )
        assertFalse(
            BluetoothProfileLink.disconnectSettled(
                down,
                down,
                linkRemains = true,
                monitorDirectLinkOnly = false,
            ),
        )
        assertFalse(
            BluetoothProfileLink.alreadyDisconnected(
                down,
                down,
                linkRemains = true,
                monitorDirectLinkOnly = false,
            ),
        )
        assertFalse(
            BluetoothProfileLink.disconnectSettled(
                BluetoothProfileLink.STATE_CONNECTED,
                down,
                linkRemains = false,
                monitorDirectLinkOnly = false,
            ),
        )
        assertFalse(
            BluetoothProfileLink.alreadyDisconnected(
                BluetoothProfileLink.STATE_UNKNOWN,
                down,
                linkRemains = false,
                monitorDirectLinkOnly = false,
            ),
        )
        assertEquals(
            BluetoothProfileLink.STATE_UNKNOWN,
            BluetoothProfileLink.confirmedProfileState(
                rawState = BluetoothProfileLink.STATE_DISCONNECTED,
                connectedDeviceCount = 0,
                adapterProfileState = BluetoothProfileLink.STATE_CONNECTED,
                serviceListenerAttached = true,
            ),
        )
        assertEquals(
            BluetoothProfileLink.STATE_UNKNOWN,
            BluetoothProfileLink.confirmedProfileState(
                rawState = BluetoothProfileLink.STATE_DISCONNECTED,
                connectedDeviceCount = 0,
                adapterProfileState = BluetoothProfileLink.STATE_DISCONNECTED,
                serviceListenerAttached = false,
            ),
        )
        assertEquals(
            BluetoothProfileLink.STATE_DISCONNECTED,
            BluetoothProfileLink.confirmedProfileState(
                rawState = BluetoothProfileLink.STATE_DISCONNECTED,
                connectedDeviceCount = 0,
                adapterProfileState = BluetoothProfileLink.STATE_DISCONNECTED,
                serviceListenerAttached = true,
            ),
        )
        assertEquals(
            BluetoothProfileLink.STATE_DISCONNECTED,
            BluetoothProfileLink.confirmedProfileState(
                rawState = BluetoothProfileLink.STATE_DISCONNECTED,
                connectedDeviceCount = 1,
                adapterProfileState = BluetoothProfileLink.STATE_CONNECTED,
                serviceListenerAttached = true,
            ),
        )
        assertEquals(
            BluetoothProfileLink.STATE_CONNECTED,
            BluetoothProfileLink.confirmedProfileState(
                rawState = BluetoothProfileLink.STATE_CONNECTED,
                connectedDeviceCount = 0,
                adapterProfileState = BluetoothProfileLink.STATE_DISCONNECTED,
                serviceListenerAttached = true,
            ),
        )
    }

    @Test
    fun disconnectAlreadyDown_otherDeviceConnectingDoesNotLookLikeMissingService() {
        val down = BluetoothProfileLink.STATE_DISCONNECTED
        val headset = BluetoothProfileLink.confirmedProfileState(
            rawState = down,
            connectedDeviceCount = 0,
            adapterProfileState = BluetoothProfileLink.STATE_CONNECTING,
            serviceListenerAttached = true,
        )
        val a2dp = BluetoothProfileLink.confirmedProfileState(
            rawState = down,
            connectedDeviceCount = 0,
            adapterProfileState = BluetoothProfileLink.STATE_CONNECTING,
            serviceListenerAttached = true,
        )
        assertEquals(down, headset)
        assertEquals(down, a2dp)
        assertTrue(BluetoothProfileLink.profilesKnown(headset, a2dp))
        assertTrue(
            BluetoothProfileLink.alreadyDisconnected(
                headsetState = headset,
                a2dpState = a2dp,
                linkRemains = false,
                monitorDirectLinkOnly = false,
            ),
        )
        assertFalse(
            BluetoothProfileLink.alreadyDisconnected(
                headsetState = headset,
                a2dpState = a2dp,
                linkRemains = true,
                monitorDirectLinkOnly = false,
            ),
        )
    }

    @Test
    fun wifiOnAndLevel0Icons_areNotIdentical() {
        val on = drawableFile("ic_widget_wifi_on.xml").readText()
        val level0 = drawableFile("ic_widget_wifi_level_0.xml").readText()
        assertTrue(on.isNotBlank())
        assertTrue(level0.isNotBlank())
        assertFalse(on == level0)
        assertFalse(on.contains("M12,19.1"))
        assertTrue(level0.contains("M12,19.1"))
        assertTrue(level0.contains("android:fillColor=\"#FFFFFFFF\""))
    }

    private fun drawableFile(name: String): File {
        val candidates = listOf(
            File("src/main/res/drawable/$name"),
            File("app/src/main/res/drawable/$name"),
        )
        return candidates.first { it.isFile }
    }
}
