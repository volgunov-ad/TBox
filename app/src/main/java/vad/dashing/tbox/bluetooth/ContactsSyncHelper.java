package vad.dashing.tbox.bluetooth;

import android.os.IBinder;
import android.os.Looper;
import dalvik.system.PathClassLoader;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;

/**
 * Shell {@code app_process} helper: start a stock Bluetooth phone-book download.
 *
 * A9: {@code wt.bluetooth} / {@code setAutoSyncPhoneBook(true)}.
 * A10: {@code com.adayo.service.BTService} / {@code startDownload(1)}.
 * The A10 command is never used when the A9 binder is present.
 *
 * Does not call {@code ActivityThread.systemMain()} — that path hung
 * {@code system_server} on the A10 probe.
 */
public final class ContactsSyncHelper {
    private static final String A9_SERVICE = "wt.bluetooth";
    private static final String A10_SERVICE = "com.adayo.service.BTService";
    private static final String A9_PACKAGE = "com.wt.wtbtservice";
    private static final String A10_PACKAGE = "com.adayo.bt";
    private static final String A9_STUB = "com.openos.bluetoothexp.entity.IBluetoothInterface$Stub";
    private static final String A10_STUB = "com.adayo.aidl.IBluetooth$Stub";
    private static final int A10_DOWNLOAD_CONTACTS = 1;
    private static final long WAIT_MS = 30_000L;
    private static final long POLL_MS = 500L;

    private ContactsSyncHelper() {}

    public static void main(String[] args) {
        int code = 1;
        try {
            if (Looper.myLooper() == null) {
                Looper.prepare();
            }
            IBinder a9 = service(A9_SERVICE);
            if (a9 != null) {
                code = runA9(a9) ? 0 : 1;
            } else {
                IBinder a10 = service(A10_SERVICE);
                if (a10 != null) {
                    code = runA10(a10) ? 0 : 1;
                } else {
                    fail("no-bt-service");
                }
            }
        } catch (Throwable error) {
            fail(error.getClass().getSimpleName() + ":" + String.valueOf(error.getMessage()));
            code = 1;
        }
        System.exit(code);
    }

    private static boolean runA9(IBinder binder) throws Exception {
        Object api = asInterface(A9_PACKAGE, A9_STUB, binder);
        if (!boolCall(api, "isHeadsetClientConnected")) {
            fail("a9-no-phone");
            return false;
        }
        int before = intCall(api, "getContactSize");
        Object accepted = invoke(api, "setAutoSyncPhoneBook", new Class<?>[] {boolean.class}, true);
        if (!(accepted instanceof Boolean) || !((Boolean) accepted)) {
            fail("a9-setAutoSyncPhoneBook");
            return false;
        }
        long deadline = System.currentTimeMillis() + WAIT_MS;
        boolean sawReload = false;
        int last = before;
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(POLL_MS);
            int size = intCall(api, "getContactSize");
            boolean downloaded = boolCall(api, "isPhoneBookDownloaded");
            int sync = intCall(api, "getPhoneContactSyncState");
            if (ContactsSyncLogic.a9SawReload(before, size, downloaded, sync)) {
                sawReload = true;
            }
            last = size;
            if (ContactsSyncLogic.a9Accept(sawReload, downloaded, sync)) {
                ok("a9", last);
                return true;
            }
        }
        fail("a9-timeout_size=" + last + "_reload=" + (sawReload ? 1 : 0));
        return false;
    }

    private static boolean runA10(IBinder binder) throws Exception {
        Object api = asInterface(A10_PACKAGE, A10_STUB, binder);
        int conn = intCall(api, "getConnState");
        if (!ContactsSyncLogic.a10PhoneConnected(conn)) {
            fail("a10-no-phone_conn=" + conn);
            return false;
        }
        int beforeState = intCall(api, "getDownloadState");
        int beforeTotal = intCall(api, "getContactListTotal");
        invoke(api, "startDownload", new Class<?>[] {int.class}, A10_DOWNLOAD_CONTACTS);
        long deadline = System.currentTimeMillis() + WAIT_MS;
        int lastState = beforeState;
        int lastTotal = beforeTotal;
        boolean sawChange = false;
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(POLL_MS);
            lastState = intCall(api, "getDownloadState");
            lastTotal = intCall(api, "getContactListTotal");
            if (ContactsSyncLogic.a10SawChange(beforeState, beforeTotal, lastState, lastTotal)) {
                sawChange = true;
            }
            if (ContactsSyncLogic.a10AcceptSaved(sawChange, lastState)) {
                ok("a10", lastTotal);
                return true;
            }
        }
        fail("a10-timeout_state=" + lastState + "_total=" + lastTotal);
        return false;
    }

    private static Object asInterface(String packageName, String stubClass, IBinder binder)
            throws Exception {
        String apk = packagePath(packageName);
        if (apk == null) {
            throw new IllegalStateException("no-apk:" + packageName);
        }
        PathClassLoader loader = new PathClassLoader(apk, ContactsSyncHelper.class.getClassLoader());
        Class<?> stub = Class.forName(stubClass, true, loader);
        Method asInterface = stub.getMethod("asInterface", IBinder.class);
        Object api = asInterface.invoke(null, binder);
        if (api == null) {
            throw new IllegalStateException("asInterface-null");
        }
        return api;
    }

    private static IBinder service(String name) throws Exception {
        Class<?> manager = Class.forName("android.os.ServiceManager");
        Method getService = manager.getMethod("getService", String.class);
        return (IBinder) getService.invoke(null, name);
    }

    private static String packagePath(String packageName) throws Exception {
        Process process = new ProcessBuilder("pm", "path", packageName).redirectErrorStream(true).start();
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
    }

    private static Object invoke(Object target, String name, Class<?>[] types, Object... args)
            throws Exception {
        Method method = target.getClass().getMethod(name, types);
        return method.invoke(target, args);
    }

    private static int intCall(Object target, String name) throws Exception {
        Object value = invoke(target, name, new Class<?>[0]);
        if (value instanceof Number) return ((Number) value).intValue();
        return -1;
    }

    private static boolean boolCall(Object target, String name) throws Exception {
        Object value = invoke(target, name, new Class<?>[0]);
        return value instanceof Boolean && (Boolean) value;
    }

    private static void ok(String hu, int count) {
        System.out.println("TBOX_CONTACTS_SYNC ok=1 hu=" + hu + " count=" + count);
    }

    private static void fail(String reason) {
        System.out.println("TBOX_CONTACTS_SYNC ok=0 reason=" + reason);
    }
}
