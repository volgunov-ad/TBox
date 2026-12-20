package vad.dashing.tbox

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdayoExternalLaunchRedirectTest {

    private fun gate(
        dclEnvironmentEnabled: Boolean = false,
        stockWindowEnabled: Boolean = true,
        headUnitIsAndroid10: Boolean = true,
        adayoLauncherAvailable: Boolean = true,
        freshInstance: Boolean = true,
        displayId: Int = 0,
        nowMs: Long = 10_000L,
        lastRedirectAtMs: Long = 0L,
    ) = AdayoExternalLaunchRedirect.shouldRedirect(
        dclEnvironmentEnabled = dclEnvironmentEnabled,
        stockWindowEnabled = stockWindowEnabled,
        headUnitIsAndroid10 = headUnitIsAndroid10,
        adayoLauncherAvailable = adayoLauncherAvailable,
        freshInstance = freshInstance,
        displayId = displayId,
        nowMs = nowMs,
        lastRedirectAtMs = lastRedirectAtMs,
    )

    @Test
    fun redirectsFreshA10ExternalStartWhenStockWindowOn() {
        assertTrue(gate())
    }

    @Test
    fun skipsWhenDclEnvironmentOn() {
        assertFalse(gate(dclEnvironmentEnabled = true))
    }

    @Test
    fun skipsWhenStockWindowOff() {
        assertFalse(gate(stockWindowEnabled = false))
    }

    @Test
    fun skipsWhenNotAndroid10OrAdayoMissing() {
        assertFalse(gate(headUnitIsAndroid10 = false))
        assertFalse(gate(adayoLauncherAvailable = false))
    }

    @Test
    fun skipsRecreateAndNonDefaultDisplay() {
        assertFalse(gate(freshInstance = false))
        assertFalse(gate(displayId = 1))
    }

    @Test
    fun skipsDuringCooldownThenAllowsAfter() {
        assertFalse(gate(nowMs = 2_000L, lastRedirectAtMs = 1_000L))
        assertTrue(
            gate(
                nowMs = 1_000L + AdayoExternalLaunchRedirect.COOLDOWN_MS,
                lastRedirectAtMs = 1_000L,
            ),
        )
    }
}
