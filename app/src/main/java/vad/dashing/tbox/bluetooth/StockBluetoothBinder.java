package vad.dashing.tbox.bluetooth;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.IBinder;
import dalvik.system.PathClassLoader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Hidden {@code ServiceManager} access to the stock Bluetooth binders.
 * A9: {@code wt.bluetooth} / {@code com.wt.wtbtservice}.
 * A10: {@code com.adayo.service.BTService} / {@code com.adayo.bt}.
 * AIDL classes are loaded with {@link PathClassLoader}. Does not call
 * {@code ActivityThread.systemMain()}.
 */
public final class StockBluetoothBinder {
    public static final String A9_SERVICE = "wt.bluetooth";
    public static final String A9_PACKAGE = "com.wt.wtbtservice";
    public static final String A9_STUB = "com.openos.bluetoothexp.entity.IBluetoothInterface$Stub";
    public static final String A10_SERVICE = "com.adayo.service.BTService";
    public static final String A10_PACKAGE = "com.adayo.bt";
    public static final String A10_STUB = "com.adayo.aidl.IBluetooth$Stub";

    private static String cachedA9ApkPath;
    private static Method cachedA9AsInterface;
    private static String cachedA10ApkPath;
    private static Method cachedA10AsInterface;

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

    /** The stub class is kept between calls: loading the stock APK costs about 60 ms on the head unit. */
    private static synchronized Method a9AsInterfaceMethod(String apkPath) throws Exception {
        if (cachedA9AsInterface == null || !apkPath.equals(cachedA9ApkPath)) {
            cachedA9AsInterface = asInterfaceMethod(apkPath, A9_STUB);
            cachedA9ApkPath = apkPath;
        }
        return cachedA9AsInterface;
    }

    private static synchronized Method a10AsInterfaceMethod(String apkPath) throws Exception {
        if (cachedA10AsInterface == null || !apkPath.equals(cachedA10ApkPath)) {
            cachedA10AsInterface = asInterfaceMethod(apkPath, A10_STUB);
            cachedA10ApkPath = apkPath;
        }
        return cachedA10AsInterface;
    }

    private static Method asInterfaceMethod(String apkPath, String stubClass) throws Exception {
        PathClassLoader loader =
                new PathClassLoader(apkPath, StockBluetoothBinder.class.getClassLoader());
        Class<?> stub = Class.forName(stubClass, true, loader);
        return stub.getMethod("asInterface", IBinder.class);
    }

    public static Object a9Api(Context context) throws Exception {
        return api(context, A9_SERVICE, A9_PACKAGE, true);
    }

    public static Object a10Api(Context context) throws Exception {
        return api(context, A10_SERVICE, A10_PACKAGE, false);
    }

    private static Object api(Context context, String service, String packageName, boolean a9)
            throws Exception {
        IBinder binder = service(service);
        if (binder == null) {
            throw new IllegalStateException("no-service");
        }
        String apk = packageApk(context, packageName);
        if (apk == null) {
            throw new IllegalStateException("no-apk");
        }
        Method asInterface = a9 ? a9AsInterfaceMethod(apk) : a10AsInterfaceMethod(apk);
        Object api = asInterface.invoke(null, binder);
        if (api == null) {
            throw new IllegalStateException("asInterface-null");
        }
        return api;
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

    public static int intCall(Object target, String name, int index) throws Exception {
        Object value = invoke(target, name, new Class<?>[] {int.class}, index);
        if (value instanceof Number) return ((Number) value).intValue();
        return -1;
    }

    public static String stringCall(Object target, String name, int index) throws Exception {
        Object value = invoke(target, name, new Class<?>[] {int.class}, index);
        return value == null ? "" : String.valueOf(value);
    }

    public static String stringCall(Object target, String name, int index, int card) throws Exception {
        Object value = invoke(target, name, new Class<?>[] {int.class, int.class}, index, card);
        return value == null ? "" : String.valueOf(value);
    }

    public static boolean hasMethod(Object target, String name, Class<?>... types) {
        if (target == null) return false;
        try {
            target.getClass().getMethod(name, types);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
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
