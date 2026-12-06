package vad.dashing.rootsvc.daemon;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import vad.dashing.dclwm.WindowTask;
import vad.dashing.rootsvc.client.RootSvcProtocol;

/**
 * Window-stack commands backed by DCL Session v16 ({@link DclwmSessionHost}).
 */
public final class WmCommands {
    public JSONObject handle(String id, String cmd, JSONObject args, int peerUid, Set<String> caps)
            throws Exception {
        long start = System.currentTimeMillis();
        if (caps == null) {
            caps = Collections.emptySet();
        }
        if (RootSvcProtocol.CMD_WM_FORCE_STOP.equals(cmd)
                && !caps.contains(RootSvcProtocol.CMD_WM_FORCE_STOP)) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_FORBIDDEN, "wm.force_stop");
        }
        if (RootSvcProtocol.CMD_WM_LIST.equals(cmd)) {
            List<WindowTask> tasks = DclwmSessionHost.get().listTasks();
            JSONObject o = ServiceMain.okJson(id, 0, System.currentTimeMillis() - start);
            JSONArray arr = new JSONArray();
            for (int i = 0; i < tasks.size(); i++) {
                WindowTask t = tasks.get(i);
                JSONObject row = new JSONObject();
                row.put("id", t.id);
                row.put("stack", t.stackId);
                row.put("pkg", t.packageName);
                row.put("activity", t.activity);
                row.put("mode", t.mode);
                row.put("left", t.left);
                row.put("top", t.top);
                row.put("right", t.right);
                row.put("bottom", t.bottom);
                row.put("stackLeft", t.stackLeft);
                row.put("stackTop", t.stackTop);
                row.put("stackRight", t.stackRight);
                row.put("stackBottom", t.stackBottom);
                row.put("visible", t.visible);
                row.put("displayId", t.displayId);
                arr.put(row);
            }
            o.put("tasks", arr);
            return o;
        }
        String reply = DclwmSessionHost.get().handleJsonCmd(cmd, args, peerUid, caps);
        if (reply == null) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_UNKNOWN_CMD, cmd);
        }
        return SessionJsonBridge.fromSessionReply(id, reply, start);
    }
}
