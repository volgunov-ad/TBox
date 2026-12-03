package vad.dashing.rootsvc.client;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses the Android 9 {@code am stack list} text (same rules as tools/dclwm StackListParser):
 * <pre>
 * Stack id=4 bounds=[344,37][1920,1000] displayId=0 userId=0
 *  configuration={... mWindowingMode=freeform ...}
 *   taskId=406: vad.dashing.tbox/vad.dashing.tbox.MainActivity bounds=[344,37][1920,1000] userId=0 visible=true
 * </pre>
 * {@code visible} is the stack visibility the platform prints on every task line.
 */
public final class WmStackListParser {
    private static final Pattern STACK = Pattern.compile(
            "Stack id=(\\d+) bounds=\\[(-?\\d+),(-?\\d+)\\]\\[(-?\\d+),(-?\\d+)\\]");
    private static final Pattern MODE = Pattern.compile("mWindowingMode=([A-Za-z0-9_-]+)");
    private static final Pattern TASK = Pattern.compile(
            "taskId=(\\d+): ([^/\\s]+)/(\\S+) bounds=\\[(-?\\d+),(-?\\d+)\\]\\[(-?\\d+),(-?\\d+)\\]"
                    + ".*?visible=(true|false)");

    private WmStackListParser() {
    }

    public static List<Task> parse(String text) {
        List<Task> out = new ArrayList<Task>();
        if (text == null || text.length() == 0) {
            return out;
        }
        int stackId = -1;
        int stackLeft = 0;
        int stackTop = 0;
        int stackRight = 0;
        int stackBottom = 0;
        String mode = "unknown";
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            Matcher stack = STACK.matcher(line);
            if (stack.find()) {
                stackId = Integer.parseInt(stack.group(1));
                stackLeft = Integer.parseInt(stack.group(2));
                stackTop = Integer.parseInt(stack.group(3));
                stackRight = Integer.parseInt(stack.group(4));
                stackBottom = Integer.parseInt(stack.group(5));
                mode = modeIn(line, "unknown");
                continue;
            }
            if (stackId < 0) {
                continue;
            }
            Matcher task = TASK.matcher(line);
            if (!task.find()) {
                mode = modeIn(line, mode);
                continue;
            }
            Task t = new Task();
            t.id = Integer.parseInt(task.group(1));
            t.stackId = stackId;
            t.pkg = task.group(2);
            t.activity = task.group(3);
            t.mode = mode;
            t.left = Integer.parseInt(task.group(4));
            t.top = Integer.parseInt(task.group(5));
            t.right = Integer.parseInt(task.group(6));
            t.bottom = Integer.parseInt(task.group(7));
            t.stackLeft = stackLeft;
            t.stackTop = stackTop;
            t.stackRight = stackRight;
            t.stackBottom = stackBottom;
            t.visible = "true".equals(task.group(8));
            out.add(t);
        }
        return out;
    }

    /** {@code mWindowingMode=...} from a stack configuration string, or {@code fallback}. */
    public static String modeIn(String text, String fallback) {
        if (text == null) {
            return fallback;
        }
        Matcher m = MODE.matcher(text);
        return m.find() ? m.group(1) : fallback;
    }

    /** {@code WindowConfiguration.windowingModeToString} names for API 28. */
    public static String modeName(int mode) {
        switch (mode) {
            case 0:
                return "undefined";
            case 1:
                return "fullscreen";
            case 2:
                return "pinned";
            case 3:
                return "split-screen-primary";
            case 4:
                return "split-screen-secondary";
            case 5:
                return "freeform";
            default:
                return Integer.toString(mode);
        }
    }

    public static Task find(List<Task> tasks, int taskId) {
        for (int i = 0; i < tasks.size(); i++) {
            if (tasks.get(i).id == taskId) {
                return tasks.get(i);
            }
        }
        return null;
    }

    public static final class Task {
        public int id;
        public int stackId;
        public String pkg;
        public String activity;
        public String mode;
        public int left;
        public int top;
        public int right;
        public int bottom;
        public int stackLeft;
        public int stackTop;
        public int stackRight;
        public int stackBottom;
        public boolean visible;

        public boolean taskBoundsEqual(int l, int t, int r, int b) {
            return left == l && top == t && right == r && bottom == b;
        }

        public boolean stackBoundsEqual(int l, int t, int r, int b) {
            return stackLeft == l && stackTop == t && stackRight == r && stackBottom == b;
        }
    }
}
