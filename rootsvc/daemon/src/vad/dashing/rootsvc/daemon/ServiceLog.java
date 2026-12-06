package vad.dashing.rootsvc.daemon;

/**
 * Daemon log to stderr only. {@code supervisor.sh} / EnsureDaemon already redirect
 * app_process stderr into {@code /data/local/vad-rootsvc/rootsvc.log}.
 */
public final class ServiceLog {
    private ServiceLog() {
    }

    public static void info(String msg) {
        System.err.println("I " + msg);
    }

    public static void warn(String msg) {
        System.err.println("W " + msg);
    }
}
