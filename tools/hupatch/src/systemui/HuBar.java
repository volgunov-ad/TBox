package com.android.systemui.hupatch;

import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Color;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.reflect.Method;

/**
 * Adds optional heat buttons, battery voltage and door ducking to the stock status bar.
 * Every failure is swallowed so a bad property cannot take the bar down.
 */
public final class HuBar {
    private static final String WHEEL = "tbox_hupatch_heat_wheel";
    private static final String FRONT = "tbox_hupatch_heat_front";
    private static final String REAR = "tbox_hupatch_heat_rear";
    private static final String VOLT = "tbox_hupatch_volt";
    private static final String DUCK = "tbox_hupatch_duck";
    private static final String DUCK_PCT = "tbox_hupatch_duck_pct";

    private static final int WHEEL_READ = 289412111;
    private static final int WHEEL_WRITE = 289412679;
    private static final int FRONT_READ = 289412114;
    private static final int FRONT_WRITE = 289415309;
    private static final int REAR_PROP = 322962692;
    private static final int REAR_AREA = 1;
    private static final int VOLT_PROP = 557845539;
    private static final int[] DOORS = {
        289412271, 289412270, 289412266, 289412267
    };

    private static boolean installed;
    private static LinearLayout row;
    private static Object props;
    private static int savedVolume = -1;
    private static boolean ducked;

    private HuBar() {}

    public static void install(final View statusBarWindow) {
        if (installed || statusBarWindow == null) return;
        installed = true;
        try {
            final Context context = statusBarWindow.getContext();
            connectCar(context);
            row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(12, 0, 12, 0);
            ViewGroup host = statusBarWindow instanceof ViewGroup ? (ViewGroup) statusBarWindow : null;
            if (host == null) return;
            host.addView(row, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ));
            context.getContentResolver().registerContentObserver(
                Settings.Global.getUriFor(WHEEL),
                true,
                new ContentObserver(new Handler(Looper.getMainLooper())) {
                    @Override
                    public void onChange(boolean selfChange) {
                        rebuild(context);
                    }
                }
            );
            rebuild(context);
            final Handler handler = new Handler(Looper.getMainLooper());
            handler.post(new Runnable() {
                @Override
                public void run() {
                    refresh(context);
                    handler.postDelayed(this, 1500L);
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static void rebuild(Context context) {
        if (row == null) return;
        row.removeAllViews();
        if (on(context, WHEEL)) row.addView(button(context, "Руль", WHEEL_WRITE, WHEEL_READ, 0, true));
        if (on(context, FRONT)) row.addView(button(context, "Лобовое", FRONT_WRITE, FRONT_READ, 0, false));
        if (on(context, REAR)) row.addView(button(context, "Заднее", REAR_PROP, REAR_PROP, REAR_AREA, false));
        if (on(context, VOLT)) {
            TextView volt = label(context, "АКБ");
            volt.setTag("volt");
            row.addView(volt);
        }
        row.setVisibility(row.getChildCount() == 0 ? View.GONE : View.VISIBLE);
    }

    private static TextView button(
        final Context context,
        String text,
        final int writeId,
        final int readId,
        final int area,
        final boolean wheel
    ) {
        final TextView view = label(context, text);
        view.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggle(writeId, readId, area, wheel);
                refresh(context);
            }
        });
        view.setTag(readId);
        return view;
    }

    private static TextView label(Context context, String text) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(Color.WHITE);
        view.setTextSize(18f);
        view.setPadding(16, 8, 16, 8);
        return view;
    }

    private static void refresh(Context context) {
        if (row == null) return;
        try {
            rebuild(context);
            for (int i = 0; i < row.getChildCount(); i++) {
                View child = row.getChildAt(i);
                if (!(child instanceof TextView)) continue;
                Object tag = child.getTag();
                if ("volt".equals(tag)) {
                    ((TextView) child).setText(voltageText());
                } else if (tag instanceof Integer) {
                    int id = (Integer) tag;
                    boolean on = isOn(id, id == REAR_PROP ? REAR_AREA : 0, id == WHEEL_READ);
                    child.setAlpha(on ? 1f : 0.45f);
                }
            }
            duck(context);
        } catch (Throwable ignored) {
        }
    }

    private static void toggle(int writeId, int readId, int area, boolean wheel) {
        boolean on = isOn(readId, area, wheel);
        int value;
        if (writeId == REAR_PROP) value = on ? 1 : 2;
        else if (wheel) value = on ? 2 : 1;
        else value = on ? 1 : 2;
        setInt(writeId, area, value);
    }

    private static boolean isOn(int readId, int area, boolean wheel) {
        int raw = getInt(readId, area);
        if (readId == REAR_PROP) return raw == 2;
        if (wheel) return raw == 1;
        return raw == 1;
    }

    private static String voltageText() {
        int raw = getInt(VOLT_PROP, 0);
        if (raw >= 11000 && raw <= 16000) return String.format(java.util.Locale.US, "%.1f В", raw / 1000f);
        if (raw >= 110 && raw <= 160) return String.format(java.util.Locale.US, "%.1f В", raw / 10f);
        if (raw > 0) return raw + "";
        return "АКБ";
    }

    private static void duck(Context context) {
        if (!duckEnabled(context)) {
            restoreVolume(context);
            return;
        }
        boolean open = false;
        for (int id : DOORS) {
            if (getInt(id, 0) == 1) open = true;
        }
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (audio == null) return;
        if (open && !ducked) {
            savedVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int pct = Settings.Global.getInt(context.getContentResolver(), DUCK_PCT, 15);
            if (pct < 1) pct = 1;
            if (pct > 100) pct = 100;
            int target = Math.max(0, max * pct / 100);
            if (savedVolume > target) audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
            ducked = true;
        } else if (!open && ducked) {
            restoreVolume(context);
        }
    }

    private static void restoreVolume(Context context) {
        if (!ducked) return;
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (audio != null && savedVolume >= 0) {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume, 0);
        }
        ducked = false;
        savedVolume = -1;
    }

    private static boolean on(Context context, String key) {
        return Settings.Global.getInt(context.getContentResolver(), key, 1) != 0;
    }

    /** Door ducking stays off until the app turns it on. */
    private static boolean duckEnabled(Context context) {
        return Settings.Global.getInt(context.getContentResolver(), DUCK, 0) == 1;
    }

    private static void connectCar(Context context) {
        try {
            Class<?> carClass = Class.forName("android.car.Car");
            Method create = carClass.getMethod("createCar", Context.class);
            Object car = create.invoke(null, context);
            Method get = carClass.getMethod("getCarManager", String.class);
            props = get.invoke(car, "property");
        } catch (Throwable ignored) {
            props = null;
        }
    }

    private static int getInt(int id, int area) {
        if (props == null) return -1;
        try {
            Method get = props.getClass().getMethod("getIntProperty", int.class, int.class);
            Object value = get.invoke(props, id, area);
            return value instanceof Integer ? (Integer) value : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static void setInt(int id, int area, int value) {
        if (props == null) return;
        try {
            Method set = props.getClass().getMethod("setIntProperty", int.class, int.class, int.class);
            set.invoke(props, id, area, value);
        } catch (Throwable ignored) {
        }
    }
}
