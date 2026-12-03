package vad.dashing.rootsvc.daemon;

import android.graphics.Rect;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import vad.dashing.rootsvc.client.WmStackListParser;

/**
 * Hidden {@code IActivityManager} calls (API 28) by reflection, so window commands do not fork
 * {@code am}. Signatures follow {@code ActivityManagerShellCommand} on Android 9.
 *
 * <p>{@link Unavailable} means the method could not be reached and the caller may run the
 * same action through {@code am}. Any other exception is the platform's own answer and must
 * not be retried through {@code am}.
 */
final class WmBinder {
    /** {@code ActivityManager.RESIZE_MODE_SYSTEM_SCREEN_ROTATION}, as {@code am task resize}. */
    private static final int RESIZE_MODE_PRESERVE_WINDOW = 1;

    static final class Unavailable extends Exception {
        Unavailable(String message) {
            super(message);
        }
    }

    private static final Object LOCK = new Object();
    private static Object service;
    private static boolean resolved;

    private WmBinder() {
    }

    static List<WmStackListParser.Task> stacks() throws Exception {
        Object infos = call("getAllStackInfos");
        if (!(infos instanceof List)) {
            throw new Unavailable("getAllStackInfos");
        }
        List<?> list = (List<?>) infos;
        List<WmStackListParser.Task> out = new ArrayList<WmStackListParser.Task>();
        try {
            for (int i = 0; i < list.size(); i++) {
                addStack(list.get(i), out);
            }
        } catch (ReflectiveOperationException shape) {
            throw new Unavailable("StackInfo " + shape.getMessage());
        }
        return out;
    }

    static void resizeStack(int stackId, int left, int top, int right, int bottom) throws Exception {
        call("resizeStack", stackId, new Rect(left, top, right, bottom), false, false, false, -1);
    }

    static void resizeTask(int taskId, int left, int top, int right, int bottom) throws Exception {
        call("resizeTask", taskId, new Rect(left, top, right, bottom), RESIZE_MODE_PRESERVE_WINDOW);
    }

    static boolean setTaskWindowingMode(int taskId, int mode, boolean toTop) throws Exception {
        Object r = call("setTaskWindowingMode", taskId, mode, toTop);
        return !(r instanceof Boolean) || (Boolean) r;
    }

    /** OEM builds only; stock API 28 has no task-id variant. */
    static boolean moveTaskToBack(int taskId) throws Exception {
        Object r = call("moveTaskToBack", taskId);
        return !(r instanceof Boolean) || (Boolean) r;
    }

    static void moveTaskToStack(int taskId, int stackId, boolean toTop) throws Exception {
        call("moveTaskToStack", taskId, stackId, toTop);
    }

    static void removeStack(int stackId) throws Exception {
        call("removeStack", stackId);
    }

    private static void addStack(Object info, List<WmStackListParser.Task> out)
            throws ReflectiveOperationException {
        Class<?> c = info.getClass();
        int stackId = c.getField("stackId").getInt(info);
        Rect stackBounds = (Rect) c.getField("bounds").get(info);
        int[] taskIds = (int[]) c.getField("taskIds").get(info);
        String[] taskNames = (String[]) c.getField("taskNames").get(info);
        Object taskBounds = c.getField("taskBounds").get(info);
        boolean visible = c.getField("visible").getBoolean(info);
        String mode = "unknown";
        Field configuration = optionalField(c, "configuration");
        if (configuration != null) {
            Object conf = configuration.get(info);
            mode = WmStackListParser.modeIn(conf == null ? null : conf.toString(), mode);
        }
        if (taskIds == null) {
            return;
        }
        for (int i = 0; i < taskIds.length; i++) {
            WmStackListParser.Task t = new WmStackListParser.Task();
            t.id = taskIds[i];
            t.stackId = stackId;
            String name = taskNames != null && i < taskNames.length ? taskNames[i] : null;
            int slash = name == null ? -1 : name.indexOf('/');
            t.pkg = slash > 0 ? name.substring(0, slash) : (name == null ? "unknown" : name);
            t.activity = slash > 0 ? name.substring(slash + 1) : "";
            t.mode = mode;
            Rect tb = taskBounds != null && i < Array.getLength(taskBounds)
                    ? (Rect) Array.get(taskBounds, i)
                    : null;
            if (tb == null) {
                tb = stackBounds;
            }
            if (tb != null) {
                t.left = tb.left;
                t.top = tb.top;
                t.right = tb.right;
                t.bottom = tb.bottom;
            }
            if (stackBounds != null) {
                t.stackLeft = stackBounds.left;
                t.stackTop = stackBounds.top;
                t.stackRight = stackBounds.right;
                t.stackBottom = stackBounds.bottom;
            }
            t.visible = visible;
            out.add(t);
        }
    }

    private static Field optionalField(Class<?> c, String name) {
        try {
            return c.getField(name);
        } catch (NoSuchFieldException missing) {
            return null;
        }
    }

    private static Object call(String name, Object... args) throws Exception {
        Object target = service();
        Method m = find(target.getClass(), name, args.length);
        if (m == null) {
            throw new Unavailable(name);
        }
        try {
            return m.invoke(target, args);
        } catch (IllegalAccessException access) {
            throw new Unavailable(name + " " + access.getMessage());
        } catch (IllegalArgumentException shape) {
            throw new Unavailable(name + " " + shape.getMessage());
        } catch (InvocationTargetException platform) {
            Throwable cause = platform.getCause();
            if (cause instanceof Exception) {
                throw (Exception) cause;
            }
            throw new RuntimeException(cause);
        }
    }

    private static Method find(Class<?> c, String name, int argc) {
        Method[] methods = c.getMethods();
        for (int i = 0; i < methods.length; i++) {
            if (methods[i].getName().equals(name) && methods[i].getParameterTypes().length == argc) {
                return methods[i];
            }
        }
        return null;
    }

    private static Object service() throws Unavailable {
        synchronized (LOCK) {
            if (!resolved) {
                resolved = true;
                service = lookup("android.app.ActivityManager");
            }
            if (service == null) {
                throw new Unavailable("IActivityManager");
            }
            return service;
        }
    }

    private static Object lookup(String className) {
        try {
            return Class.forName(className).getMethod("getService").invoke(null);
        } catch (Throwable missing) {
            ServiceLog.warn("wm binder " + className + " " + missing);
            return null;
        }
    }
}
