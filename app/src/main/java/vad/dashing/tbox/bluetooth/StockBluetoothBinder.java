package vad.dashing.tbox.bluetooth;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.IBinder;
import dalvik.system.PathClassLoader;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Hidden {@code ServiceManager} access to the stock A9 {@code wt.bluetooth} binder.
 * The AIDL class lives in {@code com.wt.wtbtservice} and is loaded with
 * {@link PathClassLoader}. Does not call {@code ActivityThread.systemMain()}.
 */
public final class StockBluetoothBinder {
    public static final String A9_SERVICE = "wt.bluetooth";
    public static final String A9_PACKAGE = "com.wt.wtbtservice";
    public static final String A9_STUB = "com.openos.bluetoothexp.entity.IBluetoothInterface$Stub";

    private StockBluetoothBinder() {}

    public static IBinder service(String name) {
        try {
            Class<?> manager = Class.forName("android.os.ServiceManager");
            Method getService = manager.getMethod("getService", String.class);
            Object binder = getService.invoke(null, name);
            return binder instanceof IBinder ? (IBinder) binder : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static String packageApk(Context context, String packageName) {
        if (context == null || packageName == null) return null;
        try {
            ApplicationInfo info = context.getPackageManager().getApplicationInfo(packageName, 0);
            String dir = info.sourceDir;
            return dir == null || dir.isEmpty() ? null : dir;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Shell helper fallback: {@code pm path} when no app {@link Context} exists. */
    public static String packageApkFromPm(String packageName) {
        Process process = null;
        try {
            process = new ProcessBuilder("pm", "path", packageName).redirectErrorStream(true).start();
            BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
            String line;
            String path = null;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.startsWith("package:")) {
                    path = line.substring("package:".length()).trim();
                    break;
                }
            }
            process.waitFor();
            return path;
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (process != null) process.destroy();
        }
    }

    public static Object asInterface(String apkPath, String stubClass, IBinder binder) throws Exception {
        if (apkPath == null || apkPath.isEmpty()) {
            throw new IllegalStateException("no-apk");
        }
        PathClassLoader loader = new PathClassLoader(apkPath, StockBluetoothBinder.class.getClassLoader());
        Class<?> stub = Class.forName(stubClass, true, loader);
        Method asInterface = stub.getMethod("asInterface", IBinder.class);
        Object api = asInterface.invoke(null, binder);
        if (api == null) {
            throw new IllegalStateException("asInterface-null");
        }
        return api;
    }

    public static Object a9Api(Context context) throws Exception {
        IBinder binder = service(A9_SERVICE);
        if (binder == null) {
            throw new IllegalStateException("no-service");
        }
        String apk = packageApk(context, A9_PACKAGE);
        if (apk == null) {
            apk = packageApkFromPm(A9_PACKAGE);
        }
        return asInterface(apk, A9_STUB, binder);
    }

    public static Object invoke(Object target, String name, Class<?>[] types, Object... args)
            throws Exception {
        Method method = target.getClass().getMethod(name, types);
        return method.invoke(target, args);
    }

    public static int intCall(Object target, String name) throws Exception {
        Object value = invoke(target, name, new Class<?>[0]);
        if (value instanceof Number) return ((Number) value).intValue();
        return -1;
    }

    public static boolean boolCall(Object target, String name) throws Exception {
        Object value = invoke(target, name, new Class<?>[0]);
        return value instanceof Boolean && (Boolean) value;
    }

    public static String stringField(Object target, String name) {
        Object value = field(target, name);
        return value == null ? "" : String.valueOf(value);
    }

    public static int intField(Object target, String name) {
        Object value = field(target, name);
        if (value instanceof Number) return ((Number) value).intValue();
        return 0;
    }

    public static long longField(Object target, String name) {
        Object value = field(target, name);
        if (value instanceof Number) return ((Number) value).longValue();
        return 0L;
    }

    private static Object field(Object target, String name) {
        if (target == null) return null;
        try {
            Field field = target.getClass().getField(name);
            return field.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
