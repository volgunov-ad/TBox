package com.adayo.carplay.view.patch;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.media.Image;
import android.media.ImageReader;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.hardware.display.DisplayManager;
import android.provider.Settings;
import android.util.AttributeSet;
import android.util.Log;
import android.view.Display;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import com.adayo.carplay.view.ui.activity.MainActivity;
import java.lang.ref.WeakReference;
import java.util.Collection;

public final class WindowSurface extends SurfaceView {
    private static final String REDIRECTED = "com.adayo.carplay.view.patch.REDIRECTED";
    /** Same key the winpatch app writes with `settings put global`. */
    private static final String LAYOUT_KEY = "tbox_winpatch_layout";
    private static volatile long pendingSurfaceId = 0L;
    private static final String ACC_OFF = "com.device.accoff";
    private static final String POWER_OFF = "com.device.poweroff";
    private static final String ACC_ON = "com.device.accon";
    private static final String POWER_ON = "com.device.poweron";
    /** Same grace as Android Auto: absorb the relaunch, then allow the icon again. */
    private static final long SUPPRESS_MS = 3_000L;
    private static final WeakReference<Activity> NONE = new WeakReference<Activity>(null);
    private static volatile WeakReference<Activity> shown = NONE;
    private static volatile long suppressUntilMs;
    private static boolean receiverRegistered;
    /** Sticky ACC_OFF from an earlier stop is delivered inside registerReceiver. Ignore that copy. */
    private static volatile boolean accWatchReady;
    /**
     * Ignition-off finishes the visible activity and must drop the video stream.
     * Leaving the window for Home or another app must not: that path parks the decoder.
     */
    private static volatile boolean releaseVideo;
    private static final int STANDBY_WIDTH = 1920;
    private static final int STANDBY_HEIGHT_WINDOW = 1080;
    private static final int STANDBY_HEIGHT_BARS = 864;
    private static final Object STANDBY_LOCK = new Object();
    private static HandlerThread standbyThread;
    private static Handler standbyHandler;
    private static ImageReader standbyReader;
    private static Surface standbySurface;
    private static int standbyWidth;
    private static int standbyHeight;
    private static ImageReader retiredReader;
    private static Surface retiredSurface;
    private static int retiredWidth;
    private static int retiredHeight;

    private static boolean uiSuppressed() {
        return SystemClock.uptimeMillis() < suppressUntilMs;
    }

    private static void allowUi() {
        suppressUntilMs = 0L;
    }

    private static void suppressForGrace() {
        suppressUntilMs = SystemClock.uptimeMillis() + SUPPRESS_MS;
    }

    /**
     * While CarPlay is the foreground app, SourceMng cannot enter the stock
     * fake-shutdown (clock until the door opens) and the head unit powers off at once.
     * A third-party app must not be able to send the same broadcast and latch the UI shut.
     */
    private static void watchAccOff(Context context) {
        if (receiverRegistered) return;
        receiverRegistered = true;
        final IntentFilter filter = new IntentFilter();
        filter.addAction(ACC_OFF);
        filter.addAction(POWER_OFF);
        filter.addAction(ACC_ON);
        filter.addAction(POWER_ON);
        final BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context app, Intent intent) {
                if (!accWatchReady) return;
                String action = intent == null ? null : intent.getAction();
                int uid = Binder.getCallingUid();
                if (uid >= Process.FIRST_APPLICATION_UID) {
                    Log.w("CPViewPatch", "ignore " + action + " from uid " + uid);
                    return;
                }
                if (ACC_ON.equals(action) || POWER_ON.equals(action)) {
                    allowUi();
                    Log.d("CPViewPatch", "ui allowed " + action);
                    return;
                }
                suppressForGrace();
                Log.d("CPViewPatch", "release ui " + action);
                releaseUi(app);
            }
        };
        Runnable register = new Runnable() {
            @Override
            public void run() {
                context.getApplicationContext().registerReceiver(receiver, filter);
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            register.run();
            accWatchReady = true;
        } else {
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override
                public void run() {
                    register.run();
                    accWatchReady = true;
                }
            });
        }
    }

    private static void releaseUi(Context context) {
        Activity activity = shown.get();
        if (activity != null && !activity.isFinishing()) {
            releaseVideo = true;
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).setNeedTake(false);
            }
            activity.finish();
        }
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        home.setPackage("com.adayo.launcher");
        home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(home);
        } catch (RuntimeException error) {
            Log.e("CPViewPatch", "home after acc off failed", error);
        }
    }

    /**
     * The window surface is gone. Ignition-off drops the stream. Any other leave
     * moves the decoder onto a surface that stays valid in this process, so the
     * phone keeps the session and the picture comes back with the next window.
     */
    public static void onSurfaceDestroyed(MainActivity activity, SurfaceHolder holder) {
        if (releaseVideo) {
            releaseVideo = false;
            try {
                activity.setDecoderSurface(null);
                Log.d("CPViewPatch", "surface destroyed, release session");
            } catch (RuntimeException error) {
                Log.e("CPViewPatch", "release surface failed", error);
            }
            return;
        }
        int width = 0;
        int height = 0;
        if (holder != null) {
            Rect frame = holder.getSurfaceFrame();
            if (frame != null) {
                width = frame.width();
                height = frame.height();
            }
        }
        parkDecoder(activity, width, height);
    }

    private static void parkDecoder(MainActivity activity, int width, int height) {
        Surface surface = standbySurface(activity, width, height);
        if (surface == null) {
            Log.e("CPViewPatch", "standby surface missing");
            return;
        }
        try {
            activity.setDecoderSurface(surface);
            releaseRetired();
            Log.d("CPViewPatch", "parked decoder " + standbyWidth + "x" + standbyHeight);
        } catch (RuntimeException error) {
            Log.e("CPViewPatch", "park decoder failed", error);
            undoStandbySwap();
        }
    }

    private static Surface standbySurface(Context context, int width, int height) {
        if (width <= 1 || height <= 1) {
            width = STANDBY_WIDTH;
            height = barsMode(context) ? STANDBY_HEIGHT_BARS : STANDBY_HEIGHT_WINDOW;
        }
        if ((width & 1) != 0) width += 1;
        if ((height & 1) != 0) height += 1;
        synchronized (STANDBY_LOCK) {
            if (standbySurface != null && standbyWidth == width && standbyHeight == height) {
                return standbySurface;
            }
            ImageReader created;
            try {
                created = ImageReader.newInstance(width, height, ImageFormat.PRIVATE, 3);
            } catch (RuntimeException error) {
                Log.e("CPViewPatch", "standby reader failed", error);
                return standbySurface;
            }
            Handler handler = standbyHandler();
            created.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
                @Override
                public void onImageAvailable(ImageReader reader) {
                    Image image = null;
                    try {
                        image = reader.acquireLatestImage();
                    } catch (RuntimeException error) {
                        Log.e("CPViewPatch", "standby frame", error);
                    } finally {
                        if (image != null) image.close();
                    }
                }
            }, handler);
            retiredReader = standbyReader;
            retiredSurface = standbySurface;
            retiredWidth = standbyWidth;
            retiredHeight = standbyHeight;
            standbyReader = created;
            standbySurface = created.getSurface();
            standbyWidth = width;
            standbyHeight = height;
            return standbySurface;
        }
    }

    private static Handler standbyHandler() {
        if (standbyHandler == null) {
            standbyThread = new HandlerThread("cp-standby");
            standbyThread.start();
            standbyHandler = new Handler(standbyThread.getLooper());
        }
        return standbyHandler;
    }

    /** Drop the surface the decoder no longer uses. */
    private static void releaseRetired() {
        Surface surface;
        ImageReader reader;
        synchronized (STANDBY_LOCK) {
            surface = retiredSurface;
            reader = retiredReader;
            retiredSurface = null;
            retiredReader = null;
        }
        if (surface != null) surface.release();
        if (reader != null) reader.close();
    }

    /** setSurface failed, so the decoder is still on the previous surface. */
    private static void undoStandbySwap() {
        Surface failedSurface;
        ImageReader failedReader;
        synchronized (STANDBY_LOCK) {
            failedSurface = standbySurface;
            failedReader = standbyReader;
            standbySurface = retiredSurface;
            standbyReader = retiredReader;
            standbyWidth = retiredWidth;
            standbyHeight = retiredHeight;
            retiredSurface = null;
            retiredReader = null;
            retiredWidth = 0;
            retiredHeight = 0;
        }
        if (failedSurface != null) failedSurface.release();
        if (failedReader != null) failedReader.close();
    }

    public static boolean barsMode(Context context) {
        try {
            return "bars".equals(Settings.Global.getString(context.getContentResolver(), LAYOUT_KEY));
        } catch (RuntimeException error) {
            Log.e("CPViewPatch", "layout read failed", error);
            return false;
        }
    }

    /** Keep the status bar and the bottom bar when the activity is on the main display. */
    public static void keepBars(Activity activity) {
        if (!barsMode(activity)) return;
        if (activity.getWindowManager().getDefaultDisplay().getDisplayId() != 0) return;
        Window window = activity.getWindow();
        window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        window.addFlags(WindowManager.LayoutParams.FLAG_FORCE_NOT_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        Log.d("CPViewPatch", "keepBars");
    }

    private boolean tracking;
    private int lastX;
    private int lastY;

    public WindowSurface(Context context, AttributeSet attributes) {
        super(context, attributes);
    }

    private static int findWindowDisplayId(Context context) {
        DisplayManager manager = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        if (manager != null) {
            for (Display display : manager.getDisplays()) {
                if (display.getDisplayId() > 0 && display.getName().startsWith("ActivityViewVirtualDisplay@")) {
                    return display.getDisplayId();
                }
            }
        }
        return -1;
    }

    private static void startOnDisplay(Context context, Intent sourceIntent, int displayId, boolean multipleTask) {
        Intent target = sourceIntent != null ? new Intent(sourceIntent) : new Intent(context, MainActivity.class);
        target.setClassName("com.adayo.carplay.view", "com.adayo.carplay.view.ui.activity.MainActivity");
        int flags = Intent.FLAG_ACTIVITY_NEW_TASK;
        if (multipleTask) flags |= Intent.FLAG_ACTIVITY_MULTIPLE_TASK;
        target.setFlags(flags);
        target.putExtra(REDIRECTED, true);
        long sid = pendingSurfaceId;
        if (sid != 0L && target.getLongExtra("surfaceId", 0L) == 0L) {
            target.putExtra("surfaceId", sid);
        }
        ActivityOptions options = ActivityOptions.makeBasic();
        options.setLaunchDisplayId(displayId);
        context.getApplicationContext().startActivity(target, options.toBundle());
    }

    private static void rememberSurfaceId(Intent intent) {
        if (intent == null) return;
        long sid = intent.getLongExtra("surfaceId", 0L);
        if (sid != 0L) pendingSurfaceId = sid;
    }

    private static boolean alreadyRedirected(Activity activity) {
        Intent intent = activity.getIntent();
        return intent != null && intent.getBooleanExtra(REDIRECTED, false);
    }

    public static boolean interceptOnCreate(MainActivity activity) {
        watchAccOff(activity);
        shown = new WeakReference<Activity>(activity);
        if (uiSuppressed()) {
            Log.d("CPViewPatch", "interceptOnCreate suppressed, acc off");
            activity.setNeedTake(false);
            activity.finish();
            return true;
        }
        int displayId = activity.getWindowManager().getDefaultDisplay().getDisplayId();
        Intent intent = activity.getIntent();
        if (barsMode(activity)) {
            if (displayId == 0) {
                keepBars(activity);
                return false;
            }
            if (alreadyRedirected(activity)) {
                Log.e("CPViewPatch", "interceptOnCreate: bars redirect did not reach the main display");
                return false;
            }
            rememberSurfaceId(intent);
            activity.setNeedTake(false);
            activity.finish();
            try {
                startOnDisplay(activity.getApplicationContext(), intent, 0, false);
                Log.d("CPViewPatch", "interceptOnCreate display=" + displayId + " -> main");
            } catch (RuntimeException error) {
                Log.e("CPViewPatch", "interceptOnCreate bars redirect failed", error);
            }
            return true;
        }
        if (displayId > 0) {
            return false;
        }
        if (alreadyRedirected(activity)) {
            Log.e("CPViewPatch", "interceptOnCreate: redirect already attempted, staying on display=0");
            return false;
        }
        int targetDisplay = findWindowDisplayId(activity);
        if (targetDisplay <= 0) {
            Log.w("CPViewPatch", "interceptOnCreate: virtual display not ready, allowing display=0");
            return false;
        }
        rememberSurfaceId(intent);
        long sid = intent != null ? intent.getLongExtra("surfaceId", 0L) : 0L;
        activity.setNeedTake(false);
        activity.finish();
        try {
            startOnDisplay(activity.getApplicationContext(), intent, targetDisplay, true);
            Log.d("CPViewPatch", "interceptOnCreate display=0 -> display=" + targetDisplay + " surfaceId=" + sid);
        } catch (RuntimeException error) {
            Log.e("CPViewPatch", "interceptOnCreate redirect failed", error);
        }
        return true;
    }

    public static long resolveSurfaceId(long intentSurfaceId) {
        if (intentSurfaceId != 0L) {
            pendingSurfaceId = 0L;
            return intentSurfaceId;
        }
        long saved = pendingSurfaceId;
        pendingSurfaceId = 0L;
        if (saved != 0L) {
            Log.d("CPViewPatch", "resolveSurfaceId restored pending=" + saved);
        }
        return saved;
    }

    public static void startInWindow(Context context, Intent intent, Collection<?> activities) {
        watchAccOff(context);
        if (uiSuppressed()) {
            Log.d("CPViewPatch", "startInWindow suppressed, acc off");
            return;
        }
        long sid = intent != null ? intent.getLongExtra("surfaceId", 0L) : 0L;
        if (sid != 0L) {
            pendingSurfaceId = sid;
        }
        if (barsMode(context)) {
            for (Object item : activities) {
                Activity activity = (Activity) item;
                if (activity.isFinishing()) continue;
                if (activity.getWindowManager().getDefaultDisplay().getDisplayId() == 0) continue;
                if (activity instanceof MainActivity) {
                    ((MainActivity) activity).setNeedTake(false);
                }
                activity.finish();
            }
            startOnDisplay(context, intent, 0, false);
            Log.d("CPViewPatch", "startInWindow main surfaceId=" + sid);
            return;
        }
        int displayId = -1;
        for (Object item : activities) {
            Activity activity = (Activity) item;
            if (!activity.isFinishing()) {
                int d = activity.getWindowManager().getDefaultDisplay().getDisplayId();
                if (d > 0) {
                    displayId = d;
                    break;
                }
            }
        }
        if (displayId > 0) {
            ActivityOptions options = ActivityOptions.makeBasic();
            options.setLaunchDisplayId(displayId);
            context.startActivity(intent, options.toBundle());
        } else {
            for (Object item : activities) {
                Activity activity = (Activity) item;
                if (!activity.isFinishing()) {
                    if (activity instanceof MainActivity) {
                        ((MainActivity) activity).setNeedTake(false);
                    }
                    activity.finish();
                }
            }
            int targetDisplay = findWindowDisplayId(context);
            if (targetDisplay > 0) {
                startOnDisplay(context, intent, targetDisplay, true);
                displayId = targetDisplay;
            } else {
                Intent window = new Intent("com.adayo.launcher.LAUNCH_APP");
                window.setPackage("com.adayo.launcher");
                window.putExtra("app_pkg", "com.adayo.carplay.view");
                window.putExtra("app_cls", "com.adayo.carplay.view.ui.activity.MainActivity");
                window.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(window);
                displayId = -2;
            }
        }
        Log.d("CPViewPatch", "startInWindow display=" + displayId + " surfaceId=" + sid);
    }

    /**
     * Window mode keeps the stock 1920×1080 stream and letterboxes it 16:9.
     * Bars mode is a 1920×864 stream, so the surface fills the parent 1:1.
     */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = MeasureSpec.getSize(heightSpec);
        if (width <= 0 || height <= 0) {
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        if (!barsMode(getContext())) {
            if ((long) width * 1080 > (long) height * 1920) {
                width = height * 1920 / 1080;
            } else {
                height = width * 1080 / 1920;
            }
        }
        setMeasuredDimension(width, height);
        Log.d("CPViewPatch", (barsMode(getContext()) ? "fill=" : "fit16x9=") + width + "x" + height);
    }

    public int[] mapTouch(MotionEvent event) {
        int action = event.getActionMasked();
        int[] inWindow = new int[2];
        getLocationInWindow(inWindow);
        float x = event.getX() - inWindow[0];
        float y = event.getY() - inWindow[1];
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return null;
        if (action == MotionEvent.ACTION_DOWN) {
            tracking = x >= 0 && y >= 0 && x < width && y < height;
        }
        if (!tracking) return null;
        int videoW = 1920;
        int videoH = 1080;
        if (barsMode(getContext())) {
            videoH = 864;
        }
        int mappedX = Math.max(0, Math.min(videoW - 1, (int) (x * videoW / width)));
        int mappedY = Math.max(0, Math.min(videoH - 1, (int) (y * videoH / height)));
        int pressed;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            tracking = false;
            pressed = 0;
        } else if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            pressed = 1;
        } else {
            return null;
        }
        if (action == MotionEvent.ACTION_MOVE && mappedX == lastX && mappedY == lastY) return null;
        lastX = mappedX;
        lastY = mappedY;
        Log.d("CPViewPatch", "action=" + action + " local=" + event.getX() + "," + event.getY()
                + " video=" + getLeft() + "," + getTop() + "," + width + "," + height
                + " mapped=" + mappedX + "," + mappedY + " pressed=" + pressed);
        return new int[] {pressed, mappedX, mappedY};
    }
}
