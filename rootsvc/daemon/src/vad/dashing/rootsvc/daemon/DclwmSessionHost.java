package vad.dashing.rootsvc.daemon;

import org.json.JSONObject;

import java.util.List;
import java.util.Set;

import java.util.Collections;

import vad.dashing.dclwm.AmFailure;
import vad.dashing.dclwm.Helper;
import vad.dashing.dclwm.InputBridge;
import vad.dashing.dclwm.ProcessAm;
import vad.dashing.dclwm.Protocol;
import vad.dashing.dclwm.Session;
import vad.dashing.dclwm.VdAgentDelegate;
import vad.dashing.dclwm.WindowTask;
import vad.dashing.rootsvc.client.Allowlist;
import vad.dashing.rootsvc.client.RootSvcProtocol;

/**
 * Shared Session + InputBridge for JSON {@code wm.*}/{@code vd.*}.
 * Legacy abstract socket {@code dclwm} is started separately via {@link Helper#startEmbedded()}.
 */
public final class DclwmSessionHost {
    private static final Object LOCK = new Object();
    private static DclwmSessionHost instance;

    private final ProcessAm am = new ProcessAm();
    private final InputBridge inputBridge = new InputBridge();
    private final VdAgentDelegate vdAgentDelegate;
    private final Session session;

    private DclwmSessionHost() {
        this.vdAgentDelegate = Helper.createVdAgentSupervisor(am);
        this.session = new Session(am, inputBridge, vdAgentDelegate);
    }

    public static DclwmSessionHost get() {
        synchronized (LOCK) {
            if (instance == null) {
                instance = new DclwmSessionHost();
                Helper.startEmbedded(instance.session, instance.am, instance.inputBridge);
            }
            return instance;
        }
    }

    public Session session() {
        return session;
    }

    public VdAgentDelegate vdAgentDelegate() {
        return vdAgentDelegate;
    }

    public String ensureAgent(boolean republish) {
        return vdAgentDelegate.registerVdAgent(republish);
    }

    public java.util.List<WindowTask> listTasks() throws AmFailure {
        return session.listTasks();
    }

    /**
     * Translate a JSON rootsvc command into a legacy Session line.
     * Returns null when the command is unknown to this bridge.
     * Passes {@code (peerUid, peerUid)} into Session so {@code isAllowed} accepts any already
     * allowlisted JSON peer; launcher task protection inside Session still applies.
     */
    public String handleJsonCmd(String cmd, JSONObject args, int peerUid, Set<String> caps) {
        if (args == null) {
            args = new JSONObject();
        }
        int auth = peerUid;
        if (RootSvcProtocol.CMD_WM_LIST.equals(cmd)) {
            // Prefer structured list via listTasks(); handled in WmCommands.
            return session.handle("LIST", auth, auth);
        }
        if (RootSvcProtocol.CMD_WM_RESIZE.equals(cmd)) {
            return session.handle(rectCmd("RESIZE", args), auth, auth);
        }
        if (RootSvcProtocol.CMD_WM_MINIMIZE.equals(cmd)) {
            return session.handle("MINIMIZE " + args.optInt("taskId", -1), auth, auth);
        }
        if (RootSvcProtocol.CMD_WM_DISMISS.equals(cmd)) {
            return session.handle("DISMISS " + args.optInt("taskId", -1), auth, auth);
        }
        if (RootSvcProtocol.CMD_WM_MOVE_TO_BACK.equals(cmd)) {
            if (args.has("taskId")) {
                return session.handle("MOVE_TASK_TO_BACK " + args.optInt("taskId", -1), auth, auth);
            }
            return session.handle("MOVE_TASK_TO_BACK", auth, auth);
        }
        if (RootSvcProtocol.CMD_WM_SET_WINDOWING_MODE.equals(cmd)) {
            if (args.has("taskId")) {
                return session.handle(
                        "SET_WINDOWING_MODE " + args.optInt("taskId", -1) + " " + args.optInt("mode", 1),
                        auth,
                        auth);
            }
            return session.handle("SET_WINDOWING_MODE", auth, auth);
        }
        if (RootSvcProtocol.CMD_WM_RESTORE_FREEFORM.equals(cmd)) {
            return session.handle(rectCmd("RESTORE_FREEFORM", args), auth, auth);
        }
        if (RootSvcProtocol.CMD_WM_FORCE_STOP.equals(cmd)) {
            return session.handle("FORCE_STOP " + args.optString("packageName", ""), auth, auth);
        }
        if (RootSvcProtocol.CMD_VD_ENSURE_AGENT.equals(cmd)) {
            boolean republish = args.optBoolean("republish", false);
            return vdAgentDelegate.registerVdAgent(republish);
        }
        if (RootSvcProtocol.CMD_VD_LAUNCH.equals(cmd)) {
            int displayId = args.optInt("displayId", -1);
            String pkg = args.optString("packageName", "");
            String component = args.optString("component", "");
            if (component == null || component.length() == 0) {
                return session.handle("LAUNCH_ON_DISPLAY " + displayId + " " + pkg, auth, auth);
            }
            return session.handle(
                    "LAUNCH_ON_DISPLAY " + displayId + " " + pkg + " " + component, auth, auth);
        }
        if (RootSvcProtocol.CMD_VD_LAUNCH_SPLIT.equals(cmd)) {
            return session.handle(
                    "LAUNCH_SPLIT_ON_DISPLAYS "
                            + args.optInt("leftDisplayId", -1) + " "
                            + args.optString("leftPackage", "") + " "
                            + nullable(args.optString("leftComponent", "")) + " "
                            + args.optInt("rightDisplayId", -1) + " "
                            + args.optString("rightPackage", "") + " "
                            + nullable(args.optString("rightComponent", "")),
                    auth,
                    auth);
        }
        if (RootSvcProtocol.CMD_VD_MOVE_PACKAGE.equals(cmd)) {
            return session.handle(
                    "MOVE_PKG_TO_DISPLAY "
                            + args.optString("packageName", "") + " "
                            + args.optInt("displayId", -1),
                    auth,
                    auth);
        }
        if (RootSvcProtocol.CMD_VD_SEND_KEY.equals(cmd)) {
            return session.handle(
                    "SEND_KEY " + args.optInt("displayId", -1) + " " + args.optInt("keyCode", -1),
                    auth,
                    auth);
        }
        if (RootSvcProtocol.CMD_VD_FOCUS.equals(cmd)) {
            return session.handle("FOCUS_DISPLAY " + args.optInt("displayId", -1), auth, auth);
        }
        return null;
    }

    public static boolean legacyPeerAllowed(int peerUid, List<String> packages) {
        if (peerUid == 0) {
            return true;
        }
        if (packages == null || packages.isEmpty()) {
            return false;
        }
        for (String pkg : packages) {
            if (Allowlist.PKG_DCL.equals(pkg)) {
                return true;
            }
            if (Allowlist.isKnownPackage(pkg)) {
                Set<String> caps = Allowlist.capsForPackages(java.util.Collections.singleton(pkg));
                if (caps.contains(RootSvcProtocol.CMD_WM_LIST)
                        || caps.contains(RootSvcProtocol.CMD_VD_USE)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String rectCmd(String op, JSONObject args) {
        return op + " " + args.optInt("taskId", -1)
                + " " + args.optInt("left", Integer.MIN_VALUE)
                + " " + args.optInt("top", Integer.MIN_VALUE)
                + " " + args.optInt("right", Integer.MIN_VALUE)
                + " " + args.optInt("bottom", Integer.MIN_VALUE);
    }

    private static String nullable(String component) {
        if (component == null || component.length() == 0) {
            return "-";
        }
        return component;
    }
}
