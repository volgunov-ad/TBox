package vad.dashing.rootsvc.daemon;

import org.json.JSONObject;

import java.util.Collections;
import java.util.Set;

import vad.dashing.rootsvc.client.RootSvcProtocol;

/** Virtual-display JSON commands ({@code vd.*}) via Session / VdAgent supervisor. */
public final class VdCommands {
    public JSONObject handle(String id, String cmd, JSONObject args, int peerUid, Set<String> caps)
            throws Exception {
        long start = System.currentTimeMillis();
        if (caps == null) {
            caps = Collections.emptySet();
        }
        if (RootSvcProtocol.CMD_VD_ADMIN.equals(cmd)
                && !caps.contains(RootSvcProtocol.CMD_VD_ADMIN)) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_FORBIDDEN, "vd.admin");
        }
        if (needsInput(cmd) && !caps.contains(RootSvcProtocol.CMD_VD_INPUT)
                && !caps.contains(RootSvcProtocol.CMD_VD_USE)) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_FORBIDDEN, cmd);
        }
        if (needsLaunch(cmd) && !caps.contains(RootSvcProtocol.CMD_VD_LAUNCH)
                && !caps.contains(RootSvcProtocol.CMD_VD_USE)) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_FORBIDDEN, cmd);
        }
        if (RootSvcProtocol.CMD_VD_ENSURE_AGENT.equals(cmd)
                && !caps.contains(RootSvcProtocol.CMD_VD_ENSURE_AGENT)
                && !caps.contains(RootSvcProtocol.CMD_VD_USE)) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_FORBIDDEN, cmd);
        }
        String reply = DclwmSessionHost.get().handleJsonCmd(cmd, args, peerUid, caps);
        if (reply == null) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_UNKNOWN_CMD, cmd);
        }
        return SessionJsonBridge.fromSessionReply(id, reply, start);
    }

    private static boolean needsInput(String cmd) {
        return RootSvcProtocol.CMD_VD_SEND_KEY.equals(cmd)
                || RootSvcProtocol.CMD_VD_FOCUS.equals(cmd);
    }

    private static boolean needsLaunch(String cmd) {
        return RootSvcProtocol.CMD_VD_LAUNCH.equals(cmd)
                || RootSvcProtocol.CMD_VD_LAUNCH_SPLIT.equals(cmd)
                || RootSvcProtocol.CMD_VD_MOVE_PACKAGE.equals(cmd);
    }
}
