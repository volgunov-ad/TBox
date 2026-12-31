package vad.dashing.dclwm;

import android.net.Credentials;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import vad.dashing.rootsvc.daemon.PmProbe;
import vad.dashing.rootsvc.daemon.ProcFs;
import vad.dashing.rootsvc.daemon.VdWanted;
import vad.dashing.rootsvc.policy.ProcIdentity;
import vad.dashing.rootsvc.policy.VdPushPolicy;

/**
 * Root-side window helper. mb_daemon starts it once; the launcher then sends
 * one command per connection on the abstract socket {@link Protocol#SOCKET}.
 */
public final class Helper {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int LINE_LIMIT = 512;
    private static final int SOCKET_TIMEOUT_MS = 2000;
    private static final int PUSH_BINDER_TIMEOUT_MS = 6000;
    private static final long UID_REFRESH_INTERVAL_MS = 5000L;
    private static final long VD_AGENT_START_TIMEOUT_MS = 4000L;
    private static final long VD_ENSURE_BUDGET_MS = 12_000L;
    private static final long VD_KILL_WAIT_MS = 2_000L;
    private static final long IAM_NULL_WAIT_MS = 3_000L;
    private static final Object UID_LOCK = new Object();
    /** Cap long-lived INPUT_STREAM workers so a misbehaving client cannot exhaust threads. */
    private static final int MAX_INPUT_STREAMS = 8;
    private static final AtomicInteger INPUT_STREAMS = new AtomicInteger();
    private static final AtomicBoolean LEGACY_SOCKET_STARTED = new AtomicBoolean(false);
    private static final long MAX_VD_LOG_BYTES = 1L * 1024L * 1024L;

    private static final class ClientTask implements Runnable {
        final LocalSocket client;
        final Session session;
        final Am am;
        final InputBridge inputBridge;

        ClientTask(LocalSocket client, Session session, Am am, InputBridge inputBridge) {
            this.client = client;
            this.session = session;
            this.am = am;
            this.inputBridge = inputBridge;
        }

        @Override
        public void run() {
            boolean handedOff = false;
            try {
                client.setSoTimeout(SOCKET_TIMEOUT_MS);
                handedOff = serve(client, session, am, inputBridge);
            } catch (Throwable error) {
                System.err.println("client " + error.getClass().getSimpleName() + ": " + error.getMessage());
                if (error instanceof OutOfMemoryError || error instanceof VirtualMachineError) {
                    System.err.println("fatal VM error in dclwm worker, exiting for clean restart");
                    System.err.flush();
                    System.exit(1);
                }
            } finally {
                if (!handedOff) {
                    closeSocketQuietly(client);
                }
            }
        }
    }

    private static void closeSocketQuietly(LocalSocket socket) {
        if (socket == null) {
            return;
        }
        try {
            socket.close();
        } catch (Exception ignored) {
            // The client already went away.
        }
    }

    /** Build the VdAgent supervisor used by Session / rootsvc JSON {@code vd.ensure_agent}. */
    public static VdAgentDelegate createVdAgentSupervisor(Am am) {
        return new VdAgentSupervisor(am);
    }

    /** Kill the running VdAgent only when cmdline is exactly our main class. */
    public static void killVdAgentIfOurs(String reason) {
        VdAgentSupervisor.killOurs(reason);
    }

    /**
     * Start the legacy abstract {@link Protocol#SOCKET} accept loop on a daemon thread.
     * Creates a private Session; prefer {@link #startEmbedded(Session, Am, InputBridge)} when
     * sharing Session with rootsvc JSON {@code wm.*}/{@code vd.*}. Does not {@code System.exit}
     * on bind failure.
     */
    public static void startEmbedded() {
        ProcessAm am = new ProcessAm();
        InputBridge inputBridge = new InputBridge();
        Session session = new Session(am, inputBridge, new VdAgentSupervisor(am));
        startEmbedded(session, am, inputBridge);
    }

    /**
     * Start the legacy abstract {@link Protocol#SOCKET} accept loop on a daemon thread using a
     * shared Session (rootsvc JSON API and legacy socket must not run two supervisors).
     */
    public static void startEmbedded(final Session session, final Am am, final InputBridge inputBridge) {
        if (!LEGACY_SOCKET_STARTED.compareAndSet(false, true)) {
            System.err.println("dclwm legacy socket already started — skip duplicate");
            return;
        }
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                runServer(session, am, inputBridge, /*exitOnBindFailure=*/false);
            }
        }, "rootsvc-dclwm");
        t.setDaemon(true);
        t.start();
    }

    public static void main(String[] args) {
        ProcessAm am = new ProcessAm();
        InputBridge inputBridge = new InputBridge();
        Session session = new Session(am, inputBridge, new VdAgentSupervisor(am));
        runServer(session, am, inputBridge, /*exitOnBindFailure=*/true);
    }

    private static void runServer(
            Session session, Am am, InputBridge inputBridge, boolean exitOnBindFailure) {
        LocalServerSocket server;
        try {
            server = new LocalServerSocket(Protocol.SOCKET);
        } catch (Exception error) {
            System.err.println("bind " + error.getMessage());
            if (exitOnBindFailure) {
                System.exit(1);
            }
            return;
        }
        final ExecutorService workers = new ThreadPoolExecutor(
                4,
                16,
                60L,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<Runnable>(32),
                new ThreadFactory() {
                    private final AtomicInteger seq = new AtomicInteger(1);

                    @Override
                    public Thread newThread(Runnable r) {
                        Thread t = new Thread(r, "dclwm-worker-" + seq.getAndIncrement());
                        t.setDaemon(true);
                        return t;
                    }
                },
                new RejectedExecutionHandler() {
                    @Override
                    public void rejectedExecution(Runnable r, ThreadPoolExecutor executor) {
                        System.err.println("worker queue full, rejecting connection");
                        if (r instanceof ClientTask) {
                            LocalSocket rejected = ((ClientTask) r).client;
                            try {
                                rejected.setSoTimeout(200);
                                rejected.getOutputStream().write("ERR busy\n".getBytes(UTF8));
                                rejected.shutdownOutput();
                            } catch (Exception ignored) {
                            } finally {
                                closeSocketQuietly(rejected);
                            }
                        }
                    }
                });
        writePid();
        System.err.println("listening uid=" + android.os.Process.myUid());
        while (true) {
            final LocalSocket client;
            try {
                client = server.accept();
            } catch (Throwable error) {
                System.err.println("accept " + error.getClass().getSimpleName() + ": " + error.getMessage());
                if (error instanceof OutOfMemoryError || error instanceof VirtualMachineError) {
                    System.exit(1);
                    return;
                }
                try {
                    Thread.sleep(50L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                continue;
            }
            workers.execute(new ClientTask(client, session, am, inputBridge));
        }
    }

    private static boolean serve(LocalSocket client, Session session, Am am, final InputBridge inputBridge) throws Exception {
        int peer = peerUid(client);
        int launcherUid = launcherUid(am, peer);
        if (!Session.isAllowed(peer, launcherUid)) {
            System.err.println("rejected peer=" + peer + " launcherUid=" + launcherUid);
            OutputStream out = client.getOutputStream();
            out.write("ERR forbidden\n".getBytes(UTF8));
            try {
                client.shutdownOutput();
            } catch (Exception ignored) {
                // The peer already has the bytes.
            }
            return false;
        }
        String line = readLine(new BufferedInputStream(client.getInputStream()));
        if (Protocol.INPUT_STREAM_CMD.equals(line.trim())) {
            if (INPUT_STREAMS.incrementAndGet() > MAX_INPUT_STREAMS) {
                INPUT_STREAMS.decrementAndGet();
                OutputStream busy = client.getOutputStream();
                busy.write("ERR busy\n".getBytes(UTF8));
                try {
                    client.shutdownOutput();
                } catch (Exception ignored) {
                }
                return false;
            }
            System.err.println("peer=" + peer + " opened INPUT_STREAM active=" + INPUT_STREAMS.get());
            OutputStream out = client.getOutputStream();
            out.write("OK\n".getBytes(UTF8));
            client.setSoTimeout(0);
            final LocalSocket streamClient = client;
            Thread inputThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        inputBridge.serveStream(streamClient);
                    } finally {
                        INPUT_STREAMS.decrementAndGet();
                    }
                }
            }, "dclwm-input");
            inputThread.setDaemon(true);
            inputThread.start();
            return true;
        }
        System.err.println("peer=" + peer + " launcherUid=" + launcherUid + " cmd=" + line);
        byte[] response = session.handle(line, peer, launcherUid).getBytes(UTF8);
        OutputStream out = client.getOutputStream();
        out.write(response);
        try {
            client.shutdownOutput();
        } catch (Exception ignored) {
            // The peer already has the bytes.
        }
        return false;
    }

    private static int peerUid(LocalSocket client) {
        try {
            Credentials credentials = client.getPeerCredentials();
            if (credentials == null) {
                return -1;
            }
            return credentials.getUid();
        } catch (Exception error) {
            System.err.println("peer " + error.getMessage());
            return -1;
        }
    }

    private static volatile int cachedLauncherUid = -1;
    private static volatile long lastUidRefreshMs = 0L;

    private static int launcherUid(Am am, int peerUid) {
        if (peerUid == 0) {
            return cachedLauncherUid;
        }
        int current = cachedLauncherUid;
        if (current >= 0 && peerUid == current) {
            return current;
        }
        synchronized (UID_LOCK) {
            current = cachedLauncherUid;
            if (current >= 0 && peerUid == current) {
                return current;
            }
            long now = System.currentTimeMillis();
            if (current >= 0 && (now - lastUidRefreshMs) < UID_REFRESH_INTERVAL_MS) {
                return current;
            }
            lastUidRefreshMs = now;
            try {
                String text = am.run("pm", "list", "packages", "-U", Protocol.LAUNCHER_PACKAGE);
                int uid = LauncherUid.parsePmOutput(text, Protocol.LAUNCHER_PACKAGE);
                if (uid >= 0) {
                    cachedLauncherUid = uid;
                    return uid;
                }
                return cachedLauncherUid;
            } catch (AmFailure failure) {
                System.err.println("uid " + failure.getMessage());
                return cachedLauncherUid;
            }
        }
    }

    private static String readLine(InputStream in) throws Exception {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        boolean sawNewline = false;
        while (buf.size() < LINE_LIMIT) {
            int b = in.read();
            if (b < 0) {
                sawNewline = true;
                break;
            }
            if (b == '\n') {
                sawNewline = true;
                break;
            }
            if (b != '\r') {
                buf.write(b);
            }
        }
        if (!sawNewline) {
            int drained = 0;
            while (drained < 4096) {
                int b = in.read();
                if (b < 0 || b == '\n') {
                    break;
                }
                drained++;
            }
        }
        return new String(buf.toByteArray(), UTF8);
    }

    private static void writePid() {
        FileOutputStream out = null;
        try {
            File pid = new File(Protocol.PID_FILE);
            File parent = pid.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            out = new FileOutputStream(pid);
            out.write(Integer.toString(android.os.Process.myPid()).getBytes(UTF8));
            out.write('\n');
            out.flush();
        } catch (Exception error) {
            System.err.println("pid " + error.getMessage());
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception ignored) {
                    // The pid file is best-effort.
                }
            }
        }
    }

    private static final class VdAgentSupervisor implements VdAgentDelegate {
        private static final Object KILL_LOCK = new Object();
        private final Am am;
        private int consecutivePushTimeouts;

        VdAgentSupervisor(Am am) {
            this.am = am;
        }

        @Override
        public synchronized String registerVdAgent() {
            return registerVdAgent(false);
        }

        @Override
        public synchronized String registerVdAgent(boolean republish) {
            if (republish && !VdWanted.isWantedThisBoot()) {
                return "OK idle\n";
            }
            long deadline = System.currentTimeMillis() + VD_ENSURE_BUDGET_MS;
            String prepared = prepareAgent(deadline);
            if (prepared != null) {
                return prepared;
            }
            PushOutcome first = pushOnce(deadline);
            VdPushPolicy.Next next = VdPushPolicy.afterPush(first.kind, consecutiveAfter(first));
            if (next == VdPushPolicy.Next.RETURN_OK) {
                consecutivePushTimeouts = 0;
                VdWanted.markWanted();
                return withNewline(first.response);
            }
            if (next == VdPushPolicy.Next.RETURN_ERROR) {
                consecutivePushTimeouts = 0;
                return withNewline(first.response);
            }
            if (next == VdPushPolicy.Next.FIRST_TIMEOUT) {
                consecutivePushTimeouts = 1;
                return "ERR push_timeout\n";
            }
            if (next == VdPushPolicy.Next.WAIT_IAM) {
                return handleIamNull(deadline);
            }
            consecutivePushTimeouts = 0;
            String reason = reasonOf(first);
            return restartThenPush(reason, first.response, deadline);
        }

        /**
         * @return {@code null} when the agent can take {@code PUSH_BINDER}; otherwise a finished
         *         response. A PING read timeout while the socket still accepts means the
         *         single-threaded agent is busy, so it is not killed as stale.
         */
        private String prepareAgent(long deadline) {
            PingKind ping = pingOnce(deadline);
            if (ping == PingKind.ALIVE) {
                return null;
            }
            if (ping == PingKind.TIMEOUT && socketAccepts()) {
                if (consecutivePushTimeouts >= 1) {
                    consecutivePushTimeouts = 0;
                    return restartThenPush("push_timeout", "ERR push_timeout", deadline);
                }
                consecutivePushTimeouts = 1;
                return "ERR push_timeout\n";
            }
            return ensureRunning(deadline);
        }

        private String handleIamNull(long deadline) {
            long waitUntil = Math.min(deadline, System.currentTimeMillis() + IAM_NULL_WAIT_MS);
            PushOutcome last = new PushOutcome(VdPushPolicy.Kind.IAM_NULL, "ERR iam_null", false);
            while (System.currentTimeMillis() < waitUntil) {
                try {
                    Thread.sleep(200L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
                last = pushOnce(deadline);
                if (last.kind == VdPushPolicy.Kind.OK) {
                    consecutivePushTimeouts = 0;
                    VdWanted.markWanted();
                    return withNewline(last.response);
                }
                if (last.kind != VdPushPolicy.Kind.IAM_NULL) {
                    VdPushPolicy.Next next = VdPushPolicy.afterPush(last.kind, consecutiveAfter(last));
                    if (next == VdPushPolicy.Next.RETURN_OK) {
                        consecutivePushTimeouts = 0;
                        VdWanted.markWanted();
                        return withNewline(last.response);
                    }
                    if (next == VdPushPolicy.Next.FIRST_TIMEOUT) {
                        consecutivePushTimeouts = 1;
                        return "ERR push_timeout\n";
                    }
                    if (next == VdPushPolicy.Next.RESTART_RETRY
                            || next == VdPushPolicy.Next.SECOND_TIMEOUT_RESTART) {
                        consecutivePushTimeouts = 0;
                        return restartThenPush(reasonOf(last), last.response, deadline);
                    }
                    consecutivePushTimeouts = 0;
                    return withNewline(last.response);
                }
            }
            if (!PmProbe.androidReady()) {
                consecutivePushTimeouts = 0;
                return "ERR iam_null\n";
            }
            consecutivePushTimeouts = 0;
            return restartThenPush("iam_null", last.response, deadline);
        }

        private String restartThenPush(String reason, String lastError, long deadline) {
            if (System.currentTimeMillis() >= deadline) {
                return withNewline(lastError);
            }
            String killErr = restartAgent(reason, deadline);
            if (killErr != null) {
                return killErr;
            }
            if (!PmProbe.androidReady()) {
                return withNewline(lastError);
            }
            if (System.currentTimeMillis() >= deadline) {
                return withNewline(lastError);
            }
            String startErr = ensureRunning(deadline);
            if (startErr != null) {
                return startErr;
            }
            PushOutcome retry = pushOnce(deadline);
            if (retry.kind == VdPushPolicy.Kind.OK) {
                VdWanted.markWanted();
            }
            return withNewline(retry.response);
        }

        private int consecutiveAfter(PushOutcome outcome) {
            if (outcome.kind == VdPushPolicy.Kind.TIMEOUT) {
                return consecutivePushTimeouts + 1;
            }
            return consecutivePushTimeouts;
        }

        private PingKind pingOnce(long deadline) {
            int timeoutMs = remainingTimeoutMs(deadline, SOCKET_TIMEOUT_MS);
            if (timeoutMs <= 0) {
                return PingKind.TIMEOUT;
            }
            String expected = "OK " + Protocol.VERSION;
            try {
                if (expected.equals(sendCommand("PING", timeoutMs).trim())) {
                    return PingKind.ALIVE;
                }
                return PingKind.DOWN;
            } catch (Exception err) {
                if (VdPushPolicy.isReadTimeout(err)) {
                    return PingKind.TIMEOUT;
                }
                return PingKind.DOWN;
            }
        }

        private String ensureRunning(long deadline) {
            PingKind ping = pingOnce(deadline);
            if (ping == PingKind.ALIVE) {
                return null;
            }
            if (ping == PingKind.TIMEOUT && socketAccepts()) {
                return null;
            }
            String killErr = killOurs("stale", deadline);
            if (killErr != null) {
                return killErr;
            }
            if (System.currentTimeMillis() >= deadline) {
                return "ERR vdagent_start_failed\n";
            }
            if (!spawnAndWait(deadline)) {
                return "ERR vdagent_start_failed\n";
            }
            return null;
        }

        private boolean spawnAndWait(long deadline) {
            consecutivePushTimeouts = 0;
            String classpath = System.getenv("CLASSPATH");
            if (classpath == null || classpath.isEmpty()) {
                classpath = Protocol.ROOTSVC_DEX;
            }
            try {
                File logFile = new File(Protocol.VD_LOG_FILE);
                File logParent = logFile.getParentFile();
                if (logParent != null && !logParent.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    logParent.mkdirs();
                }
                if (logFile.exists() && logFile.length() > MAX_VD_LOG_BYTES) {
                    File bak = new File(Protocol.VD_LOG_FILE + ".1");
                    //noinspection ResultOfMethodCallIgnored
                    bak.delete();
                    //noinspection ResultOfMethodCallIgnored
                    logFile.renameTo(bak);
                }
                if (!logFile.exists()) {
                    logFile.createNewFile();
                }
                logFile.setReadable(true, false);

                ProcessBuilder pb = new ProcessBuilder(
                        "/system/bin/app_process",
                        "/system/bin",
                        "vad.dashing.dclwm.VdAgent");
                pb.environment().put("CLASSPATH", classpath);
                pb.redirectInput(new File("/dev/null"));
                pb.redirectErrorStream(true);
                pb.redirectOutput(ProcessBuilder.Redirect.appendTo(logFile));
                pb.start();
            } catch (Exception err) {
                System.err.println("vdagent spawn failed: " + err.getMessage());
                return false;
            }

            String expected = "OK " + Protocol.VERSION;
            long startDeadline = Math.min(deadline, System.currentTimeMillis() + VD_AGENT_START_TIMEOUT_MS);
            while (System.currentTimeMillis() < startDeadline) {
                int timeoutMs = remainingTimeoutMs(startDeadline, SOCKET_TIMEOUT_MS);
                if (timeoutMs <= 0) {
                    break;
                }
                try {
                    if (expected.equals(sendCommand("PING", timeoutMs).trim())) {
                        return true;
                    }
                } catch (Exception ignored) {
                }
                try {
                    Thread.sleep(100L);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            System.err.println("vdagent did not respond within deadline");
            return false;
        }

        private String restartAgent(String reason, long deadline) {
            int oldPid = resolveAgentPid();
            String killErr = killOurs(reason, deadline);
            if (killErr != null) {
                return killErr;
            }
            if (!PmProbe.androidReady()) {
                return null;
            }
            if (System.currentTimeMillis() >= deadline) {
                return "ERR vdagent_start_failed\n";
            }
            if (!spawnAndWait(deadline)) {
                return "ERR vdagent_start_failed\n";
            }
            int newPid = resolveAgentPid();
            logRestart(reason, oldPid, newPid);
            return null;
        }

        static String killOurs(String reason) {
            return killOurs(reason, System.currentTimeMillis() + VD_KILL_WAIT_MS);
        }

        static String killOurs(String reason, long deadline) {
            synchronized (KILL_LOCK) {
                int pid = resolveAgentPid();
                if (pid <= 0) {
                    return null;
                }
                byte[] cmdline = ProcFs.readCmdline(pid);
                if (!ProcIdentity.isVdAgentCmdline(cmdline)) {
                    System.err.println("vdagent kill skipped pid=" + pid + " cmdline mismatch");
                    return null;
                }
                android.os.Process.sendSignal(pid, 9);
                long waitUntil = Math.min(deadline, System.currentTimeMillis() + VD_KILL_WAIT_MS);
                while (System.currentTimeMillis() < waitUntil) {
                    boolean gone = !ProcFs.processAlive(pid);
                    boolean socketFree = !socketAccepts();
                    if (gone && socketFree) {
                        new File(Protocol.VD_PID_FILE).delete();
                        return null;
                    }
                    try {
                        Thread.sleep(50L);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
                System.err.println("vdagent kill failed pid=" + pid + " reason=" + reason);
                return "ERR vdagent_kill_failed\n";
            }
        }

        private static int resolveAgentPid() {
            LocalSocket s = new LocalSocket();
            try {
                s.connect(new LocalSocketAddress(
                        Protocol.VD_SOCKET, LocalSocketAddress.Namespace.ABSTRACT));
                Credentials creds = s.getPeerCredentials();
                if (creds != null && creds.getPid() > 0) {
                    return creds.getPid();
                }
            } catch (Exception ignored) {
            } finally {
                try {
                    s.close();
                } catch (Exception ignored) {
                }
            }
            try {
                String text = ProcFs.readSmall(new File(Protocol.VD_PID_FILE), 32).trim();
                if (text.length() == 0) {
                    return -1;
                }
                return Integer.parseInt(text);
            } catch (Exception ignored) {
                return -1;
            }
        }

        private static boolean socketAccepts() {
            LocalSocket s = new LocalSocket();
            try {
                s.connect(new LocalSocketAddress(
                        Protocol.VD_SOCKET, LocalSocketAddress.Namespace.ABSTRACT));
                return true;
            } catch (Exception ignored) {
                return false;
            } finally {
                try {
                    s.close();
                } catch (Exception ignored) {
                }
            }
        }

        private PushOutcome pushOnce(long deadline) {
            int timeoutMs = remainingTimeoutMs(deadline, PUSH_BINDER_TIMEOUT_MS);
            if (timeoutMs <= 0) {
                return new PushOutcome(VdPushPolicy.Kind.TIMEOUT, "ERR push_timeout", true);
            }
            try {
                String resp = sendCommand("PUSH_BINDER", timeoutMs);
                VdPushPolicy.Kind kind = VdPushPolicy.classifyResponse(resp);
                return new PushOutcome(kind, resp, false);
            } catch (Exception err) {
                boolean timeout = VdPushPolicy.isReadTimeout(err);
                VdPushPolicy.Kind kind = VdPushPolicy.classifySocketFailure(timeout);
                String msg = timeout ? "ERR push_timeout" : "ERR vdagent_push_failed";
                System.err.println("vdagent PUSH_BINDER failed: " + err.getMessage());
                return new PushOutcome(kind, msg, timeout);
            }
        }

        private static int remainingTimeoutMs(long deadline, int preferredMs) {
            long left = deadline - System.currentTimeMillis();
            if (left <= 0L) {
                return 0;
            }
            if (left > preferredMs) {
                return preferredMs;
            }
            return (int) left;
        }

        private static String reasonOf(PushOutcome outcome) {
            if (outcome.kind == VdPushPolicy.Kind.DEAD_SYSTEM) {
                return "dead_system_binder";
            }
            if (outcome.kind == VdPushPolicy.Kind.TIMEOUT) {
                return "push_timeout";
            }
            if (outcome.kind == VdPushPolicy.Kind.IAM_NULL) {
                return "iam_null";
            }
            return "socket";
        }

        private static void logRestart(String reason, int oldPid, int newPid) {
            String line = "vdagent restart reason=" + reason
                    + " oldPid=" + oldPid + " newPid=" + newPid;
            System.err.println(line);
            vad.dashing.rootsvc.daemon.FrameworkWatch.appendVdLog(line);
        }

        private static String withNewline(String resp) {
            if (resp == null || resp.length() == 0) {
                return "ERR vdagent_push_failed\n";
            }
            return resp.endsWith("\n") ? resp : (resp + "\n");
        }

        private static String sendCommand(String cmd, int timeoutMs) throws Exception {
            if (timeoutMs <= 0) {
                throw new IOException("Try again");
            }
            LocalSocket s = new LocalSocket();
            try {
                s.connect(new LocalSocketAddress(
                        Protocol.VD_SOCKET,
                        LocalSocketAddress.Namespace.ABSTRACT));
                s.setSoTimeout(timeoutMs);
                OutputStream out = s.getOutputStream();
                out.write((cmd + "\n").getBytes(UTF8));
                String line = readLine(new BufferedInputStream(s.getInputStream()));
                if (line.length() == 0) {
                    throw new java.io.EOFException("empty");
                }
                return line;
            } finally {
                try {
                    s.close();
                } catch (Exception ignored) {
                }
            }
        }

        private enum PingKind {
            ALIVE,
            TIMEOUT,
            DOWN
        }

        private static final class PushOutcome {
            final VdPushPolicy.Kind kind;
            final String response;
            final boolean timeout;

            PushOutcome(VdPushPolicy.Kind kind, String response, boolean timeout) {
                this.kind = kind;
                this.response = response;
                this.timeout = timeout;
            }
        }
    }
}
