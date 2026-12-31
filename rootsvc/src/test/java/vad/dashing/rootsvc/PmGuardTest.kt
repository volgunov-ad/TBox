package vad.dashing.rootsvc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.rootsvc.policy.PmGuard

class PmGuardTest {
    @Test
    fun unavailablePmIsNotUninstalledPackage() {
        val status = PmGuard.watchdogStatus(false, null)
        assertEquals(PmGuard.WatchdogStatus.PM_UNAVAILABLE, status)
        assertFalse(PmGuard.mayExitBecauseWatchdogMissing(status))
    }

    @Test
    fun missingPackageOnlyWhenPmAnswered() {
        val missing = PmGuard.watchdogStatus(true, "")
        assertEquals(PmGuard.WatchdogStatus.MISSING, missing)
        assertTrue(PmGuard.mayExitBecauseWatchdogMissing(missing))
        val installed = PmGuard.watchdogStatus(true, "package:/data/app/vad.dashing.rootsvc")
        assertEquals(PmGuard.WatchdogStatus.INSTALLED, installed)
        assertFalse(PmGuard.mayExitBecauseWatchdogMissing(installed))
    }

    @Test
    fun failedLookupIsNotCached() {
        assertFalse(PmGuard.shouldCachePeerLookup(false))
        assertTrue(PmGuard.shouldCachePeerLookup(true))
        assertTrue(PmGuard.androidPmReady("package:/system/framework/framework-res.apk"))
        assertFalse(PmGuard.androidPmReady(""))
        assertFalse(PmGuard.androidPmReady(null))
        val secondProbeFailed = PmGuard.watchdogStatus(true, null)
        assertEquals(PmGuard.WatchdogStatus.PM_UNAVAILABLE, secondProbeFailed)
        assertFalse(PmGuard.mayExitBecauseWatchdogMissing(secondProbeFailed))
    }
}
