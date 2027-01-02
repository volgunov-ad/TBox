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
        instanceMayRedirect: Boolean = true,
        displayId: Int = 0,
        nowMs: Long = 10_000L,
        lastRedirectAtMs: Long = 0L,
    ) = AdayoExternalLaunchRedirect.shouldRedirect(
        dclEnvironmentEnabled = dclEnvironmentEnabled,
        stockWindowEnabled = stockWindowEnabled,
        headUnitIsAndroid10 = headUnitIsAndroid10,
        adayoLauncherAvailable = adayoLauncherAvailable,
        instanceMayRedirect = instanceMayRedirect,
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
        assertFalse(gate(instanceMayRedirect = false))
        assertFalse(gate(displayId = 1))
    }

    @Test
    fun redirectsAlreadyOpenDisplay0MainOnRepeatLaunch() {
        assertTrue(gate(instanceMayRedirect = true, displayId = 0))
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

    @Test
    fun storedModeDecidesAndroid10WhenReadSucceeded() {
        assertTrue(
            AdayoExternalLaunchRedirect.headUnitIsAndroid10ForRedirect(
                storedMode = HeadUnitCanMode.Android10Vhal,
                adayoLauncherAvailable = false,
                adayoLauncherPackagePresent = false,
            ),
        )
        assertFalse(
            AdayoExternalLaunchRedirect.headUnitIsAndroid10ForRedirect(
                storedMode = HeadUnitCanMode.Android9MbCan,
                adayoLauncherAvailable = true,
                adayoLauncherPackagePresent = true,
            ),
        )
    }

    @Test
    fun timedOutModeReadUsesAdayoLauncherPackageNotDefaultA9() {
        assertTrue(
            AdayoExternalLaunchRedirect.headUnitIsAndroid10ForRedirect(
                storedMode = null,
                adayoLauncherAvailable = true,
                adayoLauncherPackagePresent = true,
            ),
        )
        assertFalse(
            AdayoExternalLaunchRedirect.headUnitIsAndroid10ForRedirect(
                storedMode = null,
                adayoLauncherAvailable = true,
                adayoLauncherPackagePresent = false,
            ),
        )
        assertFalse(
            AdayoExternalLaunchRedirect.headUnitIsAndroid10ForRedirect(
                storedMode = null,
                adayoLauncherAvailable = false,
                adayoLauncherPackagePresent = true,
            ),
        )
    }

    @Test
    fun acceptedLaunchStartsServiceFinishesAndRecordsCooldown() {
        val commit = AdayoExternalLaunchRedirect.afterLaunchAttempt(launchAccepted = true)
        assertTrue(commit.startBackgroundService)
        assertTrue(commit.finishDisplay0Main)
        assertTrue(commit.recordCooldown)
    }

    @Test
    fun readyCacheWinsOverFallbackDefaults() {
        val resolved = AdayoExternalLaunchRedirect.resolveSettingsForRedirect(
            snapshot = AdayoExternalLaunchRedirect.SettingsSnapshot(
                ready = true,
                dclEnvironmentEnabled = true,
                stockWindowEnabled = false,
                storedMode = HeadUnitCanMode.Android10Vhal,
            ),
            fallbackDclEnvironmentEnabled = false,
            fallbackStockWindowEnabled = true,
        )
        assertTrue(resolved.ready)
        assertTrue(resolved.dclEnvironmentEnabled)
        assertFalse(resolved.stockWindowEnabled)
        assertTrue(resolved.storedMode == HeadUnitCanMode.Android10Vhal)
    }

    @Test
    fun unreadCacheDoesNotTreatMissingModeAsAndroid9() {
        val resolved = AdayoExternalLaunchRedirect.resolveSettingsForRedirect(
            snapshot = AdayoExternalLaunchRedirect.SettingsSnapshot(
                ready = false,
                dclEnvironmentEnabled = false,
                stockWindowEnabled = true,
                storedMode = HeadUnitCanMode.Android9MbCan,
            ),
            fallbackDclEnvironmentEnabled = false,
            fallbackStockWindowEnabled = true,
        )
        assertFalse(resolved.ready)
        assertTrue(resolved.storedMode == null)
        assertTrue(
            AdayoExternalLaunchRedirect.headUnitIsAndroid10ForRedirect(
                storedMode = resolved.storedMode,
                adayoLauncherAvailable = true,
                adayoLauncherPackagePresent = true,
            ),
        )
        assertFalse(
            gate(
                dclEnvironmentEnabled = resolved.dclEnvironmentEnabled,
                stockWindowEnabled = resolved.stockWindowEnabled,
                headUnitIsAndroid10 = false,
            ),
        )
    }

    @Test
    fun failedLaunchKeepsFullscreenWithoutCooldown() {
        val commit = AdayoExternalLaunchRedirect.afterLaunchAttempt(launchAccepted = false)
        assertFalse(commit.startBackgroundService)
        assertFalse(commit.finishDisplay0Main)
        assertFalse(commit.recordCooldown)
        assertTrue(gate(lastRedirectAtMs = 0L))
    }
}
