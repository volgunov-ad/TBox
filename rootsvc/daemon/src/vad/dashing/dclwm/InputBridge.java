package vad.dashing.dclwm;

import android.net.LocalSocket;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Forwards touch and key events to a target displayId using Android 9's
 * {@code InputManager.createInputForwarder(displayId)} (with Android 10+
 * {@code InputEvent.setDisplayId} fallback). Runs inside the root dclwm daemon.
 */
public final class InputBridge implements DisplayInputDelegate {
    private static final int MAX_POINTERS = 10;

    private final ConcurrentHashMap<Integer, Object> forwarders = new ConcurrentHashMap<Integer, Object>();
    private volatile Object cachedInputManager;
    private volatile Method cachedCreateForwarder;
    private volatile Method cachedForwardEvent;
    private volatile Method cachedInjectInputEvent;
    private volatile Method cachedSetDisplayId;

    @Override
    public boolean sendKey(int displayId, int keyCode) {
        if (displayId < 0 || keyCode <= 0) {
            return false;
        }
        long now = SystemClock.uptimeMillis();
        KeyEvent down = new KeyEvent(
                now,
                now,
                KeyEvent.ACTION_DOWN,
                keyCode,
                0,
                0,
                KeyCharacterMap.VIRTUAL_KEYBOARD,
                0,
                KeyEvent.FLAG_FROM_SYSTEM,
                InputDevice.SOURCE_KEYBOARD);
        KeyEvent up = new KeyEvent(
                now,
                now + 10L,
                KeyEvent.ACTION_UP,
                keyCode,
                0,
                0,
                KeyCharacterMap.VIRTUAL_KEYBOARD,
                0,
                KeyEvent.FLAG_FROM_SYSTEM,
                InputDevice.SOURCE_KEYBOARD);
        boolean downOk = forwardEvent(displayId, down);
        boolean upOk = forwardEvent(displayId, up);
        return downOk && upOk;
    }

    public void warmUp(int displayId) {
        if (displayId > 0) {
            getOrCreateForwarder(displayId);
        }
    }

    public void evictDisplay(int displayId) {
        forwarders.remove(displayId);
    }

    public void serveStream(LocalSocket client) {
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[MAX_POINTERS];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[MAX_POINTERS];
        for (int i = 0; i < MAX_POINTERS; i++) {
            props[i] = new MotionEvent.PointerProperties();
            coords[i] = new MotionEvent.PointerCoords();
        }
        try {
            DataInputStream in = new DataInputStream(new BufferedInputStream(client.getInputStream(), 4096));
            while (true) {
                int type;
                try {
                    type = in.readUnsignedByte();
                } catch (EOFException eof) {
                    break;
                }
                if (type == Protocol.INPUT_PACKET_MOTION) {
                    int displayId = in.readInt();
                    int action = in.readInt();
                    long downTime = in.readLong();
                    long eventTime = in.readLong();
                    int metaState = in.readInt();
                    int source = in.readInt();
                    int pointerCount = in.readInt();
                    if (pointerCount <= 0 || pointerCount > MAX_POINTERS) {
                        System.err.println("input invalid pointerCount=" + pointerCount);
                        break;
                    }
                    int actionMasked = action & MotionEvent.ACTION_MASK;
                    boolean isRelease = actionMasked == MotionEvent.ACTION_UP
                            || actionMasked == MotionEvent.ACTION_POINTER_UP
                            || actionMasked == MotionEvent.ACTION_CANCEL;
                    for (int i = 0; i < pointerCount; i++) {
                        props[i].clear();
                        props[i].id = in.readInt();
                        props[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
                        coords[i].clear();
                        coords[i].x = in.readFloat();
                        coords[i].y = in.readFloat();
                        float p = in.readFloat();
                        float sz = in.readFloat();
                        coords[i].pressure = (!isRelease && p <= 0.0f) ? 1.0f : p;
                        coords[i].size = sz;
                    }
                    MotionEvent ev = MotionEvent.obtain(
                            downTime,
                            eventTime,
                            action,
                            pointerCount,
                            props,
                            coords,
                            metaState,
                            0,
                            1.0f,
                            1.0f,
                            0,
                            0,
                            InputDevice.SOURCE_TOUCHSCREEN,
                            0);
                    try {
                        boolean ok = forwardEvent(displayId, ev);
                        if (actionMasked == MotionEvent.ACTION_DOWN) {
                            System.err.println("input motion DOWN display=" + displayId
                                    + " x=" + coords[0].x + " y=" + coords[0].y + " ok=" + ok);
                        }
                    } finally {
                        ev.recycle();
                    }
                } else if (type == Protocol.INPUT_PACKET_KEY) {
                    int displayId = in.readInt();
                    int action = in.readInt();
                    int keyCode = in.readInt();
                    long downTime = in.readLong();
                    long eventTime = in.readLong();
                    KeyEvent ev = new KeyEvent(
                            downTime,
                            eventTime,
                            action,
                            keyCode,
                            0,
                            0,
                            KeyCharacterMap.VIRTUAL_KEYBOARD,
                            0,
                            KeyEvent.FLAG_FROM_SYSTEM,
                            InputDevice.SOURCE_KEYBOARD);
                    boolean ok = forwardEvent(displayId, ev);
                    if (action == KeyEvent.ACTION_DOWN) {
                        System.err.println("input key DOWN display=" + displayId + " code=" + keyCode + " ok=" + ok);
                    }
                } else if (type == Protocol.INPUT_PACKET_EVICT_DISPLAY) {
                    int displayId = in.readInt();
                    evictDisplay(displayId);
                } else {
                    System.err.println("input unknown packet type=" + type);
                    break;
                }
            }
        } catch (Exception error) {
            System.err.println("input stream ended: " + error.getMessage());
        } finally {
            try {
                client.close();
            } catch (Exception ignored) {
            }
        }
    }

    public boolean forwardEvent(int displayId, InputEvent event) {
        if (displayId < 0 || event == null) {
            return false;
        }
        // Primary path on Android 8.1 / 9 (Pie): InputManager.createInputForwarder(displayId)
        for (int attempt = 0; attempt < 2; attempt++) {
            Object forwarder = getOrCreateForwarder(displayId);
            if (forwarder == null) {
                break;
            }
            try {
                Method m = getForwardEventMethod(forwarder);
                Object res = m.invoke(forwarder, event);
                return Boolean.TRUE.equals(res);
            } catch (Throwable err) {
                forwarders.remove(displayId, forwarder);
                vad.dashing.rootsvc.daemon.FrameworkWatch.nudgeIfDeadBinder(err);
                if (attempt == 1) {
                    System.err.println("input forwardEvent failed display=" + displayId + ": " + unwrap(err));
                }
            }
        }
        // Fallback path on Android 10+: InputEvent.setDisplayId + InputManager/InputManagerGlobal.injectInputEvent
        return injectWithDisplayIdFallback(displayId, event);
    }

    private Method getForwardEventMethod(Object forwarder) throws Exception {
        Method m = cachedForwardEvent;
        if (m != null) {
            return m;
        }
        // Reflect on the public AIDL interface android.app.IInputForwarder (NOT private Stub$Proxy!)
        try {
            Class<?> iface = Class.forName("android.app.IInputForwarder");
            m = iface.getMethod("forwardEvent", InputEvent.class);
        } catch (Throwable ignored) {
            m = forwarder.getClass().getMethod("forwardEvent", InputEvent.class);
        }
        m.setAccessible(true);
        cachedForwardEvent = m;
        return m;
    }

    private Object getOrCreateForwarder(int displayId) {
        Object existing = forwarders.get(displayId);
        if (existing != null) {
            return existing;
        }
        try {
            Object im = getInputManager();
            if (im == null) {
                return null;
            }
            Method create = cachedCreateForwarder;
            if (create == null) {
                create = im.getClass().getMethod("createInputForwarder", int.class);
                create.setAccessible(true);
                cachedCreateForwarder = create;
            }
            Object created = create.invoke(im, displayId);
            if (created != null) {
                forwarders.put(displayId, created);
                System.err.println("input created IInputForwarder for display=" + displayId);
            }
            return created;
        } catch (NoSuchMethodException notPie) {
            // Android 10+ removed createInputForwarder — silently fall through to setDisplayId path
            return null;
        } catch (Throwable err) {
            vad.dashing.rootsvc.daemon.FrameworkWatch.nudgeIfDeadBinder(err);
            System.err.println("input createInputForwarder failed display=" + displayId + ": " + unwrap(err));
            return null;
        }
    }

    private boolean injectWithDisplayIdFallback(int displayId, InputEvent event) {
        try {
            Object im = getInputManager();
            if (im == null) {
                return false;
            }
            Method setDisplay = cachedSetDisplayId;
            if (setDisplay == null) {
                setDisplay = InputEvent.class.getMethod("setDisplayId", int.class);
                setDisplay.setAccessible(true);
                cachedSetDisplayId = setDisplay;
            }
            setDisplay.invoke(event, displayId);
            Method inject = cachedInjectInputEvent;
            if (inject == null) {
                inject = im.getClass().getMethod("injectInputEvent", InputEvent.class, int.class);
                inject.setAccessible(true);
                cachedInjectInputEvent = inject;
            }
            // 0 = INJECT_INPUT_EVENT_MODE_ASYNC
            Object res = inject.invoke(im, event, 0);
            return Boolean.TRUE.equals(res);
        } catch (Throwable err) {
            vad.dashing.rootsvc.daemon.FrameworkWatch.nudgeIfDeadBinder(err);
            System.err.println("input fallback inject failed display=" + displayId + ": " + unwrap(err));
            return false;
        }
    }

    private Object getInputManager() {
        Object im = cachedInputManager;
        if (im != null) {
            return im;
        }
        // Android 9-13: android.hardware.input.InputManager.getInstance()
        try {
            Class<?> imClass = Class.forName("android.hardware.input.InputManager");
            Method getInst = imClass.getMethod("getInstance");
            getInst.setAccessible(true);
            im = getInst.invoke(null);
            if (im != null) {
                cachedInputManager = im;
                return im;
            }
        } catch (Throwable ignored) {
        }
        // Android 14+: android.hardware.input.InputManagerGlobal.getInstance()
        try {
            Class<?> imgClass = Class.forName("android.hardware.input.InputManagerGlobal");
            Method getInst = imgClass.getMethod("getInstance");
            getInst.setAccessible(true);
            im = getInst.invoke(null);
            if (im != null) {
                cachedInputManager = im;
                return im;
            }
        } catch (Throwable err) {
            System.err.println("input getInputManager failed: " + unwrap(err));
        }
        return null;
    }

    private static Throwable unwrap(Throwable err) {
        if (err instanceof java.lang.reflect.InvocationTargetException && err.getCause() != null) {
            return err.getCause();
        }
        return err;
    }
}
