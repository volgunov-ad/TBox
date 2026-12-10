package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.dcl.DclCapabilities
import vad.dashing.tbox.dcl.DclLauncherApiContract

class LaunchMainInStockAppWindowDecisionTest {

    private fun caps(
        appArea: Boolean = true,
        fullscreen: Boolean = true,
        fullWidth: Boolean? = true,
    ) = DclCapabilities(
        apiVersion = 1,
        launchFullscreen = fullscreen,
        launchAppArea = appArea,
        launchFullWidth = fullWidth,
        uiStateQuery = true,
        uiStateEvents = false,
        adasPanel = true,
        screenModes = listOf("home", "single", "full_width", "fullscreen"),
        splitSupported = null,
    )

    @Test
    fun migrateFromLegacyBoolean_trueToAppArea_falseToFullscreen() {
        assertEquals(
            MainDclLaunchMode.APP_AREA,
            MainDclLaunchMode.migrateFromLegacyBoolean(true),
        )
        assertEquals(
            MainDclLaunchMode.FULLSCREEN,
            MainDclLaunchMode.migrateFromLegacyBoolean(false),
        )
    }

    @Test
    fun resolveStored_prefersModeKey_thenMigratesBoolean() {
        assertEquals(
            MainDclLaunchMode.FULL_WIDTH,
            MainDclLaunchMode.resolveStored(
                storedMode = "full_width",
                legacyBoolean = false,
                modeKeyPresent = true,
            ),
        )
        assertEquals(
            MainDclLaunchMode.APP_AREA,
            MainDclLaunchMode.resolveStored(
                storedMode = null,
                legacyBoolean = true,
                modeKeyPresent = false,
            ),
        )
        assertEquals(
            MainDclLaunchMode.FULLSCREEN,
            MainDclLaunchMode.resolveStored(
                storedMode = null,
                legacyBoolean = false,
                modeKeyPresent = false,
            ),
        )
        // Absent boolean defaults to true → app_area.
        assertEquals(
            MainDclLaunchMode.APP_AREA,
            MainDclLaunchMode.resolveStored(
                storedMode = null,
                legacyBoolean = null,
                modeKeyPresent = false,
            ),
        )
    }

    @Test
    fun settingOff_legacy_resolvesNone() {
        assertEquals(
            MainAppWindowBackend.NONE,
            LaunchMainInStockAppWindowDecision.resolveBackend(
                settingEnabled = false,
                dclApiAvailable = true,
                dclLaunchAppAreaCapable = true,
                headUnitIsAndroid10 = true,
                adayoLauncherAvailable = true,
            ),
        )
    }

    @Test
    fun dclPreferredOverAdayo_legacy() {
        assertEquals(
            MainAppWindowBackend.DCL_APP_AREA,
            LaunchMainInStockAppWindowDecision.resolveBackend(
                settingEnabled = true,
                dclApiAvailable = true,
                dclLaunchAppAreaCapable = true,
                headUnitIsAndroid10 = true,
                adayoLauncherAvailable = true,
            ),
        )
    }

    @Test
    fun adayoWhenDclUnavailableOnA10_legacy() {
        assertEquals(
            MainAppWindowBackend.ADAYO_STOCK,
            LaunchMainInStockAppWindowDecision.resolveBackend(
                settingEnabled = true,
                dclApiAvailable = false,
                dclLaunchAppAreaCapable = false,
                headUnitIsAndroid10 = true,
                adayoLauncherAvailable = true,
            ),
        )
    }

    @Test
    fun a9WithoutDcl_resolvesNone_legacy() {
        assertEquals(
            MainAppWindowBackend.NONE,
            LaunchMainInStockAppWindowDecision.resolveBackend(
                settingEnabled = true,
                dclApiAvailable = false,
                dclLaunchAppAreaCapable = false,
                headUnitIsAndroid10 = false,
                adayoLauncherAvailable = false,
            ),
        )
    }

    @Test
    fun a9WithDcl_usesDcl_legacy() {
        assertEquals(
            MainAppWindowBackend.DCL_APP_AREA,
            LaunchMainInStockAppWindowDecision.resolveBackend(
                settingEnabled = true,
                dclApiAvailable = true,
                dclLaunchAppAreaCapable = true,
                headUnitIsAndroid10 = false,
                adayoLauncherAvailable = false,
            ),
        )
    }

    @Test
    fun dclEnvOn_routesByMainMode() {
        val c = caps()
        assertEquals(
            MainAppWindowBackend.DCL_FULLSCREEN,
            LaunchMainInStockAppWindowDecision.resolveBackend(
                dclEnvironmentEnabled = true,
                mainDclMode = MainDclLaunchMode.FULLSCREEN,
                legacyStockWindowEnabled = true,
                dclApiAvailable = true,
                dclCapabilities = c,
                headUnitIsAndroid10 = false,
                adayoLauncherAvailable = false,
            ),
        )
        assertEquals(
            MainAppWindowBackend.DCL_FULL_WIDTH,
            LaunchMainInStockAppWindowDecision.resolveBackend(
                dclEnvironmentEnabled = true,
                mainDclMode = MainDclLaunchMode.FULL_WIDTH,
                legacyStockWindowEnabled = false,
                dclApiAvailable = true,
                dclCapabilities = c,
                headUnitIsAndroid10 = false,
                adayoLauncherAvailable = false,
            ),
        )
        assertEquals(
            MainAppWindowBackend.DCL_APP_AREA,
            LaunchMainInStockAppWindowDecision.resolveBackend(
                dclEnvironmentEnabled = true,
                mainDclMode = MainDclLaunchMode.APP_AREA,
                legacyStockWindowEnabled = false,
                dclApiAvailable = true,
                dclCapabilities = c,
                headUnitIsAndroid10 = false,
                adayoLauncherAvailable = false,
            ),
        )
    }

    @Test
    fun dclEnvOn_fullWidthFallsBackToAppAreaThenAdayo() {
        assertEquals(
            MainAppWindowBackend.DCL_APP_AREA,
            LaunchMainInStockAppWindowDecision.resolveBackend(
                dclEnvironmentEnabled = true,
                mainDclMode = MainDclLaunchMode.FULL_WIDTH,
                legacyStockWindowEnabled = true,
                dclApiAvailable = true,
                dclCapabilities = caps(fullWidth = false, appArea = true),
                headUnitIsAndroid10 = true,
                adayoLauncherAvailable = true,
            ),
        )
        assertEquals(
            MainAppWindowBackend.ADAYO_STOCK,
            LaunchMainInStockAppWindowDecision.resolveBackend(
                dclEnvironmentEnabled = true,
                mainDclMode = MainDclLaunchMode.FULL_WIDTH,
                legacyStockWindowEnabled = true,
                dclApiAvailable = false,
                dclCapabilities = null,
                headUnitIsAndroid10 = true,
                adayoLauncherAvailable = true,
            ),
        )
    }

    @Test
    fun dclEnvOff_ignoresMainMode_usesLegacyBoolean() {
        assertEquals(
            MainAppWindowBackend.NONE,
            LaunchMainInStockAppWindowDecision.resolveBackend(
                dclEnvironmentEnabled = false,
                mainDclMode = MainDclLaunchMode.APP_AREA,
                legacyStockWindowEnabled = false,
                dclApiAvailable = true,
                dclCapabilities = caps(),
                headUnitIsAndroid10 = true,
                adayoLauncherAvailable = true,
            ),
        )
        assertEquals(
            MainAppWindowBackend.DCL_APP_AREA,
            LaunchMainInStockAppWindowDecision.resolveBackend(
                dclEnvironmentEnabled = false,
                mainDclMode = MainDclLaunchMode.FULLSCREEN,
                legacyStockWindowEnabled = true,
                dclApiAvailable = true,
                dclCapabilities = caps(),
                headUnitIsAndroid10 = false,
                adayoLauncherAvailable = false,
            ),
        )
    }

    @Test
    fun dclModeForBackend_mapsStorageKeys() {
        assertEquals(
            DclLauncherApiContract.MODE_APP_AREA,
            LaunchMainInStockAppWindowDecision.dclModeForBackend(MainAppWindowBackend.DCL_APP_AREA),
        )
        assertEquals(
            DclLauncherApiContract.MODE_FULL_WIDTH,
            LaunchMainInStockAppWindowDecision.dclModeForBackend(MainAppWindowBackend.DCL_FULL_WIDTH),
        )
        assertEquals(
            DclLauncherApiContract.MODE_FULLSCREEN,
            LaunchMainInStockAppWindowDecision.dclModeForBackend(MainAppWindowBackend.DCL_FULLSCREEN),
        )
        assertEquals(
            null,
            LaunchMainInStockAppWindowDecision.dclModeForBackend(MainAppWindowBackend.ADAYO_STOCK),
        )
        assertEquals(
            null,
            LaunchMainInStockAppWindowDecision.dclModeForBackend(MainAppWindowBackend.NONE),
        )
    }

    @Test
    fun shouldAttempt_matchesResolve() {
        assertTrue(
            LaunchMainInStockAppWindowDecision.shouldAttempt(
                settingEnabled = true,
                headUnitIsAndroid10 = true,
                adayoLauncherAvailable = true,
            ),
        )
        assertFalse(
            LaunchMainInStockAppWindowDecision.shouldAttempt(
                settingEnabled = false,
                headUnitIsAndroid10 = true,
                adayoLauncherAvailable = true,
            ),
        )
        assertFalse(
            LaunchMainInStockAppWindowDecision.shouldAttempt(
                settingEnabled = true,
                headUnitIsAndroid10 = false,
                adayoLauncherAvailable = true,
            ),
        )
        assertTrue(
            LaunchMainInStockAppWindowDecision.shouldAttempt(
                settingEnabled = true,
                headUnitIsAndroid10 = false,
                adayoLauncherAvailable = false,
                dclApiAvailable = true,
                dclLaunchAppAreaCapable = true,
            ),
        )
    }

    @Test
    fun showMainSwitch_hiddenWhenDclEnvOn_pickerInstead() {
        assertFalse(
            LaunchMainInStockAppWindowDecision.shouldShowMainAppWindowSwitch(
                headUnitIsAndroid10 = true,
                dclApiAvailable = true,
                dclEnvironmentEnabled = true,
            ),
        )
        assertTrue(
            LaunchMainInStockAppWindowDecision.shouldShowMainDclLaunchModePicker(
                dclEnvironmentEnabled = true,
            ),
        )
        assertFalse(
            LaunchMainInStockAppWindowDecision.shouldShowMainDclLaunchModePicker(
                dclEnvironmentEnabled = false,
            ),
        )
        assertTrue(
            LaunchMainInStockAppWindowDecision.shouldShowMainAppWindowSwitch(
                headUnitIsAndroid10 = false,
                dclApiAvailable = true,
                dclEnvironmentEnabled = false,
            ),
        )
        assertFalse(
            LaunchMainInStockAppWindowDecision.shouldShowMainAppWindowSwitch(
                headUnitIsAndroid10 = false,
                dclApiAvailable = false,
                dclEnvironmentEnabled = false,
            ),
        )
        assertTrue(
            LaunchMainInStockAppWindowDecision.shouldShowMainAppWindowSwitch(
                headUnitIsAndroid10 = true,
                dclApiAvailable = false,
                dclEnvironmentEnabled = false,
            ),
        )
    }
}
