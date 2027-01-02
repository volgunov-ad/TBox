package com.adayo.carplay.service.player.video;

import android.graphics.ImageFormat;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaCodec;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.Surface;

/**
 * Keeps the CarPlay decoder alive when the window surface is destroyed.
 * The standby surface is created in this process at the codec size, so leaving
 * the screen does not send STOP_TAKE or a null surface to the phone.
 */
public final class SessionPark {
    private static final String TAG = "CPSessionPark";
    private static final int FALLBACK_WIDTH = 1920;
    private static final int FALLBACK_HEIGHT = 1080;
    private static HandlerThread thread;
    private static Handler handler;
    private static ImageReader reader;
    private static Surface surface;
    private static int width;
    private static int height;

    private SessionPark() {}

    public static Surface park(VideoPlayer player) {
        int w = FALLBACK_WIDTH;
        int h = FALLBACK_HEIGHT;
        if (player != null) {
            if (player.getWidth() >= 2) w = player.getWidth();
            if (player.getHeight() >= 2) h = player.getHeight();
        }
        if ((w & 1) != 0) w += 1;
        if ((h & 1) != 0) h += 1;
        Surface parked = standby(w, h);
        if (parked == null || player == null) {
            Log.e(TAG, "no standby surface");
            return parked;
        }
        MediaCodec codec = player.video_decoder;
        if (codec != null) {
            try {
                codec.setOutputSurface(parked);
                Log.i(TAG, "setOutputSurface " + w + "x" + h);
            } catch (RuntimeException error) {
                Log.e(TAG, "setOutputSurface failed", error);
            }
        }
        try {
            player.setDecoderSurface(parked);
        } catch (RuntimeException error) {
            Log.e(TAG, "setDecoderSurface failed", error);
        }
        return parked;
    }

    /**
     * Build the decoder again on the visible window. setOutputSurface leaves the
     * picture on the hidden standby surface, so the window stays black.
     */
    public static void attach(VideoPlayer player, Surface surface) {
        if (player == null) return;
        try {
            player.unInit();
        } catch (RuntimeException error) {
            Log.e(TAG, "unInit before attach", error);
        }
        try {
            player.setDecoderSurface(surface);
            Log.i(TAG, "attach reinit");
        } catch (RuntimeException error) {
            Log.e(TAG, "attach failed", error);
        }
    }

    private static synchronized Surface standby(int w, int h) {
        if (surface != null && width == w && height == h) return surface;
        try {
            if (thread == null) {
                thread = new HandlerThread("cp-session-park");
                thread.start();
                handler = new Handler(thread.getLooper());
            }
            ImageReader created = ImageReader.newInstance(w, h, ImageFormat.PRIVATE, 4);
            created.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
                @Override
                public void onImageAvailable(ImageReader imageReader) {
                    Image image = null;
                    try {
                        image = imageReader.acquireLatestImage();
                    } catch (RuntimeException ignored) {
                    } finally {
                        if (image != null) image.close();
                    }
                }
            }, handler);
            ImageReader previousReader = reader;
            Surface previousSurface = surface;
            reader = created;
            surface = created.getSurface();
            width = w;
            height = h;
            if (previousSurface != null) previousSurface.release();
            if (previousReader != null) previousReader.close();
            return surface;
        } catch (RuntimeException error) {
            Log.e(TAG, "standby failed", error);
            return surface;
        }
    }
}
