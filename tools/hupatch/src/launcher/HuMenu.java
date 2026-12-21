package com.adayo.launcher.hupatch;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;
import com.adayo.launcher.LauncherActivity;
import com.adayo.launcher.allapp.AppInfo;
import java.util.List;

/** Adds the file manager and user-picked apps to the stock launcher grid. */
public final class HuMenu {
    public static final String MENU_KEY = "tbox_hupatch_menu";
    public static final String WINDOW_KEY = "tbox_hupatch_apps_window";
    private static final String FILES_PKG = "com.android.documentsui";

    private HuMenu() {}

    public static void append(Context context, List<AppInfo> apps) {
        if (context == null || apps == null) return;
        addPackage(context, apps, FILES_PKG, "Файлы", 900);
        String raw = Settings.Global.getString(context.getContentResolver(), MENU_KEY);
        if (raw == null || raw.trim().isEmpty()) return;
        String[] parts = raw.split(",");
        int id = 901;
        for (String part : parts) {
            String pkg = part.trim();
            if (pkg.isEmpty() || FILES_PKG.equals(pkg)) continue;
            addPackage(context, apps, pkg, labelOf(context, pkg), id++);
        }
    }

    /** @return true when the click was sent to the launcher window. */
    public static boolean openInWindow(Context context, AppInfo app) {
        if (context == null || app == null || app.full) return false;
        if (app.id < 900) return false;
        String flag = Settings.Global.getString(context.getContentResolver(), WINDOW_KEY);
        if ("0".equals(flag)) return false;
        if (app.pkg == null || app.pkg.isEmpty()) return false;
        LauncherActivity.launchActivityViewApp(context, app.pkg, app.cls, app.action);
        return true;
    }

    private static void addPackage(Context context, List<AppInfo> apps, String pkg, String label, int id) {
        for (AppInfo existing : apps) {
            if (pkg.equals(existing.pkg)) return;
        }
        PackageManager pm = context.getPackageManager();
        Intent launch = pm.getLaunchIntentForPackage(pkg);
        if (launch == null || launch.getComponent() == null) return;
        AppInfo app = new AppInfo();
        app.id = id;
        app.name = label;
        app.pkg = pkg;
        app.cls = launch.getComponent().getClassName();
        app.full = false;
        app.hide = false;
        app.disabled = false;
        apps.add(app);
    }

    private static String labelOf(Context context, String pkg) {
        try {
            PackageManager pm = context.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Exception ignored) {
            return pkg;
        }
    }
}
