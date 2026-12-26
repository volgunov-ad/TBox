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
            ),
        )
        assertFalse(
            StoreGrantPermissions.shouldShowButton(
                isHeadUnit = true,
                phoneDistribution = false,
                installed = true,
                grantPermissions = prepared,
                adbQuietlyAvailable = false,
            ),
        )
        assertFalse(
            StoreGrantPermissions.shouldShowButton(
                isHeadUnit = true,
                phoneDistribution = false,
                installed = false,
                grantPermissions = prepared,
                adbQuietlyAvailable = true,
            ),
        )
        assertFalse(
            StoreGrantPermissions.shouldShowButton(
                isHeadUnit = true,
                phoneDistribution = false,
                installed = true,
                grantPermissions = emptyList(),
                adbQuietlyAvailable = true,
            ),
        )
        assertFalse(
            StoreGrantPermissions.shouldShowButton(
                isHeadUnit = false,
                phoneDistribution = false,
                installed = true,
                grantPermissions = prepared,
                adbQuietlyAvailable = true,
            ),
        )
        assertFalse(
            StoreGrantPermissions.shouldShowButton(
                isHeadUnit = true,
                phoneDistribution = true,
                installed = true,
                grantPermissions = prepared,
                adbQuietlyAvailable = true,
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
            StoreGrantPermissions.commands("vad.dashing.tbox", prepared),
        )
        assertTrue(StoreGrantPermissions.commands("bad package", prepared).isEmpty())
        assertTrue(
            StoreGrantPermissions.commands(
                "vad.dashing.tbox",
                listOf(StoreGrantPermission("pm", "android.permission.INTERNET")),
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
            StoreGrantPermissions.commands("vad.dashing.store", parsed),
        )
    }
}
