package vad.dashing.rootsvc.daemon;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import vad.dashing.dclwm.Protocol;
import vad.dashing.rootsvc.client.RootSvcProtocol;

/** Maps Session text replies ({@code OK}/{@code ERR…}) onto rootsvc JSON outcomes. */
public final class SessionJsonBridge {
    private static final Pattern TASK_LINE = Pattern.compile(
            "^task id=(\\d+) stack=(\\d+) pkg=(\\S+) activity=(\\S+) mode=(\\S+) "
                    + "bounds=([-0-9]+),([-0-9]+),([-0-9]+),([-0-9]+) "
                    + "visible=([01]) display=(\\d+)$");

    private SessionJsonBridge() {
    }

    public static JSONObject fromSessionReply(String id, String reply, long startMs) throws Exception {
        if (reply == null) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_FAILED, "null_reply");
        }
        String trimmed = reply.trim();
        if (trimmed.startsWith("OK")) {
            JSONObject o = ServiceMain.okJson(id, 0, System.currentTimeMillis() - startMs);
            if (reply.startsWith("OK\n") && reply.contains("task id=")) {
                o.put("tasks", parseListTasks(reply));
            } else if (trimmed.length() > 2) {
                String rest = trimmed.substring(2).trim();
                if (rest.length() > 0) {
                    o.put("detail", rest);
                }
            }
            return o;
        }
        if (trimmed.startsWith("ERR forbidden")) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_FORBIDDEN, msg(trimmed));
        }
        if (trimmed.startsWith("ERR bad_args") || trimmed.startsWith("ERR unknown")) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_BAD_ARGS, msg(trimmed));
        }
        if (trimmed.startsWith("ERR not_found") || trimmed.contains(" not_found")) {
            return ServiceMain.errorJson(id, "not_found", msg(trimmed));
        }
        return ServiceMain.errorJson(id, RootSvcProtocol.ERR_FAILED, msg(trimmed));
    }

    public static JSONArray parseListTasks(String reply) throws JSONException {
        JSONArray arr = new JSONArray();
        String[] lines = reply.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            Matcher m = TASK_LINE.matcher(line);
            if (!m.matches()) {
                continue;
            }
            JSONObject row = new JSONObject();
            row.put("id", Integer.parseInt(m.group(1)));
            row.put("stack", Integer.parseInt(m.group(2)));
            row.put("pkg", m.group(3));
            row.put("activity", m.group(4));
            row.put("mode", m.group(5));
            row.put("left", Integer.parseInt(m.group(6)));
            row.put("top", Integer.parseInt(m.group(7)));
            row.put("right", Integer.parseInt(m.group(8)));
            row.put("bottom", Integer.parseInt(m.group(9)));
            row.put("visible", "1".equals(m.group(10)));
            row.put("displayId", Integer.parseInt(m.group(11)));
            // Keep stack bounds fields for clients that already expect them (same as task when unknown).
            row.put("stackLeft", row.getInt("left"));
            row.put("stackTop", row.getInt("top"));
            row.put("stackRight", row.getInt("right"));
            row.put("stackBottom", row.getInt("bottom"));
            arr.put(row);
        }
        return arr;
    }

    private static String msg(String trimmed) {
        if (trimmed.startsWith("ERR ")) {
            String rest = trimmed.substring(4).trim();
            return rest.length() == 0 ? "failed" : rest;
        }
        return trimmed;
    }

    public static JSONObject helloExtras() throws JSONException {
        JSONObject o = new JSONObject();
        o.put(RootSvcProtocol.HELLO_DCLWM_PROTOCOL_VERSION, Protocol.VERSION);
        o.put(RootSvcProtocol.HELLO_VD_BINDER_VERSION, Protocol.VERSION);
        o.put(RootSvcProtocol.HELLO_VD_MULTI_CLIENT, true);
        return o;
    }
}
