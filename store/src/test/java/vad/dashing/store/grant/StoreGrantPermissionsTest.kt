package vad.dashing.store.grant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreGrantPermissionsTest {

    private val prepared = listOf(
        StoreGrantPermission("pm", "android.permission.ACCESS_FINE_LOCATION"),
        StoreGrantPermission("appops", "SYSTEM_ALERT_WINDOW"),
        StoreGrantPermission("pm", "android.permission.WRITE_SECURE_SETTINGS"),
        StoreGrantPermission("pm", "android.permission.BLUETOOTH_PRIVILEGED"),
    )

    @Test
    fun buttonVisibleOnlyWhenInstalledListAndQuietAdb() {
        assertTrue(
            StoreGrantPermissions.shouldShowButton(
                isHeadUnit = true,
                phoneDistribution = false,
                installed = true,
                grantPermissions = prepared,
                adbQuietlyAvailable = true,
                sdkInt = 28,
            ),
        )
        assertFalse(
            StoreGrantPermissions.shouldShowButton(
                isHeadUnit = true,
                phoneDistribution = false,
                installed = true,
                grantPermissions = prepared,
                adbQuietlyAvailable = false,
                sdkInt = 28,
            ),
        )
        assertFalse(
            StoreGrantPermissions.shouldShowButton(
                isHeadUnit = true,
                phoneDistribution = false,
                installed = false,
                grantPermissions = prepared,
                adbQuietlyAvailable = true,
                sdkInt = 28,
            ),
        )
        assertFalse(
            StoreGrantPermissions.shouldShowButton(
                isHeadUnit = true,
                phoneDistribution = false,
                installed = true,
                grantPermissions = emptyList(),
                adbQuietlyAvailable = true,
                sdkInt = 28,
            ),
        )
        assertFalse(
            StoreGrantPermissions.shouldShowButton(
                isHeadUnit = false,
                phoneDistribution = false,
                installed = true,
                grantPermissions = prepared,
                adbQuietlyAvailable = true,
                sdkInt = 28,
            ),
        )
        assertFalse(
            StoreGrantPermissions.shouldShowButton(
                isHeadUnit = true,
                phoneDistribution = true,
                installed = true,
                grantPermissions = prepared,
                adbQuietlyAvailable = true,
                sdkInt = 28,
            ),
        )
    }

    @Test
    fun commandsUsePreparedListOnlyAndSkipNonGrantable() {
        assertEquals(
            listOf(
                "pm grant vad.dashing.tbox android.permission.ACCESS_FINE_LOCATION",
                "appops set vad.dashing.tbox SYSTEM_ALERT_WINDOW allow",
                "pm grant vad.dashing.tbox android.permission.WRITE_SECURE_SETTINGS",
            ),
            StoreGrantPermissions.commands("vad.dashing.tbox", prepared, sdkInt = 28),
        )
        assertTrue(StoreGrantPermissions.commands("bad package", prepared, sdkInt = 28).isEmpty())
        assertTrue(
            StoreGrantPermissions.commands(
                "vad.dashing.tbox",
                listOf(StoreGrantPermission("pm", "android.permission.INTERNET")),
                sdkInt = 28,
            ).contains("pm grant vad.dashing.tbox android.permission.INTERNET"),
        )
    }

    @Test
    fun remapsSpecialManifestNamesToAppOps() {
        val parsed = StoreGrantPermissions.parse(
            listOf(
                "android.permission.PACKAGE_USAGE_STATS",
                "android.permission.REQUEST_INSTALL_PACKAGES",
            ),
        )
        assertEquals(
            listOf(
                "appops set vad.dashing.store GET_USAGE_STATS allow",
                "appops set vad.dashing.store REQUEST_INSTALL_PACKAGES allow",
            ),
            StoreGrantPermissions.commands("vad.dashing.store", parsed, sdkInt = 28),
        )
    }

    @Test
    fun skipsPermissionsNewerThanSdkAndHidesEmptyButton() {
        val newer = listOf(
            StoreGrantPermission("pm", "android.permission.POST_NOTIFICATIONS"),
            StoreGrantPermission("pm", "android.permission.ACCESS_BACKGROUND_LOCATION"),
            StoreGrantPermission("appops", "MANAGE_EXTERNAL_STORAGE"),
        )
        assertTrue(StoreGrantPermissions.commands("vad.dashing.mqtt", newer, sdkInt = 28).isEmpty())
        assertFalse(
            StoreGrantPermissions.shouldShowButton(
                isHeadUnit = true,
                phoneDistribution = false,
                installed = true,
                grantPermissions = newer,
                adbQuietlyAvailable = true,
                sdkInt = 28,
            ),
        )
        assertEquals(
            listOf("pm grant vad.dashing.tbox android.permission.ACCESS_FINE_LOCATION"),
            StoreGrantPermissions.commands(
                "vad.dashing.tbox",
                newer + StoreGrantPermission("pm", "android.permission.ACCESS_FINE_LOCATION"),
                sdkInt = 28,
            ),
        )
        assertEquals(
            listOf(
                "pm grant vad.dashing.mqtt android.permission.POST_NOTIFICATIONS",
                "pm grant vad.dashing.mqtt android.permission.ACCESS_BACKGROUND_LOCATION",
                "appops set vad.dashing.mqtt MANAGE_EXTERNAL_STORAGE allow",
            ),
            StoreGrantPermissions.commands("vad.dashing.mqtt", newer, sdkInt = 33),
        )
    }

    @Test
    fun allowsDevelopmentGrantsAndKeepsGetAppOpsStatsDenied() {
        val parsed = StoreGrantPermissions.parse(
            listOf(
                "android.permission.MANAGE_ACTIVITY_STACKS",
                "android.permission.ACTIVITY_EMBEDDING",
                "android.permission.GET_APP_OPS_STATS",
            ),
        )
        assertEquals(
            listOf(
                "pm grant vad.dashing.dcl android.permission.MANAGE_ACTIVITY_STACKS",
                "pm grant vad.dashing.dcl android.permission.ACTIVITY_EMBEDDING",
            ),
            StoreGrantPermissions.commands("vad.dashing.dcl", parsed, sdkInt = 28),
        )
        assertTrue(
            StoreGrantPermissions.parse(listOf("android.permission.GET_APP_OPS_STATS")).isEmpty(),
        )
    }
}
