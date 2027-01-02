package vad.dashing.dclinstall;

import android.app.WallpaperManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** What is already in place for DCL, read from the head unit without root. */
final class DclStatus {
    private static final String TAG = "DclStatus";

    final String title;
    final boolean done;
    /** True when this row could not be read. It is not shown as a failure. */
    final boolean unknown;
    /** Optional rows are choices. A missing one is not a failure. */
    final boolean optional;
    final String detail;

    private DclStatus(String title, boolean done, boolean unknown, boolean optional, String detail) {
        this.title = title;
        this.done = done;
        this.unknown = unknown;
        this.optional = optional;
        this.detail = detail;
    }

    private static String logged;

    static List<DclStatus> collect(Context context) {
        PackageManager packages = context.getPackageManager();
        List<DclStatus> rows = new ArrayList<DclStatus>();
        String version = DclPackages.dclVersion(packages);
        boolean installed = version != null;
        boolean nativeUnlock = InstallPlan.hasNativeUnlock(version);
        rows.add(row("Лаунчер DCL установлен", installed, false, installed ? version : "файл ещё не выбран или не поставлен"));
        if (nativeUnlock) {
            rows.add(row("Лаунчер сам подключает флешки", true, false, ""));
        }
        rows.add(row("Кнопка HOME открывает DCL", isHome(packages), false, ""));
        rows.add(row("Геолокация", permission(packages, "android.permission.ACCESS_FINE_LOCATION")
                && permission(packages, "android.permission.ACCESS_COARSE_LOCATION"), false, ""));
        rows.add(row("Память", permission(packages, "android.permission.READ_EXTERNAL_STORAGE")
                && permission(packages, "android.permission.WRITE_EXTERNAL_STORAGE"), false, ""));
        addRequestedPermissionRows(rows, packages);
        rows.add(state("Поверх других окон", appOp("SYSTEM_ALERT_WINDOW")));
        rows.add(state("Изменение настроек", appOp("WRITE_SETTINGS")));
        rows.add(state("Установка пакетов", appOp("REQUEST_INSTALL_PACKAGES")));
        rows.add(row("Системные настройки", permission(packages, "android.permission.WRITE_SECURE_SETTINGS"), false, ""));
        rows.add(row("Управление окнами", permission(packages, "android.permission.MANAGE_ACTIVITY_STACKS"), false, ""));
        rows.add(row("Встраивание окон", permission(packages, "android.permission.ACTIVITY_EMBEDDING"), false, ""));
        rows.add(row("Чтение журнала", permission(packages, "android.permission.READ_LOGS"), false, ""));
        rows.add(row("Свободные окна", "1".equals(global(context, "enable_freeform_support")), false, ""));
        rows.add(row("Полный экран", "immersive.full=*".equals(global(context, "policy_control")), false, ""));
        boolean bootPending = installed && bootFixPending();
        rows.add(afterBoot("Доступ к уведомлениям",
                secureContains(context, "enabled_notification_listeners", InstallPlan.DCL_NOTIFICATION), bootPending));
        rows.add(afterBoot("Служба специальных возможностей", accessibility(context), bootPending));
        rows.add(wallpaperRow(context));
        rows.add(rootsvcRow(packages));
        rows.add(usbLeftoverRow(packages, nativeUnlock));
        rows.add(row("Штатный лаунчер скрыт", hidden(packages, InstallPlan.LAUNCHER), false, ""));
        rows.add(row("Обработчик USB скрыт", hidden(packages, InstallPlan.USB_HANDLER), false, ""));
        rows.add(row("System UI скрыт", hidden(packages, InstallPlan.SYSTEMUI), true, ""));
        rows.add(row("IoT Tube скрыт", hidden(packages, InstallPlan.IOTTUBE), true, ""));
        rows.add(row("Голосовой помощник скрыт", hidden(packages, InstallPlan.VOICE), true, ""));
        rows.add(row("Клиент голоса скрыт", hidden(packages, InstallPlan.SPEECH_CLIENT), true, ""));
        rows.add(row("Электронное руководство скрыто", hidden(packages, InstallPlan.MANUAL), true, ""));
        rows.add(row("Штатный Bluetooth-телефон скрыт", hidden(packages, InstallPlan.DIALER), true, ""));
        logIfChanged(rows);
        return rows;
    }

    private static void logIfChanged(List<DclStatus> rows) {
        StringBuilder key = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            DclStatus item = rows.get(i);
            key.append(item.title).append(item.done).append(item.unknown).append(item.detail).append('\n');
        }
        String text = key.toString();
        if (text.equals(logged)) return;
        logged = text;
        for (int i = 0; i < rows.size(); i++) {
            DclStatus item = rows.get(i);
            Log.i(TAG, (item.unknown ? "unknown " : item.done ? "ok " : "no ") + item.title);
        }
    }

    private static DclStatus rootsvcRow(PackageManager packages) {
        PackageInfo info = packageInfo(packages, InstallPlan.ROOTSVC);
        if (info == null) {
            return row("Root-служба", false, false, "не установлена; ставится вместе с DCL");
        }
        String detail = info.versionName == null ? InstallPlan.ROOTSVC : info.versionName;
        return row("Root-служба", true, false, detail);
    }

    /** Leftover UsbMount is optional noise; install/setup uninstalls it. */
    private static DclStatus usbLeftoverRow(PackageManager packages, boolean nativeUnlock) {
        boolean present = packageInfo(packages, InstallPlan.USB_MOUNT) != null;
        if (!present) {
            return row("Старая программа флешек", true, true,
                    nativeUnlock ? "не нужна" : "удалена");
        }
        return row("Старая программа флешек", false, true,
                "ещё установлена; кнопка «Удалить программу флешек» внизу");
    }

    private static PackageInfo packageInfo(PackageManager packages, String name) {
        try {
            return packages.getPackageInfo(name, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private static DclStatus row(String title, boolean done, boolean optional, String detail) {
        return new DclStatus(title, done, false, optional, detail);
    }

    private static DclStatus state(String title, Boolean done) {
        if (done == null) {
            return new DclStatus(title, false, true, false, "не удалось проверить");
        }
        return row(title, done.booleanValue(), false, "");
    }

    private static boolean isHome(PackageManager packages) {
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        ResolveInfo resolved = packages.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        return resolved != null
                && resolved.activityInfo != null
                && InstallPlan.DCL_PACKAGE.equals(resolved.activityInfo.packageName);
    }

    private static boolean permission(PackageManager packages, String name) {
        return packages.checkPermission(name, InstallPlan.DCL_PACKAGE) == PackageManager.PERMISSION_GRANTED;
    }

    /** Phone and Bluetooth rows only when this launcher APK asked for them. */
    private static void addRequestedPermissionRows(List<DclStatus> rows, PackageManager packages) {
        boolean call = requests(packages, InstallPlan.PERM_CALL_PHONE);
        boolean answer = requests(packages, InstallPlan.PERM_ANSWER_CALLS);
        if (call || answer) {
            boolean granted = (!call || permission(packages, InstallPlan.PERM_CALL_PHONE))
                    && (!answer || permission(packages, InstallPlan.PERM_ANSWER_CALLS));
            rows.add(row("Звонки", granted, false, ""));
        }
        if (requests(packages, InstallPlan.PERM_BLUETOOTH_CONNECT)
                && defined(packages, InstallPlan.PERM_BLUETOOTH_CONNECT)) {
            rows.add(row("Bluetooth", permission(packages, InstallPlan.PERM_BLUETOOTH_CONNECT), false, ""));
        }
    }

    private static boolean requests(PackageManager packages, String name) {
        try {
            PackageInfo info = packages.getPackageInfo(InstallPlan.DCL_PACKAGE, PackageManager.GET_PERMISSIONS);
            if (info.requestedPermissions == null) return false;
            for (int i = 0; i < info.requestedPermissions.length; i++) {
                if (name.equals(info.requestedPermissions[i])) return true;
            }
            return false;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static boolean defined(PackageManager packages, String name) {
        try {
            return packages.getPermissionInfo(name, 0) != null;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static final String OP_READ = "android.permission.GET_APP_OPS_STATS";

    /** Lets this app read DCL's overlay and settings switches. One root grant, then it sticks. */
    static boolean grantSelfAppOps(Context context) {
        if (context.getPackageManager().checkPermission(OP_READ, context.getPackageName())
                == PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        long waitLock = System.currentTimeMillis() + 20_000L;
        boolean acquired = false;
        while (System.currentTimeMillis() < waitLock) {
            if (RootRun.tryAcquire(RootRun.OWNER_APPOPS, SystemClock.elapsedRealtime(),
                    BootReceiver.currentBootId(context))) {
                acquired = true;
                break;
            }
            try {
                Thread.sleep(300);
            } catch (InterruptedException interrupted) {
                return false;
            }
        }
        if (!acquired) {
            Log.i(TAG, "appops grant skipped, root busy");
            return false;
        }
        String script = InstallPlan.appOpsGrantScript(context.getPackageName());
        try {
            new File("/sdcard/dcl_appops_grant.txt").delete();
            RootExec.armShort(context, script, MbDaemon.APPOPS_BODY, 15_000L);
            long deadline = System.currentTimeMillis() + 15000L;
            File result = new File("/sdcard/dcl_appops_grant.txt");
            while (System.currentTimeMillis() < deadline && !result.isFile()) {
                Thread.sleep(300);
            }
            boolean done = result.isFile();
            Log.i(TAG, "appops grant " + (done ? "done" : "timeout"));
            if (!done && new File(MbDaemon.APPOPS_BODY).isFile()) {
                new File(MbDaemon.APPOPS_BODY).delete();
                RootRun.release();
                Log.i(TAG, "appops grant released, script never finished");
            }
        } catch (Exception e) {
            RootRun.release();
            Log.i(TAG, "appops grant " + e);
        }
        return true;
    }

    private static Boolean appOp(String name) {
        String text = command("appops", "get", "--user", "0", InstallPlan.DCL_PACKAGE, name);
        if (text.contains("Security") || text.length() == 0) return null;
        if (text.contains("allow")) return Boolean.TRUE;
        return Boolean.FALSE;
    }

    private static String command(String... args) {
        try {
            final Process process = new ProcessBuilder(args).redirectErrorStream(true).start();
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            Thread reader = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        InputStream in = process.getInputStream();
                        byte[] buf = new byte[256];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    } catch (Exception ignored) {
                    }
                }
            }, "dcl-cmd");
            reader.setDaemon(true);
            reader.start();
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroy();
                return "";
            }
            reader.join(1000);
            return new String(out.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean accessibility(Context context) {
        int enabled = Settings.Secure.getInt(context.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0);
        return enabled == 1 && secureContains(
                context, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, InstallPlan.DCL_ACCESSIBILITY);
    }

    private static boolean secureContains(Context context, String key, String component) {
        String value = Settings.Secure.getString(context.getContentResolver(), key);
        return value != null && value.contains(component);
    }

    private static String global(Context context, String key) {
        String value = Settings.Global.getString(context.getContentResolver(), key);
        return value == null ? "" : value.trim();
    }

    private static final String WALLPAPER_TITLE = "Обои для быстрой загрузки";
    private static final long BOOT_FIX_WINDOW_MS = 3 * 60 * 1000L;

    /** Boot drops these two grants; BootReceiver writes them back about 20 s after unlock. */
    private static DclStatus afterBoot(String title, boolean done, boolean pending) {
        if (done || !pending) return row(title, done, false, "");
        Log.i(TAG, "pending " + title);
        return new DclStatus(title, false, true, false, "вписываются после загрузки");
    }

    private static boolean bootFixPending() {
        long uptime = SystemClock.elapsedRealtime();
        if (uptime >= BOOT_FIX_WINDOW_MS) return false;
        File result = new File(InstallPlan.BOOT_RESULT_FILE);
        long bootAt = System.currentTimeMillis() - uptime;
        return !result.isFile() || result.lastModified() < bootAt;
    }

    private static DclStatus wallpaperRow(Context context) {
        android.app.WallpaperInfo info;
        try {
            info = WallpaperManager.getInstance(context).getWallpaperInfo();
        } catch (Throwable t) {
            Log.i(TAG, "wallpaper info failed", t);
            return new DclStatus(WALLPAPER_TITLE, false, true, false, "не удалось проверить");
        }
        if (info == null || info.getComponent() == null) {
            return row(WALLPAPER_TITLE, false, false,
                    "сейчас стоят штатные; нажмите «Поменять картинку обоев», "
                            + "после перезагрузки установщик вернёт свои сам");
        }
        String component = info.getComponent().flattenToString();
        if (InstallPlan.BOOT_WALLPAPER.equals(component)) return row(WALLPAPER_TITLE, true, false, "");
        String owner = InstallPlan.DCL_PACKAGE.equals(info.getPackageName()) ? "DCL" : info.getPackageName();
        return row(WALLPAPER_TITLE, false, false, "сейчас стоят обои " + owner
                + ", они не готовы до входа в систему; нажмите «Поменять картинку обоев»");
    }

    /**
     * A hidden package is invisible to a normal app, so a missing system package means it is hidden.
     * These packages are part of the A9 firmware and are not uninstalled.
     */
    private static boolean hidden(PackageManager packages, String packageName) {
        return DclPackages.hidden(packages, packageName);
    }
}
