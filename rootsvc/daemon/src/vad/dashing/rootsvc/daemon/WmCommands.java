package vad.dashing.rootsvc.daemon;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

import vad.dashing.rootsvc.client.Allowlist;
import vad.dashing.rootsvc.client.RootSvcProtocol;
import vad.dashing.rootsvc.client.WmStackListParser;
import vad.dashing.rootsvc.client.WmStackListParser.Task;

/**
 * Window-stack commands absorbed from dclwm. Binder ({@link WmBinder}) first, {@code am} when
 * the hidden method is unreachable. Every mutating command re-reads the stacks and answers
 * {@code failed} when the platform did not apply it. Off-screen rect matches tools/dclwm Protocol.
 */
public final class WmCommands {
    private static final int OFF_LEFT = 2000;
    private static final int OFF_TOP = 2000;
    private static final int OFF_RIGHT = 2200;
    private static final int OFF_BOTTOM = 2200;
    private static final int MODE_FREEFORM = 5;
    private static final int MODE_MAX = 15;
    private static final int VERIFY_ATTEMPTS = 3;
    private static final long VERIFY_PAUSE_MS = 50L;
    private static final long AM_TIMEOUT_MS = 5_000L;

    /** Command failed on the platform side; message goes to {@code msg}. */
    private static final class WmFailure extends Exception {
        WmFailure(String message) {
            super(message);
        }
    }

    public JSONObject handle(String id, String cmd, JSONObject args) throws Exception {
        long start = System.currentTimeMillis();
        try {
            if (RootSvcProtocol.CMD_WM_LIST.equals(cmd)) {
                return list(id, start);
            }
            if (RootSvcProtocol.CMD_WM_RESIZE.equals(cmd)) {
                return resize(id, args, start);
            }
            if (RootSvcProtocol.CMD_WM_MINIMIZE.equals(cmd)) {
                return minimize(id, args, start);
            }
            if (RootSvcProtocol.CMD_WM_DISMISS.equals(cmd)) {
                return dismiss(id, args, start);
            }
            if (RootSvcProtocol.CMD_WM_MOVE_TO_BACK.equals(cmd)) {
                return moveToBack(id, args, start);
            }
            if (RootSvcProtocol.CMD_WM_SET_WINDOWING_MODE.equals(cmd)) {
                return setWindowingMode(id, args, start);
            }
            if (RootSvcProtocol.CMD_WM_RESTORE_FREEFORM.equals(cmd)) {
                return restoreFreeform(id, args, start);
            }
        } catch (WmFailure failure) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_FAILED, failure.getMessage());
        }
        return ServiceMain.errorJson(id, RootSvcProtocol.ERR_UNKNOWN_CMD, cmd);
    }

    private JSONObject list(String id, long start) throws Exception {
        List<Task> tasks = read();
        JSONObject o = done(id, start);
        JSONArray arr = new JSONArray();
        for (int i = 0; i < tasks.size(); i++) {
            Task t = tasks.get(i);
            JSONObject row = new JSONObject();
            row.put("id", t.id);
            row.put("stack", t.stackId);
            row.put("pkg", t.pkg);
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
            arr.put(row);
        }
        o.put("tasks", arr);
        return o;
    }

    private JSONObject resize(String id, JSONObject args, long start) throws Exception {
        int taskId = taskId(args);
        int[] rect = rect(args);
        if (taskId < 0 || rect == null) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_BAD_ARGS, taskId < 0 ? "taskId" : "bounds");
        }
        Task task = find(taskId);
        JSONObject rejected = reject(id, task);
        if (rejected != null) {
            return rejected;
        }
        applyBounds(task.stackId, taskId, rect);
        return verifyTaskBounds(id, taskId, rect, start);
    }

    private JSONObject minimize(String id, JSONObject args, long start) throws Exception {
        int taskId = taskId(args);
        if (taskId < 0) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_BAD_ARGS, "taskId");
        }
        Task task = find(taskId);
        JSONObject rejected = reject(id, task);
        if (rejected != null) {
            return rejected;
        }
        resizeStack(task.stackId, OFF_LEFT, OFF_TOP, OFF_RIGHT, OFF_BOTTOM);
        for (int i = 0; i < VERIFY_ATTEMPTS; i++) {
            Task after = find(taskId);
            if (after != null && after.stackBoundsEqual(OFF_LEFT, OFF_TOP, OFF_RIGHT, OFF_BOTTOM)) {
                return done(id, start);
            }
            pause(i);
        }
        return ServiceMain.errorJson(id, RootSvcProtocol.ERR_FAILED, "bounds");
    }

    private JSONObject dismiss(String id, JSONObject args, long start) throws Exception {
        int taskId = taskId(args);
        if (taskId < 0) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_BAD_ARGS, "taskId");
        }
        Task task = find(taskId);
        JSONObject rejected = reject(id, task);
        if (rejected != null) {
            return rejected;
        }
        try {
            WmBinder.removeStack(task.stackId);
        } catch (WmBinder.Unavailable unavailable) {
            am("stack", "remove", Integer.toString(task.stackId));
        }
        for (int i = 0; i < VERIFY_ATTEMPTS; i++) {
            if (find(taskId) == null) {
                return done(id, start);
            }
            pause(i);
        }
        return ServiceMain.errorJson(id, RootSvcProtocol.ERR_FAILED, "still_there");
    }

    private JSONObject moveToBack(String id, JSONObject args, long start) throws Exception {
        int taskId = taskId(args);
        if (taskId < 0) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_BAD_ARGS, "taskId");
        }
        Task task = find(taskId);
        JSONObject rejected = reject(id, task);
        if (rejected != null) {
            return rejected;
        }
        try {
            if (!WmBinder.moveTaskToBack(taskId)) {
                throw new WmFailure("moveTaskToBack");
            }
            return done(id, start);
        } catch (WmBinder.Unavailable noOemMethod) {
            // Stock API 28: same call as `am stack movetask <task> <stack> false`.
        }
        try {
            WmBinder.moveTaskToStack(taskId, task.stackId, false);
        } catch (WmBinder.Unavailable unavailable) {
            am("stack", "movetask", Integer.toString(taskId), Integer.toString(task.stackId), "false");
        }
        if (find(taskId) == null) {
            throw new WmFailure("not_found");
        }
        return done(id, start);
    }

    private JSONObject setWindowingMode(String id, JSONObject args, long start) throws Exception {
        int taskId = taskId(args);
        if (taskId < 0) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_BAD_ARGS, "taskId");
        }
        if (args == null || !args.has("mode")) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_BAD_ARGS, "mode");
        }
        int mode = args.optInt("mode", -1);
        if (mode < 0 || mode > MODE_MAX) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_BAD_ARGS, "mode");
        }
        boolean toTop = args.optBoolean("toTop", false);
        Task task = find(taskId);
        JSONObject rejected = reject(id, task);
        if (rejected != null) {
            return rejected;
        }
        applyMode(taskId, mode, toTop);
        Task after = waitForMode(taskId, mode);
        if (after == null) {
            throw new WmFailure("not_found");
        }
        JSONObject o = done(id, start);
        o.put("stack", after.stackId);
        o.put("mode", after.mode);
        return o;
    }

    private JSONObject restoreFreeform(String id, JSONObject args, long start) throws Exception {
        int taskId = taskId(args);
        int[] rect = rect(args);
        if (taskId < 0 || rect == null) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_BAD_ARGS, taskId < 0 ? "taskId" : "bounds");
        }
        Task task = find(taskId);
        JSONObject rejected = reject(id, task);
        if (rejected != null) {
            return rejected;
        }
        String freeform = WmStackListParser.modeName(MODE_FREEFORM);
        if (!freeform.equals(task.mode)) {
            applyMode(taskId, MODE_FREEFORM, args.optBoolean("toTop", false));
            task = waitForMode(taskId, MODE_FREEFORM);
            if (task == null) {
                throw new WmFailure("not_found");
            }
        }
        applyBounds(task.stackId, taskId, rect);
        return verifyTaskBounds(id, taskId, rect, start);
    }

    private void applyMode(int taskId, int mode, boolean toTop) throws Exception {
        try {
            if (!WmBinder.setTaskWindowingMode(taskId, mode, toTop)) {
                throw new WmFailure("setTaskWindowingMode");
            }
        } catch (WmBinder.Unavailable unavailable) {
            am("task", "set-windowing-mode", Integer.toString(taskId), Integer.toString(mode));
        }
    }

    /** Re-read until the task reports {@code mode} (the stack may change); last read otherwise. */
    private Task waitForMode(int taskId, int mode) throws Exception {
        String expected = WmStackListParser.modeName(mode);
        Task after = null;
        for (int i = 0; i < VERIFY_ATTEMPTS; i++) {
            after = find(taskId);
            if (after == null || expected.equals(after.mode)) {
                return after;
            }
            pause(i);
        }
        // 0 (undefined) inherits the display mode; ids above 5 have no API 28 name to compare.
        if (mode >= 1 && mode <= MODE_FREEFORM) {
            throw new WmFailure("mode " + after.mode);
        }
        return after;
    }

    private void applyBounds(int stackId, int taskId, int[] rect) throws Exception {
        resizeStack(stackId, rect[0], rect[1], rect[2], rect[3]);
        try {
            WmBinder.resizeTask(taskId, rect[0], rect[1], rect[2], rect[3]);
        } catch (WmBinder.Unavailable unavailable) {
            am("task", "resize", Integer.toString(taskId),
                    Integer.toString(rect[0]), Integer.toString(rect[1]),
                    Integer.toString(rect[2]), Integer.toString(rect[3]));
        }
    }

    private JSONObject verifyTaskBounds(String id, int taskId, int[] rect, long start) throws Exception {
        for (int i = 0; i < VERIFY_ATTEMPTS; i++) {
            Task after = find(taskId);
            if (after != null && after.taskBoundsEqual(rect[0], rect[1], rect[2], rect[3])) {
                return done(id, start);
            }
            pause(i);
        }
        return ServiceMain.errorJson(id, RootSvcProtocol.ERR_FAILED, "bounds");
    }

    private static void resizeStack(int stackId, int left, int top, int right, int bottom)
            throws Exception {
        try {
            WmBinder.resizeStack(stackId, left, top, right, bottom);
        } catch (WmBinder.Unavailable unavailable) {
            am("stack", "resize", Integer.toString(stackId),
                    Integer.toString(left), Integer.toString(top),
                    Integer.toString(right), Integer.toString(bottom));
        }
    }

    private static List<Task> read() throws Exception {
        try {
            return WmBinder.stacks();
        } catch (WmBinder.Unavailable unavailable) {
            return WmStackListParser.parse(am("stack", "list"));
        }
    }

    private static Task find(int taskId) throws Exception {
        return WmStackListParser.find(read(), taskId);
    }

    private static JSONObject reject(String id, Task task) throws Exception {
        if (task == null) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_FAILED, "not_found");
        }
        if (Allowlist.PKG_DCL.equals(task.pkg)) {
            return ServiceMain.errorJson(id, RootSvcProtocol.ERR_FORBIDDEN, "launcher");
        }
        return null;
    }

    /** {@code am} with the exit code checked; some subcommands print {@code Error:} and exit 0. */
    private static String am(String... args) throws Exception {
        String[] command = new String[args.length + 1];
        command[0] = "am";
        System.arraycopy(args, 0, command, 1, args.length);
        Shell.Result r = Shell.run(AM_TIMEOUT_MS, command);
        String out = r.stdout == null ? "" : r.stdout;
        String err = r.stderr == null ? "" : r.stderr.trim();
        if (r.exit != 0 || out.startsWith("Error") || err.startsWith("Error")
                || err.startsWith("Exception")) {
            throw new WmFailure("am " + args[0] + " " + args[1] + ": "
                    + firstLine(err.length() == 0 ? out : err));
        }
        return out;
    }

    private static String firstLine(String text) {
        String t = text == null ? "" : text.trim();
        int nl = t.indexOf('\n');
        return nl < 0 ? t : t.substring(0, nl);
    }

    /** -1 when {@code taskId} is missing, not a number, or negative. */
    private static int taskId(JSONObject args) {
        if (args == null || !args.has("taskId")) {
            return -1;
        }
        return args.optInt("taskId", -1);
    }

    /** {@code [l,t,r,b]}, or null when a field is missing, out of −100…4000, or the rect is empty. */
    private static int[] rect(JSONObject args) {
        if (args == null) {
            return null;
        }
        String[] keys = {"left", "top", "right", "bottom"};
        int[] out = new int[4];
        for (int i = 0; i < keys.length; i++) {
            if (!args.has(keys[i])) {
                return null;
            }
            int v = args.optInt(keys[i], Integer.MIN_VALUE);
            if (v < -100 || v > 4000) {
                return null;
            }
            out[i] = v;
        }
        if (out[0] >= out[2] || out[1] >= out[3]) {
            return null;
        }
        return out;
    }

    private static JSONObject done(String id, long start) throws Exception {
        return ServiceMain.okJson(id, 0, System.currentTimeMillis() - start);
    }

    private static void pause(int attempt) throws InterruptedException {
        if (attempt + 1 < VERIFY_ATTEMPTS) {
            Thread.sleep(VERIFY_PAUSE_MS);
        }
    }
}
