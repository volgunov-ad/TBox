package vad.dashing.rootsvc.daemon;

import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.Charset;

import vad.dashing.dclwm.Helper;
import vad.dashing.dclwm.Protocol;
import vad.dashing.rootsvc.policy.DeadSystemCause;
import vad.dashing.rootsvc.policy.FrameworkWatchState;
import vad.dashing.rootsvc.policy.ProcIdentity;

/**
 * A9 watchdog: {@code system_server} identity change restarts the daemon (exit 43).
 * {@code DeadObjectException} in Session / InputBridge only wakes an immediate sample.
 */
public final class FrameworkWatch {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    public static final long POLL_MS = 3_000L;
    public static final long MIN_RESTART_INTERVAL_MS = 10_000L;
    public static final long RECOVER_BUDGET_MS = 120_000L;
    private static final long[] RECOVER_DELAYS_MS = new long[] {2_000L, 3_000L, 5_000L, 5_000L};

    private static final Object LOCK = new Object();
    private static FrameworkWatchState state;
    private static volatile boolean started;
    private static volatile boolean wake;

    private FrameworkWatch() {
    }

    /** Call from {@link ServiceMain#main} before {@link DclwmSessionHost#get()}. */
    public static void captureBaseline() {
        if (Build.VERSION.SDK_INT != 28) {
            return;
        }
        synchronized (LOCK) {
            if (state == null) {
                state = new FrameworkWatchState(MIN_RESTART_INTERVAL_MS);
            }
            ProcIdentity current = readSystemServer();
            state.onSample(current, System.currentTimeMillis());
            if (current != null) {
                ServiceLog.info("system_server baseline pid=" + current.pid
                        + " starttime=" + current.starttime);
            } else {
                ServiceLog.info("system_server baseline missing");
            }
        }
    }

    public static void start() {
        if (Build.VERSION.SDK_INT != 28) {
            return;
        }
        if (started) {
            return;
        }
        started = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "rootsvc-fw-watch");
        t.setDaemon(true);
        t.start();
        recoverWantedAgent();
    }

    public static void nudge() {
        wake = true;
    }

    public static void nudgeIfDeadBinder(Throwable err) {
        if (DeadSystemCause.hasDeadBinderException(err)) {
            nudge();
        }
    }

    private static void loop() {
        while (true) {
            try {
                Thread.sleep(wake ? 50L : POLL_MS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
            wake = false;
            sampleAndMaybeRestart();
        }
    }

    private static void sampleAndMaybeRestart() {
        FrameworkWatchState.Decision decision;
        ProcIdentity current = readSystemServer();
        ProcIdentity previous;
        synchronized (LOCK) {
            if (state == null) {
                state = new FrameworkWatchState(MIN_RESTART_INTERVAL_MS);
            }
            previous = state.baseline();
            decision = state.onSample(current, System.currentTimeMillis());
        }
        if (decision != FrameworkWatchState.Decision.RESTART) {
            return;
        }
        String reason = "system_server_pid_changed old="
                + formatIdentity(previous) + " new=" + formatIdentity(current);
        ServiceLog.warn(reason);
        appendVdLog(reason);
        Helper.killVdAgentIfOurs("system_server_pid_changed");
        ServiceMain.exitForFrameworkRestart(reason);
    }

    private static void recoverWantedAgent() {
        if (!VdWanted.isWantedThisBoot()) {
            return;
        }
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                recoverLoop();
            }
        }, "rootsvc-vd-recover");
        t.setDaemon(true);
        t.start();
    }

    private static void recoverLoop() {
        long deadline = System.currentTimeMillis() + RECOVER_BUDGET_MS;
        int attempt = 0;
        while (System.currentTimeMillis() < deadline) {
            long delay = attempt < RECOVER_DELAYS_MS.length
                    ? RECOVER_DELAYS_MS[attempt]
                    : 10_000L;
            try {
                Thread.sleep(delay);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
            attempt++;
            if (!PmProbe.androidReady()) {
                ServiceLog.info("vd recover wait framework attempt=" + attempt);
                continue;
            }
            try {
                String reply = DclwmSessionHost.get().ensureAgent(false);
                ServiceLog.info("vd recover ensure " + (reply == null ? "null" : reply.trim()));
                if (reply != null && reply.trim().startsWith("OK")) {
                    return;
                }
            } catch (Throwable error) {
                ServiceLog.warn("vd recover " + error.getMessage());
            }
        }
        ServiceLog.warn("vd recover gave up after " + RECOVER_BUDGET_MS + " ms");
    }

    static ProcIdentity readSystemServer() {
        FrameworkWatchState snapshot;
        synchronized (LOCK) {
            snapshot = state;
        }
        if (snapshot != null && snapshot.baseline() != null && !snapshot.missing()) {
            int pid = snapshot.baseline().pid;
            ProcIdentity known = ProcFs.readIdentity(pid);
            if (known != null && ProcIdentity.cmdlineHasExactArg(
                    ProcFs.readCmdline(pid), "system_server")) {
                return known;
            }
        }
        int pid = ProcFs.findPidByCmdlineArg("system_server");
        if (pid <= 0) {
            return null;
        }
        return ProcFs.readIdentity(pid);
    }

    private static String formatIdentity(ProcIdentity id) {
        if (id == null) {
            return "none";
        }
        return id.pid + "/" + id.starttime;
    }

    public static void appendVdLog(String line) {
        FileOutputStream out = null;
        try {
            File log = new File(Protocol.VD_LOG_FILE);
            File parent = log.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            out = new FileOutputStream(log, true);
            String stamped = new java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS", java.util.Locale.US)
                    .format(new java.util.Date()) + " " + line + "\n";
            out.write(stamped.getBytes(UTF8));
            out.flush();
        } catch (Exception ignored) {
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception ignored) {
                }
            }
        }
    }
}
