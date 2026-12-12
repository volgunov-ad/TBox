import com.sun.jdi.Bootstrap;
import com.sun.jdi.ClassType;
import com.sun.jdi.IntegerValue;
import com.sun.jdi.InvocationException;
import com.sun.jdi.Method;
import com.sun.jdi.ObjectReference;
import com.sun.jdi.ReferenceType;
import com.sun.jdi.StringReference;
import com.sun.jdi.ThreadReference;
import com.sun.jdi.Value;
import com.sun.jdi.VirtualMachine;
import com.sun.jdi.VirtualMachineManager;
import com.sun.jdi.connect.AttachingConnector;
import com.sun.jdi.connect.Connector;
import com.sun.jdi.event.BreakpointEvent;
import com.sun.jdi.event.ClassPrepareEvent;
import com.sun.jdi.event.Event;
import com.sun.jdi.event.EventSet;
import com.sun.jdi.request.BreakpointRequest;
import com.sun.jdi.request.ClassPrepareRequest;
import com.sun.jdi.request.EventRequest;
import com.sun.jdi.request.EventRequestManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One-shot TBox shell client: attaches to the live TBox Monitor process on the
 * head unit over JDWP (adb forward tcp:8700 jdwp:<pid>), invokes methods of the
 * running vad.dashing.tbox.adb.AdbRepository singleton, opens the USB ADB
 * session to the TBox (Neoway, vendorId 10569) and runs shell commands from
 * stdin, one per line, waiting for the exact "] PDID_DONE" marker line that
 * each command must echo at its end.
 *
 * Invoke only works in a thread stopped at a breakpoint: this client arms a
 * breakpoint on android.os.Handler.dispatchMessage (SUSPEND_EVENT_THREAD) and
 * performs every method call from the BreakpointEvent thread. vm.suspend() /
 * thread.suspend() do NOT work here (main sits in nativePollOnce ->
 * IncompatibleThreadStateException). The cached ThreadReference stays valid
 * across EventSet.resume() until the next waitBp().
 *
 * Build: javac -encoding UTF-8 -d <classes dir> JdiUsb3.java
 * Run:   java -cp <classes dir> JdiUsb3 [port]
 * The adb forward must be created by the adb server binary that owns port
 * 8700 (two adb servers can coexist on Windows; check with forward --list).
 */
public class JdiUsb3 {

    static final String REPO_SIG = "vad.dashing.tbox.adb.AdbRepository";
    static final int VENDOR_TBOX = 10569;
    static final int POLL_MAX = 30;

    static VirtualMachine vm;
    static EventRequestManager erm;
    static com.sun.jdi.event.EventQueue eq;
    static BreakpointRequest bpReq;
    static EventSet curSet;
    static ThreadReference evThread;

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8700;
        AttachingConnector ac = null;
        VirtualMachineManager vmm = Bootstrap.virtualMachineManager();
        for (AttachingConnector c : vmm.attachingConnectors()) {
            if (c.name().contains("SocketAttach")) ac = c;
        }
        if (ac == null) throw new IllegalStateException("SocketAttachingConnector not found");
        Map<String, Connector.Argument> a = ac.defaultArguments();
        a.get("hostname").setValue("127.0.0.1");
        a.get("port").setValue(String.valueOf(port));
        vm = ac.attach(a);
        System.out.println("attached: " + vm.name() + " / " + vm.version());
        eq = vm.eventQueue();
        erm = vm.eventRequestManager();
        setupBp();

        if (!waitBp(30000)) {
            System.out.println("NO_EVENTS: Handler.dispatchMessage not hit in 30s (app idle?). Wake the app on HU and retry.");
            finish();
            return;
        }
        try {
            List<ReferenceType> rl = vm.classesByName(REPO_SIG);
            if (rl.isEmpty()) { System.out.println("REPO_CLASS_NOT_LOADED"); return; }
            ReferenceType repo = rl.get(0);
            ObjectReference inst = (ObjectReference) repo.getValue(repo.fieldByName("INSTANCE"));
            if (inst == null) { System.out.println("INSTANCE_NULL"); return; }

            List<ReferenceType> atl = vm.classesByName("android.app.ActivityThread");
            if (atl.isEmpty()) { System.out.println("ACTIVITY_THREAD_NOT_LOADED"); return; }
            ClassType at = (ClassType) atl.get(0);
            Value appV = at.invokeMethod(curThread(), m(at, "currentApplication", "()Landroid/app/Application;"), new ArrayList<Value>(), 0);
            if (appV instanceof ObjectReference) {
                invoke(inst, m(repo, "initialize", "(Landroid/content/Context;)V"), Collections.singletonList(appV));
                System.out.println("initialize ok");
            } else {
                System.out.println("currentApplication=null; skip initialize");
            }
            invoke(inst, m(repo, "refreshUsbDevices", "()V"), new ArrayList<Value>());

            ObjectReference candsFlow = (ObjectReference) invoke(inst, m(repo, "getUsbCandidates", "()Lkotlinx/coroutines/flow/StateFlow;"), new ArrayList<Value>());
            String candsStr = strOf((ObjectReference) flowVal(candsFlow));
            System.out.println("candidates: " + candsStr);

            String stateStr = readState(inst, repo);
            System.out.println("state: " + stateStr);

            String phase = regex("phase=([A-Z]+)", stateStr);
            if ("ERROR".equals(phase)) {
                System.out.println("repo in ERROR (" + stateStr + "); calling disconnect() to reset");
                invoke(inst, m(repo, "disconnect", "()V"), new ArrayList<Value>());
                release();
                boolean reset = false;
                for (int i = 0; i < 10 && !reset; i++) {
                    if (!waitBp(2000)) continue;
                    stateStr = readState(inst, repo);
                    if (regex("phase=([A-Z]+)", stateStr).equals("DISCONNECTED")) reset = true;
                    release();
                }
                if (!reset) { System.out.println("RESET_TIMEOUT: " + stateStr); return; }
                invoke(inst, m(repo, "refreshUsbDevices", "()V"), new ArrayList<Value>());
                candsStr = strOf((ObjectReference) flowVal((ObjectReference) invoke(inst, m(repo, "getUsbCandidates", "()Lkotlinx/coroutines/flow/StateFlow;"), new ArrayList<Value>())));
                System.out.println("candidates after reset: " + candsStr);
                stateStr = readState(inst, repo);
                phase = regex("phase=([A-Z]+)", stateStr);
            }
            if (!"CONNECTED".equals(phase)) {
                if ("ERROR".equals(phase)) { System.out.println("REPO_ERROR: " + stateStr); return; }
                long devId = pickDev(candsStr);
                if (devId < 0) { System.out.println("NO_TBOX_CANDIDATE"); return; }
                boolean hasPerm = regex("deviceId=" + devId + ", name=.*?hasPermission=(true|false)", candsStr).equals("true");
                System.out.println("connectUsb(" + devId + ") hasPermission=" + hasPerm);
                invoke(inst, m(repo, hasPerm ? "connectUsb" : "requestUsbPermission", "(I)V"),
                        Collections.singletonList((Value) vm.mirrorOf((int) devId)));
                release();
                boolean ok = false;
                for (int i = 0; i < POLL_MAX && !ok; i++) {
                    if (!waitBp(5000)) continue;
                    String st = readState(inst, repo);
                    System.out.println("poll " + i + ": " + st);
                    String ph = regex("phase=([A-Z]+)", st);
                    if ("CONNECTED".equals(ph)) ok = true;
                    else if ("ERROR".equals(ph)) { release(); System.out.println("CONNECT_ERROR: " + st); return; }
                    release();
                }
                if (!ok) { System.out.println("CONNECT_TIMEOUT"); return; }
                if (!waitBp(30000)) { System.out.println("NO_EVENTS_AFTER_CONNECT"); return; }
            }
            System.out.println("== TBox shell ready, commands from stdin ==");

            Method clearLog = m(repo, "clearLog", "()V");
            Method execute = m(repo, "execute", "(Ljava/lang/String;)V");
            java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(System.in, java.nio.charset.StandardCharsets.UTF_8));
            String cmd;
            while ((cmd = in.readLine()) != null) {
                cmd = cmd.trim();
                if (cmd.isEmpty() || cmd.startsWith("#")) continue;
                if (cmd.equals("EXIT") || cmd.equals("exit")) break;
                String marker = markerFor(cmd);
                String full = cmd + "; echo " + marker;
                invoke(inst, clearLog, new ArrayList<Value>());
                invoke(inst, execute, Collections.singletonList((Value) vm.mirrorOf(full)));
                release();
                List<String> entries = new ArrayList<>();
                boolean done = false;
                for (int i = 0; i < 20 && !done; i++) {
                    Thread.sleep(2000);
                    if (!waitBp(3000)) continue;
                    entries = readConsole(inst, repo);
                    boolean markerSeen = false;
                    for (String e : entries) {
                        String stripped = e.replaceFirst("^\\[\\d\\d:\\d\\d:\\d\\d\\] ", "").trim();
                        if (stripped.equals(marker)) { markerSeen = true; break; }
                    }
                    if (markerSeen) { done = true; break; }
                    release();
                }
                release();
                boolean skipEcho = false;
                for (String e : entries) {
                    if (!skipEcho && e.contains("$ " + cmd)) { skipEcho = true; }
                    else System.out.println("  | " + e);
                }
                if (!done) System.out.println("  [MARKER_NOT_SEEN: " + marker + "]");
                if (!waitBp(15000)) { System.out.println("NO_EVENT_BEFORE_NEXT_CMD"); return; }
            }
            System.out.println("== DONE ==");
        } finally {
            finish();
        }
    }

    static int markerSeq = 0;

    static String markerFor(String cmd) {
        return "] M" + (markerSeq++) + "_DONE";
    }

    static String readState(ObjectReference inst, ReferenceType repo) throws Exception {
        ObjectReference stateFlow = (ObjectReference) invoke(inst, m(repo, "getState", "()Lkotlinx/coroutines/flow/StateFlow;"), new ArrayList<Value>());
        return strOf((ObjectReference) flowVal(stateFlow));
    }

    static List<String> readConsole(ObjectReference inst, ReferenceType repo) throws Exception {
        ObjectReference consoleFlow = (ObjectReference) invoke(inst, m(repo, "getConsoleLog", "()Lkotlinx/coroutines/flow/StateFlow;"), new ArrayList<Value>());
        return lines(flowVal(consoleFlow));
    }

    static void setupBp() throws Exception {
        List<ReferenceType> hl = vm.classesByName("android.os.Handler");
        if (!hl.isEmpty()) {
            armBp(hl.get(0));
        } else {
            ClassPrepareRequest cpr = erm.createClassPrepareRequest();
            cpr.addClassFilter("android.os.Handler");
            cpr.enable();
            System.out.println("waiting for android.os.Handler class prepare");
        }
    }

    static void armBp(ReferenceType h) throws Exception {
        Method dm = m(h, "dispatchMessage", "(Landroid/os/Message;)V");
        bpReq = erm.createBreakpointRequest(dm.location());
        bpReq.setSuspendPolicy(EventRequest.SUSPEND_EVENT_THREAD);
        bpReq.enable();
        System.out.println("breakpoint armed on Handler.dispatchMessage");
    }

    static boolean waitBp(long timeoutMs) throws Exception {
        for (;;) {
            EventSet es = eq.remove(timeoutMs);
            if (es == null) return false;
            boolean found = false;
            boolean foreign = false;
            for (Event e : es) {
                if (e instanceof ClassPrepareEvent) {
                    ClassPrepareEvent cp = (ClassPrepareEvent) e;
                    if (cp.referenceType().name().equals("android.os.Handler") && bpReq == null) {
                        armBp(cp.referenceType());
                    }
                    foreign = true;
                } else if (e instanceof BreakpointEvent && bpReq != null &&
                        ((BreakpointEvent) e).request().equals(bpReq)) {
                    curSet = es;
                    found = true;
                } else {
                    foreign = true;
                }
            }
            if (found) return true;
            es.resume();
            if (!foreign) return false;
        }
    }

    static ThreadReference curThread() {
        if (curSet == null) {
            if (evThread != null) return evThread;
            throw new IllegalStateException("no current event set");
        }
        for (Event e : curSet) {
            if (e instanceof BreakpointEvent) {
                evThread = ((BreakpointEvent) e).thread();
                return evThread;
            }
        }
        if (evThread != null) return evThread;
        throw new IllegalStateException("no breakpoint event in set");
    }

    static void release() {
        if (curSet != null) {
            try { curSet.resume(); } catch (RuntimeException ignore) { }
            curSet = null;
            evThread = null;
        }
    }

    static void finish() {
        release();
        if (bpReq != null) {
            try { bpReq.disable(); } catch (RuntimeException ignore) { }
        }
        try { vm.dispose(); } catch (RuntimeException ignore) { }
    }

    static long pickDev(String s) {
        Pattern p = Pattern.compile("deviceId=(\\d+), name=([^,]*), vendorId=(\\d+), productId=(\\d+), hasPermission=(true|false)");
        Matcher m = p.matcher(s);
        long fb = -1;
        while (m.find()) {
            if (Integer.parseInt(m.group(3)) != VENDOR_TBOX) continue;
            long id = Long.parseLong(m.group(1));
            if (Boolean.parseBoolean(m.group(5))) return id;
            fb = id;
        }
        return fb;
    }

    static Method m(ReferenceType rt, String name, String sig) {
        for (Method mm : rt.methodsByName(name)) if (mm.signature().equals(sig)) return mm;
        throw new IllegalStateException("method not found: " + name + sig + " on " + rt.name());
    }

    static Value flowVal(ObjectReference flow) {
        return invoke(flow, m(flow.referenceType(), "getValue", "()Ljava/lang/Object;"), new ArrayList<Value>());
    }

    static String strOf(ObjectReference o) {
        Value v = invoke(o, m(o.referenceType(), "toString", "()Ljava/lang/String;"), new ArrayList<Value>());
        return v instanceof StringReference ? ((StringReference) v).value() : String.valueOf(v);
    }

    static List<String> lines(Value v) {
        List<String> out = new ArrayList<>();
        if (!(v instanceof ObjectReference)) return out;
        ObjectReference o = (ObjectReference) v;
        IntegerValue sz = (IntegerValue) invoke(o, m(o.referenceType(), "size", "()I"), new ArrayList<Value>());
        Method get = m(o.referenceType(), "get", "(I)Ljava/lang/Object;");
        for (int i = 0; i < sz.value(); i++) {
            Value el = invoke(o, get, Collections.singletonList((Value) vm.mirrorOf(i)));
            out.add(el instanceof StringReference ? ((StringReference) el).value() : String.valueOf(el));
        }
        return out;
    }

    static Value invoke(ObjectReference o, Method m, List<Value> args) {
        try {
            return o.invokeMethod(curThread(), m, args, 0);
        } catch (InvocationException e) {
            String msg;
            try { msg = strOf(e.exception()); } catch (Exception x) { msg = "?"; }
            throw new RuntimeException("invoke " + m.name() + " threw: " + msg);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("invoke " + m.name() + " failed: " + e, e);
        }
    }

    static String regex(String re, String s) {
        Matcher m = Pattern.compile(re, Pattern.DOTALL).matcher(s);
        return m.find() ? m.group(1) : "";
    }
}
