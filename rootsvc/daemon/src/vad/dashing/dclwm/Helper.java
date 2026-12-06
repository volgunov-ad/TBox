package vad.dashing.dclwm;

import android.net.Credentials;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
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

/**
 * Root-side window helper. mb_daemon starts it once; the launcher then sends
 * one command per connection on the abstract socket {@link Protocol#SOCKET}.
 */
public final class Helper {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int LINE_LIMIT = 512;
    private static final int SOCKET_TIMEOUT_MS = 2000;
    private static final long UID_REFRESH_INTERVAL_MS = 5000L;
    private static final long VD_AGENT_START_TIMEOUT_MS = 4000L;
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
        private final Am am;

        VdAgentSupervisor(Am am) {
            this.am = am;
        }

        @Override
        public synchronized String registerVdAgent() {
            if (!ensureRunning()) {
                return "ERR vdagent_start_failed\n";
            }
            try {
                String resp = sendCommand("PUSH_BINDER");
                return resp.endsWith("\n") ? resp : (resp + "\n");
            } catch (Exception err) {
                System.err.println("vdagent PUSH_BINDER failed: " + err.getMessage());
                return "ERR vdagent_push_failed\n";
            }
        }

        private boolean ensureRunning() {
            String expected = "OK " + Protocol.VERSION;
            try {
                if (expected.equals(sendCommand("PING").trim())) {
                    return true;
                }
            } catch (Exception ignored) {
            }

            killStaleAgent();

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

            long deadline = System.currentTimeMillis() + VD_AGENT_START_TIMEOUT_MS;
            while (System.currentTimeMillis() < deadline) {
                try {
                    if (expected.equals(sendCommand("PING").trim())) {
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

        private void killStaleAgent() {
            File pidFile = new File(Protocol.VD_PID_FILE);
            if (!pidFile.exists()) {
                return;
            }
            try {
                String text = readSmallFile(pidFile).trim();
                int pid = Integer.parseInt(text);
                String cmdline = readSmallFile(new File("/proc/" + pid + "/cmdline"));
                if (cmdline.contains("vad.dashing.dclwm.VdAgent")) {
                    android.os.Process.sendSignal(pid, 9);
                    try {
                        Thread.sleep(100L);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                }
            } catch (Exception ignored) {
            }
            pidFile.delete();
        }

        private static String readSmallFile(File file) {
            FileInputStream in = null;
            try {
                in = new FileInputStream(file);
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] chunk = new byte[256];
                int n;
                while ((n = in.read(chunk)) > 0) {
                    buf.write(chunk, 0, n);
                    if (buf.size() >= 1024) {
                        break;
                    }
                }
                return new String(buf.toByteArray(), UTF8);
            } catch (Exception ignored) {
                return "";
            } finally {
                if (in != null) {
                    try {
                        in.close();
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        private static String sendCommand(String cmd) throws Exception {
            LocalSocket s = new LocalSocket();
            try {
                s.connect(new android.net.LocalSocketAddress(
                        Protocol.VD_SOCKET,
                        android.net.LocalSocketAddress.Namespace.ABSTRACT));
                s.setSoTimeout(SOCKET_TIMEOUT_MS);
                OutputStream out = s.getOutputStream();
                out.write((cmd + "\n").getBytes(UTF8));
                return readLine(new BufferedInputStream(s.getInputStream()));
            } finally {
                try {
                    s.close();
                } catch (Exception ignored) {
                }
            }
        }
    }
}
