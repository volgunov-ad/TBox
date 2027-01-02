package vad.dashing.tbox.dcl

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DclLauncherEnvironmentUiPolicyTest {

    @Test
    fun switchLockedAndNoticeShownWhenPackageMissing() {
        assertFalse(DclLauncherEnvironmentUiPolicy.switchEnabled(packageInstalled = false))
        assertTrue(DclLauncherEnvironmentUiPolicy.showNotInstalledNotice(packageInstalled = false))
    }

    @Test
    fun switchEnabledAndNoticeHiddenWhenPackageInstalled() {
        assertTrue(DclLauncherEnvironmentUiPolicy.switchEnabled(packageInstalled = true))
        assertFalse(DclLauncherEnvironmentUiPolicy.showNotInstalledNotice(packageInstalled = true))
    }
}
