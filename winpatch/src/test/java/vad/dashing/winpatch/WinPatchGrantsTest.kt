package vad.dashing.winpatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.winpatch.overlay.WinPatchGrants

class WinPatchGrantsTest {
    private val pkg = "vad.dashing.winpatch"
    private val component = WinPatchGrants.component(pkg)
    private val other = "com.example.other/com.example.other.OtherService"

    @Test
    fun commandsHaveNoSingleQuotes() {
        val commands = listOf(
            WinPatchGrants.overlayCommand(pkg),
            WinPatchGrants.writeSecureSettingsCommand(pkg),
            WinPatchGrants.postNotificationsCommand(pkg),
            WinPatchGrants.readServicesCommand(),
            WinPatchGrants.writeServicesCommand(component),
            WinPatchGrants.writeServicesCommand(""),
            WinPatchGrants.writeServicesCommand("$other:$component"),
            WinPatchGrants.accessibilityEnabledCommand(true),
            WinPatchGrants.accessibilityEnabledCommand(false),
        )
        for (command in commands) {
            assertFalse(command, '\'' in command)
        }
        assertEquals("appops set $pkg SYSTEM_ALERT_WINDOW allow", WinPatchGrants.overlayCommand(pkg))
        assertEquals("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS", WinPatchGrants.writeSecureSettingsCommand(pkg))
        assertTrue(WinPatchGrants.writeServicesCommand("").contains("\"\""))
    }

    @Test
    fun withServiceAppendsOnceAndKeepsOthers() {
        assertEquals(component, WinPatchGrants.withService(null, component))
        assertEquals(component, WinPatchGrants.withService("null", component))
        assertEquals(component, WinPatchGrants.withService("  ", component))
        assertEquals("$other:$component", WinPatchGrants.withService(other, component))
        assertEquals("$other:$component", WinPatchGrants.withService("$other:$component", component))
        val short = "$pkg/.overlay.WinPatchAccessibilityService"
        assertEquals("$other:$short", WinPatchGrants.withService("$other:$short", component))
    }

    @Test
    fun withoutServiceRemovesOnlyThisComponent() {
        assertEquals("", WinPatchGrants.withoutService(component, component))
        assertEquals(other, WinPatchGrants.withoutService("$other:$component", component))
        assertEquals("$other:$component", WinPatchGrants.withoutService("$other:$component", "com.missing/Missing"))
        assertEquals("", WinPatchGrants.normalize("null"))
        assertEquals(component, WinPatchGrants.normalize("$component\n"))
    }
}
