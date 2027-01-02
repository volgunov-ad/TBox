package vad.dashing.rootsvc.daemon;

import vad.dashing.rootsvc.policy.PmGuard;

/** Timed {@code pm} probes used by the watchdog, peer lookup, and framework-ready checks. */
public final class PmProbe {
    public static final long PM_TIMEOUT_MS = 3_000L;

    private PmProbe() {
    }

    public static boolean androidReady() {
        String out = pmPath("android");
        return PmGuard.androidPmReady(out);
    }

    public static String pmPath(String pkg) {
        try {
            Shell.Result r = Shell.run(PM_TIMEOUT_MS, "pm", "path", pkg);
            if (r.exit == 124) {
                return null;
            }
            return r.stdout;
        } catch (Exception error) {
            ServiceLog.warn("pm path " + pkg + " " + error.getMessage());
            return null;
        }
    }

    public static String listPackagesWithUid() {
        try {
            Shell.Result r = Shell.run(PM_TIMEOUT_MS, "pm", "list", "packages", "-U");
            if (r.exit == 124) {
                return null;
            }
            if (r.exit != 0 && (r.stdout == null || r.stdout.indexOf("package:") < 0)) {
                return null;
            }
            return r.stdout;
        } catch (Exception error) {
            ServiceLog.warn("pm list " + error.getMessage());
            return null;
        }
    }
}
