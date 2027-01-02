package vad.dashing.tbox.dcl

import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DclLauncherLivenessTest {

    @Test
    fun shouldRefreshInstallState_dclAddRemoveReplace() {
        val dcl = DclLauncherApiContract.LAUNCHER_PACKAGE
        assertTrue(DclLauncherLiveness.shouldRefreshInstallState(Intent.ACTION_PACKAGE_ADDED, dcl))
        assertTrue(DclLauncherLiveness.shouldRefreshInstallState(Intent.ACTION_PACKAGE_REMOVED, dcl))
        assertTrue(DclLauncherLiveness.shouldRefreshInstallState(Intent.ACTION_PACKAGE_REPLACED, dcl))
        assertTrue(DclLauncherLiveness.shouldRefreshInstallState(Intent.ACTION_PACKAGE_ADDED, null))
        assertTrue(DclLauncherLiveness.shouldRefreshInstallState(Intent.ACTION_PACKAGE_ADDED, "  "))
    }

    @Test
    fun shouldRefreshInstallState_ignoresOtherPackagesAndActions() {
        assertFalse(
            DclLauncherLiveness.shouldRefreshInstallState(
                Intent.ACTION_PACKAGE_ADDED,
                "com.example.maps",
            ),
        )
        assertFalse(
            DclLauncherLiveness.shouldRefreshInstallState(
                Intent.ACTION_PACKAGE_CHANGED,
                DclLauncherApiContract.LAUNCHER_PACKAGE,
            ),
        )
        assertFalse(DclLauncherLiveness.shouldRefreshInstallState(Intent.ACTION_BOOT_COMPLETED, null))
        assertFalse(DclLauncherLiveness.shouldRefreshInstallState(null, DclLauncherApiContract.LAUNCHER_PACKAGE))
    }

    @Test
    fun processLikelyDead_falseWhenDclVisible() {
        assertFalse(
            DclLauncherLiveness.processLikelyDead(
                runningPackageNames = setOf(
                    "vad.dashing.tbox",
                    DclLauncherApiContract.LAUNCHER_PACKAGE,
                    "com.android.systemui",
                ),
                selfPackageName = "vad.dashing.tbox",
            ),
        )
    }

    @Test
    fun processLikelyDead_trueWhenOthersVisibleButNotDcl() {
        assertTrue(
            DclLauncherLiveness.processLikelyDead(
                runningPackageNames = setOf(
                    "vad.dashing.tbox",
                    "com.android.systemui",
                    "com.example.maps",
                ),
                selfPackageName = "vad.dashing.tbox",
            ),
        )
    }

    @Test
    fun processLikelyDead_falseWhenOnlySelfVisible() {
        // Filtered process list — do not force raw fallback.
        assertFalse(
            DclLauncherLiveness.processLikelyDead(
                runningPackageNames = setOf("vad.dashing.tbox"),
                selfPackageName = "vad.dashing.tbox",
            ),
        )
    }

    @Test
    fun processLikelyDead_falseWhenNullOrEmpty() {
        assertFalse(
            DclLauncherLiveness.processLikelyDead(
                runningPackageNames = null,
                selfPackageName = "vad.dashing.tbox",
            ),
        )
        assertFalse(
            DclLauncherLiveness.processLikelyDead(
                runningPackageNames = emptyList(),
                selfPackageName = "vad.dashing.tbox",
            ),
        )
    }

    @Test
    fun bypassBinder_whenPackageMissingOrProcessDeadOrCapabilityMissing() {
        assertTrue(
            dclShouldBypassBinderForRawFallback(
                packageInstalled = false,
                processLikelyDead = false,
                capabilityMissing = false,
            ),
        )
        assertTrue(
            dclShouldBypassBinderForRawFallback(
                packageInstalled = true,
                processLikelyDead = true,
                capabilityMissing = false,
            ),
        )
        assertTrue(
            dclShouldBypassBinderForRawFallback(
                packageInstalled = true,
                processLikelyDead = false,
                capabilityMissing = true,
            ),
        )
        assertFalse(
            dclShouldBypassBinderForRawFallback(
                packageInstalled = true,
                processLikelyDead = false,
                capabilityMissing = false,
            ),
        )
    }
}
