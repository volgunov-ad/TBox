package vad.dashing.rootsvc.policy;

/**
 * Tracks {@code system_server} identity (PID + starttime). The first appearance
 * becomes the baseline without a restart. A later identity change requests one
 * daemon restart, with a minimum interval between restarts.
 */
public final class FrameworkWatchState {
    public enum Decision {
        NONE,
        RESTART
    }

    private final long minIntervalMs;
    private ProcIdentity baseline;
    private boolean missing;
    private long lastRestartAtMs = Long.MIN_VALUE / 4;

    public FrameworkWatchState(long minIntervalMs) {
        this.minIntervalMs = minIntervalMs;
    }

    public ProcIdentity baseline() {
        return baseline;
    }

    public boolean missing() {
        return missing;
    }

    /**
     * @param current live identity, or {@code null} when {@code system_server} is not found
     */
    public Decision onSample(ProcIdentity current, long nowMs) {
        if (current == null) {
            if (baseline != null) {
                missing = true;
            }
            return Decision.NONE;
        }
        if (baseline == null) {
            baseline = current;
            missing = false;
            return Decision.NONE;
        }
        if (baseline.same(current)) {
            missing = false;
            return Decision.NONE;
        }
        if (nowMs - lastRestartAtMs < minIntervalMs) {
            return Decision.NONE;
        }
        lastRestartAtMs = nowMs;
        baseline = current;
        missing = false;
        return Decision.RESTART;
    }

    public static boolean wantedForBoot(String markerText, String bootId) {
        if (markerText == null || bootId == null) {
            return false;
        }
        String marker = markerText.trim();
        String boot = bootId.trim();
        return marker.length() > 0 && boot.length() > 0 && marker.equals(boot);
    }
}
