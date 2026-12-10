package vad.dashing.rootsvc.client;

/**
 * Packages that {@code wm.force_stop} / Session {@code FORCE_STOP} must not stop.
 * Pure Java for unit tests; used by the daemon Session.
 */
public final class ForceStopPolicy {
    private static final String[] EXACT = {
            Allowlist.PKG_DCL,
            Allowlist.PKG_ROOTSVC,
            "com.wt.launcher3",
            "com.android.launcher3",
            "android",
            "com.android.systemui",
            "com.autopai.system.settings",
            "com.google.android.inputmethod.latin",
    };

    private static final String SYSTEM_PREFIX = "com.android.system";

    private ForceStopPolicy() {
    }

    /** True when force-stop of {@code packageName} must be rejected. */
    public static boolean isForbidden(String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return true;
        }
        for (int i = 0; i < EXACT.length; i++) {
            if (EXACT[i].equals(packageName)) {
                return true;
            }
        }
        return packageName.startsWith(SYSTEM_PREFIX);
    }

    /**
     * Session text reply when the package is forbidden, or {@code null} when allowed.
     * Keeps {@code ERR launcher} for the DCL package (same as other wm.* ops).
     */
    public static String rejectReply(String packageName) {
        if (!isForbidden(packageName)) {
            return null;
        }
        if (Allowlist.PKG_DCL.equals(packageName)) {
            return "ERR launcher\n";
        }
        return "ERR forbidden\n";
    }
}
