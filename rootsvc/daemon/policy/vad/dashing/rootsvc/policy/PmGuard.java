package vad.dashing.rootsvc.policy;

/**
 * {@code pm} unavailable is not the same as an uninstalled watchdog package.
 * A lookup failure must not be cached as an empty package list.
 */
public final class PmGuard {
    public enum WatchdogStatus {
        INSTALLED,
        MISSING,
        PM_UNAVAILABLE
    }

    private PmGuard() {
    }

    public static boolean androidPmReady(String pmPathAndroidOutput) {
        return pmPathAndroidOutput != null && pmPathAndroidOutput.contains("package:");
    }

    public static WatchdogStatus watchdogStatus(boolean androidPmReady, String servicePmPathOutput) {
        if (!androidPmReady) {
            return WatchdogStatus.PM_UNAVAILABLE;
        }
        if (servicePmPathOutput != null && servicePmPathOutput.contains("package:")) {
            return WatchdogStatus.INSTALLED;
        }
        return WatchdogStatus.MISSING;
    }

    /** Exit because the watchdog APK is gone only when {@code pm} itself answered. */
    public static boolean mayExitBecauseWatchdogMissing(WatchdogStatus status) {
        return status == WatchdogStatus.MISSING;
    }

    public static boolean shouldCachePeerLookup(boolean lookupSucceeded) {
        return lookupSucceeded;
    }
}
