package vad.dashing.dclwm;

import android.content.Context;
import android.content.ContextWrapper;
import android.hardware.display.VirtualDisplay;
import android.media.projection.MediaProjection;
import android.net.Credentials;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.Process;
import android.os.RemoteException;
import android.system.Os;
import android.view.Display;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.Surface;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import vad.dashing.rootsvc.client.Allowlist;
import vad.dashing.rootsvc.client.RootSvcProtocol;
import vad.dashing.rootsvc.policy.DeadSystemCause;
import vad.dashing.rootsvc.policy.StampedLineStream;

/**
 * UID 1000 (system) child daemon spawned by {@link Helper}.
 *
 * <p>On Android 9, {@code InputManagerService.createInputForwarder(displayId)} requires both
 * {@code INJECT_EVENTS} permission and {@code callingUid == displayInfo.ownerUid}. Running this
 * agent under {@code uid=1000} allows creating {@link VirtualDisplay} instances with
 * {@code ownerUid=1000} and {@code packageName="android"}, and forwarding touch/key events into
 * them via {@link InputBridge}.
 *
 * <p>Multi-client ownership uses key {@code (ownerUid, slotIndex)} with per-UID slots {@code 0..9},
 * unique VD names {@code dcl_vd_u<uid>_s<slot>}, and a soft global cap
 * {@link Protocol#GLOBAL_VD_LIMIT}. Binder protocol remains v16 (same TX codes / Parcel order).
 */
public final class VdAgent {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int SYSTEM_UID = 1000;
    private static final int MAX_SLOTS = 10;
    private static final int MAX_POINTERS = 10;
    private static final int SOCKET_TIMEOUT_MS = 2000;
    private static final int VIRTUAL_DISPLAY_FLAG_PUBLIC = 1;
    private static final int VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY = 1 << 3;
    private static final int VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH = 1 << 6;

    private static final class SlotState {
        final int ownerUid;
        final int index;
        final String displayName;
        VirtualDisplay virtualDisplay;
        int displayId = -1;
        int width;
        int height;
        int densityDpi;
        Surface currentSurface;

        SlotState(int ownerUid, int index) {
            this.ownerUid = ownerUid;
            this.index = index;
            this.displayName = "dcl_vd_u" + ownerUid + "_s" + index;
        }
    }

    private static final class OwnerState {
        final int ownerUid;
        final SlotState[] slots = new SlotState[MAX_SLOTS];
        IBinder linkedClientToken;
        IBinder.DeathRecipient clientDeathRecipient;

        OwnerState(int ownerUid) {
            this.ownerUid = ownerUid;
            for (int i = 0; i < MAX_SLOTS; i++) {
                slots[i] = new SlotState(ownerUid, i);
            }
        }
    }

    private static final class MotionScratch {
        final MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[MAX_POINTERS];
        final MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[MAX_POINTERS];

        MotionScratch() {
            for (int i = 0; i < MAX_POINTERS; i++) {
                props[i] = new MotionEvent.PointerProperties();
                coords[i] = new MotionEvent.PointerCoords();
            }
        }
    }

    private final Object lock = new Object();
    /** Per calling UID: slots 0..9 and that client's death recipient. */
    private final Map<Integer, OwnerState> owners = new HashMap<Integer, OwnerState>();
    /** displayId → ownerUid for input/focus ownership checks. */
    private final Map<Integer, Integer> displayOwners = new HashMap<Integer, Integer>();
    private final InputBridge inputBridge = new InputBridge();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ThreadLocal<MotionScratch> motionScratch = new ThreadLocal<MotionScratch>() {
        @Override
        protected MotionScratch initialValue() {
            return new MotionScratch();
        }
    };
    private final Context androidPackageContext = new ContextWrapper(null) {
        @Override
        public String getPackageName() {
            return "android";
        }

        @SuppressWarnings("unused")
        public String getOpPackageName() {
            return "android";
        }

        @SuppressWarnings("unused")
        public String getAttributionTag() {
            return null;
        }
    };
    private final VdAgentBinder agentBinder = new VdAgentBinder();

    private volatile int cachedLauncherUid = -1;

    public static void main(String[] args) {
        System.setErr(new java.io.PrintStream(new StampedLineStream(System.err), true));
        writePid();
        dropToSystemUid();
        if (Process.myUid() != SYSTEM_UID) {
            System.err.println("vdagent failed to drop uid, current=" + Process.myUid());
            System.exit(1);
            return;
        }
        if (Looper.myLooper() == null) {
            Looper.prepareMainLooper();
        }
        final VdAgent agent = new VdAgent();
        final LocalServerSocket server;
        try {
            server = new LocalServerSocket(Protocol.VD_SOCKET);
        } catch (Exception error) {
            System.err.println("vdagent bind failed: " + error.getMessage());
            System.exit(1);
            return;
        }
        System.err.println("vdagent listening uid=" + Process.myUid() + " pid=" + Process.myPid());

        Thread socketThread = new Thread(new Runnable() {
            @Override
            public void run() {
                agent.serveLoop(server);
            }
        }, "dclwm-vd-ctl");
        socketThread.setDaemon(true);
        socketThread.start();

        Thread initialPush = new Thread(new Runnable() {
            @Override
            public void run() {
                String res = agent.pushBinderToLauncher();
                System.err.println("vdagent initial pushBinder: " + res.trim());
                if (isDeadSystemPushReply(res)) {
                    exitDeadSystem("initial_push", null);
                }
            }
        }, "dclwm-vd-init-push");
        initialPush.setDaemon(true);
        initialPush.start();

        Looper.loop();
    }

    private static void dropToSystemUid() {
        if (Process.myUid() == SYSTEM_UID) {
            return;
        }
        try {
            Os.setgid(SYSTEM_UID);
            Os.setuid(SYSTEM_UID);
        } catch (Throwable err) {
            System.err.println("vdagent Os.setuid failed: " + unwrap(err));
            try {
                Method setGid = Process.class.getDeclaredMethod("setGid", int.class);
                setGid.setAccessible(true);
                setGid.invoke(null, SYSTEM_UID);
                Method setUid = Process.class.getDeclaredMethod("setUid", int.class);
                setUid.setAccessible(true);
                setUid.invoke(null, SYSTEM_UID);
            } catch (Throwable fallbackErr) {
                System.err.println("vdagent Process.setUid fallback failed: " + unwrap(fallbackErr));
            }
        }
    }

    private static void writePid() {
        FileOutputStream out = null;
        try {
            File f = new File(Protocol.VD_PID_FILE);
            File parent = f.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            out = new FileOutputStream(f);
            out.write(Integer.toString(Process.myPid()).getBytes(UTF8));
            out.write('\n');
            out.flush();
            f.setReadable(true, false);
        } catch (Exception error) {
            System.err.println("vdagent pid write failed: " + error.getMessage());
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void serveLoop(LocalServerSocket server) {
        while (true) {
            LocalSocket client = null;
            try {
                client = server.accept();
                client.setSoTimeout(SOCKET_TIMEOUT_MS);
                int peer = peerUid(client);
                if (peer != 0 && peer != SYSTEM_UID) {
                    writeResponse(client, "ERR forbidden\n");
                    continue;
                }
                String cmd = readLine(new BufferedInputStream(client.getInputStream())).trim();
                if ("PING".equals(cmd)) {
                    writeResponse(client, "OK " + Protocol.VERSION + "\n");
                } else if ("PUSH_BINDER".equals(cmd)) {
                    String push = pushBinderToLauncher();
                    writeResponse(client, push);
                    try {
                        client.close();
                    } catch (Exception ignored) {
                    }
                    client = null;
                    if (isDeadSystemPushReply(push)) {
                        exitDeadSystem("PUSH_BINDER", null);
                    }
                } else {
                    writeResponse(client, "ERR unknown\n");
                }
            } catch (Exception error) {
                System.err.println("vdagent ctl error: " + error.getMessage());
            } finally {
                if (client != null) {
                    try {
                        client.close();
                    } catch (Exception ignored) {
                    }
                }
            }
        }
    }

    private static void writeResponse(LocalSocket client, String resp) throws Exception {
        OutputStream out = client.getOutputStream();
        out.write(resp.getBytes(UTF8));
        try {
            client.shutdownOutput();
        } catch (Exception ignored) {
        }
    }

    private static int peerUid(LocalSocket client) {
        try {
            Credentials creds = client.getPeerCredentials();
            return creds == null ? -1 : creds.getUid();
        } catch (Exception ignored) {
            return -1;
        }
    }

    private static String readLine(InputStream in) throws Exception {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        while (buf.size() < 256) {
            int b = in.read();
            if (b < 0 || b == '\n') {
                break;
            }
            if (b != '\r') {
                buf.write(b);
            }
        }
        return new String(buf.toByteArray(), UTF8);
    }

    /**
     * Push IVdAgent to DCL provider and rootsvc provider. Success if either accepts
     * (both are attempted).
     */
    String pushBinderToLauncher() {
        String dcl = pushBinderToProvider(Protocol.VD_PROVIDER_AUTHORITY, Protocol.VD_PROVIDER_METHOD);
        String rootsvc = pushBinderToProvider(
                Protocol.ROOTSVC_PROVIDER_AUTHORITY, Protocol.ROOTSVC_REGISTER_METHOD);
        boolean dclOk = dcl != null && dcl.startsWith("OK");
        boolean rootsvcOk = rootsvc != null && rootsvc.startsWith("OK");
        System.err.println("vdagent pushBinder dcl=" + trimOneLine(dcl)
                + " rootsvc=" + trimOneLine(rootsvc));
        if (isDeadSystemPushReply(dcl) || isDeadSystemPushReply(rootsvc)) {
            if (isDeadSystemPushReply(rootsvc)) {
                return rootsvc.endsWith("\n") ? rootsvc : (rootsvc + "\n");
            }
            return dcl.endsWith("\n") ? dcl : (dcl + "\n");
        }
        if (dclOk || rootsvcOk) {
            return "OK\n";
        }
        if (rootsvc != null && rootsvc.startsWith("ERR")) {
            return rootsvc.endsWith("\n") ? rootsvc : (rootsvc + "\n");
        }
        if (dcl != null && dcl.startsWith("ERR")) {
            return dcl.endsWith("\n") ? dcl : (dcl + "\n");
        }
        return "ERR push_failed\n";
    }

    private static String trimOneLine(String s) {
        if (s == null) {
            return "null";
        }
        return s.trim().replace('\n', ' ');
    }

    private String pushBinderToProvider(String authority, String methodName) {
        Object iam = null;
        IBinder token = new Binder();
        boolean acquired = false;
        try {
            Class<?> amClass = Class.forName("android.app.ActivityManager");
            iam = amClass.getMethod("getService").invoke(null);
            if (iam == null) {
                return "ERR iam_null\n";
            }
            Object holder = invokeGetContentProviderExternal(iam, authority, token);
            if (holder == null) {
                return "ERR holder_null\n";
            }
            acquired = true;
            Field providerField = holder.getClass().getField("provider");
            providerField.setAccessible(true);
            Object provider = providerField.get(holder);
            if (provider == null) {
                return "ERR provider_null\n";
            }
            Bundle extras = new Bundle();
            extras.putBinder("vd_binder", agentBinder);
            extras.putInt("version", Protocol.VERSION);
            Bundle result = invokeContentProviderCall(provider, authority, methodName, extras);
            String status = result != null ? result.getString("status") : null;
            if ("ok".equals(status)) {
                return "OK\n";
            }
            String errCode = result != null ? result.getString("errorCode") : "null_result";
            String errMsg = result != null ? result.getString("message") : "";
            System.err.println("vdagent pushBinder rejected auth=" + authority
                    + ": " + errCode + " " + errMsg);
            return "ERR " + errCode + "\n";
        } catch (Throwable err) {
            Throwable root = unwrap(err);
            System.err.println("vdagent pushBinder exception auth=" + authority + ": " + root);
            if (DeadSystemCause.hasDeadBinderException(err) || DeadSystemCause.hasDeadBinderException(root)) {
                if (isSystemServerDead(err) || isSystemServerDead(root)) {
                    String name = DeadSystemCause.deadBinderSimpleName(err);
                    if (name == null) {
                        name = DeadSystemCause.deadBinderSimpleName(root);
                    }
                    if (name == null) {
                        name = "DeadObjectException";
                    }
                    return "ERR " + name + "\n";
                }
                return "ERR provider_dead\n";
            }
            return "ERR " + root.getClass().getSimpleName() + "\n";
        } finally {
            if (acquired && iam != null) {
                try {
                    invokeRemoveContentProviderExternal(iam, authority, token);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static Object invokeGetContentProviderExternal(Object iam, String authority, IBinder token)
            throws Exception {
        Class<?> iface;
        try {
            iface = Class.forName("android.app.IActivityManager");
        } catch (Throwable ignored) {
            iface = iam.getClass();
        }
        Method[] methods = iface.getMethods();
        for (Method m : methods) {
            if (!"getContentProviderExternal".equals(m.getName())) {
                continue;
            }
            Class<?>[] p = m.getParameterTypes();
            if (p.length == 3 && p[0] == String.class && p[1] == int.class && p[2] == IBinder.class) {
                m.setAccessible(true);
                return m.invoke(iam, authority, 0, token);
            }
            if (p.length == 4 && p[0] == String.class && p[1] == int.class && p[2] == IBinder.class
                    && p[3] == String.class) {
                m.setAccessible(true);
                return m.invoke(iam, authority, 0, token, "dclwm_vd");
            }
        }
        throw new NoSuchMethodException("IActivityManager.getContentProviderExternal");
    }

    private static void invokeRemoveContentProviderExternal(Object iam, String authority, IBinder token)
            throws Exception {
        Class<?> iface;
        try {
            iface = Class.forName("android.app.IActivityManager");
        } catch (Throwable ignored) {
            iface = iam.getClass();
        }
        for (Method m : iface.getMethods()) {
            if (!"removeContentProviderExternal".equals(m.getName())) {
                continue;
            }
            Class<?>[] p = m.getParameterTypes();
            if (p.length == 2 && p[0] == String.class && p[1] == IBinder.class) {
                m.setAccessible(true);
                m.invoke(iam, authority, token);
                return;
            }
        }
    }

    private static Bundle invokeContentProviderCall(
            Object provider,
            String authority,
            String methodName,
            Bundle extras) throws Exception {
        Class<?> iface;
        try {
            iface = Class.forName("android.content.IContentProvider");
        } catch (Throwable ignored) {
            iface = provider.getClass();
        }
        for (Method m : iface.getMethods()) {
            if (!"call".equals(m.getName())) {
                continue;
            }
            Class<?>[] p = m.getParameterTypes();
            if (p.length == 4
                    && p[0] == String.class && p[1] == String.class
                    && p[2] == String.class && p[3] == Bundle.class) {
                m.setAccessible(true);
                return (Bundle) m.invoke(provider, "android", methodName, null, extras);
            }
            if (p.length == 5
                    && p[0] == String.class && p[1] == String.class
                    && p[2] == String.class && p[3] == String.class && p[4] == Bundle.class) {
                m.setAccessible(true);
                return (Bundle) m.invoke(provider, "android", authority, methodName, null, extras);
            }
            if (p.length == 5
                    && p[1] == String.class && p[2] == String.class
                    && p[3] == String.class && p[4] == Bundle.class) {
                Object attrSource = buildAttributionSource(p[0]);
                if (attrSource != null) {
                    m.setAccessible(true);
                    return (Bundle) m.invoke(provider, attrSource, authority, methodName, null, extras);
                }
            }
        }
        throw new NoSuchMethodException("IContentProvider.call");
    }

    private static Object buildAttributionSource(Class<?> attrClass) {
        try {
            Class<?> builderCls = Class.forName("android.content.AttributionSource$Builder");
            Constructor<?> ctor = builderCls.getConstructor(int.class);
            Object builder = ctor.newInstance(SYSTEM_UID);
            Method setPkg = builderCls.getMethod("setPackageName", String.class);
            setPkg.invoke(builder, "android");
            Method build = builderCls.getMethod("build");
            Object result = build.invoke(builder);
            if (attrClass.isInstance(result)) {
                return result;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private OwnerState ownerLocked(int ownerUid) {
        OwnerState owner = owners.get(ownerUid);
        if (owner == null) {
            owner = new OwnerState(ownerUid);
            owners.put(ownerUid, owner);
        }
        return owner;
    }

    private int countActiveVirtualDisplaysLocked() {
        int n = 0;
        for (OwnerState owner : owners.values()) {
            for (int i = 0; i < MAX_SLOTS; i++) {
                if (owner.slots[i].virtualDisplay != null) {
                    n++;
                }
            }
        }
        return n;
    }

    private int attachSurface(
            int ownerUid,
            int slotIndex,
            IBinder clientToken,
            Surface surface,
            int width,
            int height,
            int densityDpi) {
        if (slotIndex < 0 || slotIndex >= MAX_SLOTS) {
            if (surface != null) {
                surface.release();
            }
            return -1;
        }
        int displayId;
        boolean newlyCreated = false;
        synchronized (lock) {
            OwnerState owner = ownerLocked(ownerUid);
            linkClientDeathLocked(owner, clientToken);
            SlotState slot = owner.slots[slotIndex];
            Surface prevSurface = slot.currentSurface;
            if (slot.virtualDisplay == null) {
                if (countActiveVirtualDisplaysLocked() >= Protocol.GLOBAL_VD_LIMIT) {
                    if (surface != null) {
                        surface.release();
                    }
                    System.err.println("vdagent global VD limit reached ("
                            + Protocol.GLOBAL_VD_LIMIT + ") uid=" + ownerUid
                            + " slot=" + slotIndex);
                    return -1;
                }
                VirtualDisplay created = createSystemVirtualDisplay(
                        slot.displayName, width, height, densityDpi, surface);
                if (created == null) {
                    if (surface != null) {
                        surface.release();
                    }
                    System.err.println("vdagent createVirtualDisplay failed uid=" + ownerUid
                            + " slot=" + slotIndex);
                    return -1;
                }
                slot.virtualDisplay = created;
                Display disp = created.getDisplay();
                slot.displayId = disp != null ? disp.getDisplayId() : -1;
                slot.width = width;
                slot.height = height;
                slot.densityDpi = densityDpi;
                slot.currentSurface = surface;
                displayId = slot.displayId;
                if (displayId > 0) {
                    displayOwners.put(displayId, ownerUid);
                }
                newlyCreated = true;
            } else {
                // Same UID already owns this slot — resize / replace surface; never steal.
                if (slot.width != width || slot.height != height || slot.densityDpi != densityDpi) {
                    try {
                        slot.virtualDisplay.resize(width, height, densityDpi);
                    } catch (Throwable err) {
                        System.err.println("vdagent resize failed uid=" + ownerUid
                                + " slot=" + slotIndex + ": " + unwrap(err));
                        exitIfSystemServerDead("attach_resize", err);
                    }
                    slot.width = width;
                    slot.height = height;
                    slot.densityDpi = densityDpi;
                }
                try {
                    slot.virtualDisplay.setSurface(surface);
                } catch (Throwable err) {
                    System.err.println("vdagent setSurface failed uid=" + ownerUid
                            + " slot=" + slotIndex + ": " + unwrap(err));
                    exitIfSystemServerDead("attach_setSurface", err);
                }
                slot.currentSurface = surface;
                if (prevSurface != null && prevSurface != surface) {
                    try {
                        prevSurface.release();
                    } catch (Throwable ignored) {
                    }
                }
                displayId = slot.displayId;
                if (displayId > 0) {
                    displayOwners.put(displayId, ownerUid);
                }
            }
        }
        if (displayId > 0) {
            Session.invalidateFocusTargetCache(displayId);
            if (newlyCreated) {
                Session.applyDontOverrideDisplayInfo(displayId);
                inputBridge.warmUp(displayId);
            }
            System.err.println("vdagent attachSurface uid=" + ownerUid + " slot=" + slotIndex
                    + " displayId=" + displayId + " " + width + "x" + height + "@" + densityDpi
                    + " newlyCreated=" + newlyCreated);
        }
        return displayId;
    }

    private boolean ownsSlot(int callingUid, int slotIndex) {
        if (slotIndex < 0 || slotIndex >= MAX_SLOTS) {
            return false;
        }
        synchronized (lock) {
            OwnerState owner = owners.get(callingUid);
            if (owner == null) {
                return false;
            }
            return owner.slots[slotIndex].virtualDisplay != null
                    || owner.slots[slotIndex].displayId > 0;
        }
    }

    private void setSurfaceNull(int ownerUid, int slotIndex) {
        if (slotIndex < 0 || slotIndex >= MAX_SLOTS) {
            return;
        }
        int displayId = -1;
        synchronized (lock) {
            OwnerState owner = owners.get(ownerUid);
            if (owner == null) {
                return;
            }
            SlotState slot = owner.slots[slotIndex];
            if (slot.virtualDisplay == null && slot.currentSurface == null) {
                return;
            }
            displayId = slot.displayId;
            detachSurfaceLocked(slot);
        }
        if (displayId > 0) {
            Session.invalidateFocusTargetCache(displayId);
        }
    }

    private void resizeSlot(int ownerUid, int slotIndex, int width, int height, int densityDpi) {
        if (slotIndex < 0 || slotIndex >= MAX_SLOTS) {
            return;
        }
        synchronized (lock) {
            OwnerState owner = owners.get(ownerUid);
            if (owner == null) {
                return;
            }
            SlotState slot = owner.slots[slotIndex];
            if (slot.virtualDisplay == null) {
                return;
            }
            if (slot.width == width && slot.height == height && slot.densityDpi == densityDpi) {
                return;
            }
            try {
                slot.virtualDisplay.resize(width, height, densityDpi);
                slot.width = width;
                slot.height = height;
                slot.densityDpi = densityDpi;
                System.err.println("vdagent resize uid=" + ownerUid + " slot=" + slotIndex
                        + " displayId=" + slot.displayId
                        + " -> " + width + "x" + height + "@" + densityDpi);
            } catch (Throwable err) {
                System.err.println("vdagent resize failed uid=" + ownerUid
                        + " slot=" + slotIndex + ": " + unwrap(err));
                exitIfSystemServerDead("resizeSlot", err);
            }
        }
    }

    private void releaseSlot(int ownerUid, int slotIndex) {
        if (slotIndex < 0 || slotIndex >= MAX_SLOTS) {
            return;
        }
        synchronized (lock) {
            OwnerState owner = owners.get(ownerUid);
            if (owner == null) {
                return;
            }
            releaseSlotLocked(owner.slots[slotIndex]);
        }
        System.err.println("vdagent releaseSlot uid=" + ownerUid + " slot=" + slotIndex);
    }

    /** RELEASE_ALL: only the calling UID's slots (not global). */
    private void releaseAllSlotsForUid(int ownerUid) {
        synchronized (lock) {
            OwnerState owner = owners.get(ownerUid);
            if (owner == null) {
                return;
            }
            unlinkClientDeathLocked(owner);
            for (int i = 0; i < MAX_SLOTS; i++) {
                releaseSlotLocked(owner.slots[i]);
            }
            owners.remove(ownerUid);
        }
        System.err.println("vdagent releaseAllSlots uid=" + ownerUid);
    }

    private void releaseSlotLocked(SlotState slot) {
        detachSurfaceLocked(slot);
        if (slot.displayId > 0) {
            inputBridge.evictDisplay(slot.displayId);
            Session.invalidateFocusTargetCache(slot.displayId);
            displayOwners.remove(slot.displayId);
        }
        if (slot.virtualDisplay != null) {
            try {
                slot.virtualDisplay.release();
            } catch (Throwable ignored) {
            }
            slot.virtualDisplay = null;
        }
        slot.displayId = -1;
        slot.width = 0;
        slot.height = 0;
        slot.densityDpi = 0;
    }

    private void onOwnerDied(int ownerUid) {
        System.err.println("vdagent client died uid=" + ownerUid + ", releasing owner slots");
        synchronized (lock) {
            onOwnerDiedLocked(ownerUid);
        }
    }

    /** Caller must hold {@link #lock}. */
    private void onOwnerDiedLocked(int ownerUid) {
        OwnerState owner = owners.get(ownerUid);
        if (owner == null) {
            return;
        }
        unlinkClientDeathLocked(owner);
        for (int i = 0; i < MAX_SLOTS; i++) {
            releaseSlotLocked(owner.slots[i]);
        }
        owners.remove(ownerUid);
    }

    private void detachSurfaceLocked(SlotState slot) {
        if (slot.virtualDisplay != null) {
            try {
                slot.virtualDisplay.setSurface(null);
            } catch (Throwable err) {
                System.err.println("vdagent setSurface(null) failed uid=" + slot.ownerUid
                        + " slot=" + slot.index + ": " + unwrap(err));
                exitIfSystemServerDead("setSurface_null", err);
            }
        }
        if (slot.currentSurface != null) {
            try {
                slot.currentSurface.release();
            } catch (Throwable ignored) {
            }
            slot.currentSurface = null;
        }
    }

    private void linkClientDeathLocked(OwnerState owner, IBinder token) {
        if (token == null || token == owner.linkedClientToken) {
            return;
        }
        unlinkClientDeathLocked(owner);
        final int ownerUid = owner.ownerUid;
        IBinder.DeathRecipient recipient = new IBinder.DeathRecipient() {
            @Override
            public void binderDied() {
                onOwnerDied(ownerUid);
            }
        };
        try {
            token.linkToDeath(recipient, 0);
            owner.linkedClientToken = token;
            owner.clientDeathRecipient = recipient;
        } catch (RemoteException dead) {
            System.err.println("vdagent client already dead uid=" + ownerUid);
            onOwnerDiedLocked(ownerUid);
        }
    }

    private void unlinkClientDeathLocked(OwnerState owner) {
        if (owner.linkedClientToken != null && owner.clientDeathRecipient != null) {
            try {
                owner.linkedClientToken.unlinkToDeath(owner.clientDeathRecipient, 0);
            } catch (Throwable ignored) {
            }
        }
        owner.linkedClientToken = null;
        owner.clientDeathRecipient = null;
    }

    private boolean ownsDisplay(int callingUid, int displayId) {
        if (callingUid == 0 || callingUid == SYSTEM_UID) {
            return true;
        }
        if (displayId <= 0) {
            return false;
        }
        synchronized (lock) {
            Integer owner = displayOwners.get(displayId);
            return owner != null && owner.intValue() == callingUid;
        }
    }

    private VirtualDisplay createSystemVirtualDisplay(
            String name,
            int width,
            int height,
            int densityDpi,
            Surface surface) {
        int fullFlags = VIRTUAL_DISPLAY_FLAG_PUBLIC
                | VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                | VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH;
        VirtualDisplay vd = tryCreateVirtualDisplayWithFlags(name, width, height, densityDpi, surface, fullFlags);
        if (vd != null) {
            return vd;
        }
        exitIfSystemServerDead("createVirtualDisplay", lastCreateError);
        int fallbackFlags = VIRTUAL_DISPLAY_FLAG_PUBLIC | VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY;
        return tryCreateVirtualDisplayWithFlags(name, width, height, densityDpi, surface, fallbackFlags);
    }

    private volatile Throwable lastCreateError;

    private VirtualDisplay tryCreateVirtualDisplayWithFlags(
            String name,
            int width,
            int height,
            int densityDpi,
            Surface surface,
            int flags) {
        lastCreateError = null;
        try {
            Class<?> dmgClass = Class.forName("android.hardware.display.DisplayManagerGlobal");
            Object dmg = dmgClass.getMethod("getInstance").invoke(null);
            if (dmg == null) {
                return null;
            }
            // Android 8.1 / 9 / 10 signature
            for (Method m : dmgClass.getMethods()) {
                if (!"createVirtualDisplay".equals(m.getName())) {
                    continue;
                }
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 11
                        && p[0] == Context.class
                        && p[1] == MediaProjection.class
                        && p[2] == String.class
                        && p[3] == int.class && p[4] == int.class && p[5] == int.class
                        && p[6] == Surface.class
                        && p[7] == int.class
                        && p[8] == VirtualDisplay.Callback.class
                        && p[9] == Handler.class
                        && p[10] == String.class) {
                    m.setAccessible(true);
                    return (VirtualDisplay) m.invoke(
                            dmg,
                            androidPackageContext,
                            null,
                            name,
                            width,
                            height,
                            densityDpi,
                            surface,
                            flags,
                            null,
                            mainHandler,
                            null);
                }
            }
            // Android 11+ VirtualDisplayConfig signature fallback
            Class<?> configClass = Class.forName("android.hardware.display.VirtualDisplayConfig");
            Class<?> builderClass = Class.forName("android.hardware.display.VirtualDisplayConfig$Builder");
            Constructor<?> builderCtor = builderClass.getConstructor(String.class, int.class, int.class, int.class);
            Object builder = builderCtor.newInstance(name, width, height, densityDpi);
            builderClass.getMethod("setFlags", int.class).invoke(builder, flags);
            builderClass.getMethod("setSurface", Surface.class).invoke(builder, surface);
            Object config = builderClass.getMethod("build").invoke(builder);
            for (Method m : dmgClass.getMethods()) {
                if (!"createVirtualDisplay".equals(m.getName())) {
                    continue;
                }
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 5
                        && p[0] == Context.class && p[1] == MediaProjection.class
                        && p[2] == configClass && p[3] == VirtualDisplay.Callback.class
                        && p[4] == Handler.class) {
                    m.setAccessible(true);
                    return (VirtualDisplay) m.invoke(dmg, androidPackageContext, null, config, null, mainHandler);
                }
                if (p.length == 6
                        && p[0] == Context.class && p[1] == MediaProjection.class
                        && p[2] == configClass && p[3] == VirtualDisplay.Callback.class
                        && p[4] == Handler.class && p[5] == Context.class) {
                    m.setAccessible(true);
                    return (VirtualDisplay) m.invoke(dmg, androidPackageContext, null, config, null, mainHandler, null);
                }
            }
        } catch (Throwable err) {
            lastCreateError = err;
            System.err.println("vdagent createVirtualDisplay flags=" + flags + " failed: " + unwrap(err));
        }
        return null;
    }

    static boolean isSystemServerDead(Throwable err) {
        return DeadSystemCause.isSystemServerDead(err, pingActivityManager());
    }

    private static Boolean pingActivityManager() {
        try {
            Class<?> amClass = Class.forName("android.app.ActivityManager");
            Object iam = amClass.getMethod("getService").invoke(null);
            if (iam == null) {
                return null;
            }
            IBinder binder;
            if (iam instanceof IBinder) {
                binder = (IBinder) iam;
            } else {
                Method asBinder = iam.getClass().getMethod("asBinder");
                Object raw = asBinder.invoke(iam);
                if (!(raw instanceof IBinder)) {
                    return null;
                }
                binder = (IBinder) raw;
            }
            return Boolean.valueOf(binder.pingBinder());
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isDeadSystemPushReply(String reply) {
        if (reply == null) {
            return false;
        }
        String trimmed = reply.trim();
        return "ERR DeadObjectException".equals(trimmed)
                || "ERR DeadSystemException".equals(trimmed);
    }

    private static void exitIfSystemServerDead(String where, Throwable err) {
        if (err != null && isSystemServerDead(err)) {
            exitDeadSystem(where, err);
        }
    }

    private static void exitDeadSystem(String where, Throwable err) {
        System.err.println("vdagent exit reason=dead_system_binder where=" + where
                + (err == null ? "" : (": " + unwrap(err))));
        System.err.flush();
        System.exit(10);
    }

    private boolean isAllowedBinderCaller(int callingUid) {
        if (callingUid == 0 || callingUid == SYSTEM_UID) {
            return true;
        }
        int cached = cachedLauncherUid;
        if (cached >= 0 && callingUid == cached) {
            return true;
        }
        String[] pkgs = packagesForUid(callingUid);
        if (pkgs == null || pkgs.length == 0) {
            return false;
        }
        // Prefer vd.use when present in Allowlist caps.
        if (Allowlist.allows(Arrays.asList(pkgs), RootSvcProtocol.CMD_VD_USE)) {
            return true;
        }
        for (int i = 0; i < pkgs.length; i++) {
            String pkg = pkgs[i];
            if (Protocol.LAUNCHER_PACKAGE.equals(pkg) || Allowlist.PKG_DCL.equals(pkg)) {
                cachedLauncherUid = callingUid;
                return true;
            }
            // Interim: known packages with wm.list until vd.use is added to Allowlist profiles.
            if (Allowlist.isKnownPackage(pkg)
                    && Allowlist.allows(
                            Collections.singletonList(pkg), RootSvcProtocol.CMD_WM_LIST)) {
                return true;
            }
        }
        return false;
    }

    private static String[] packagesForUid(int uid) {
        try {
            Class<?> appGlobals = Class.forName("android.app.AppGlobals");
            Object pm = appGlobals.getMethod("getPackageManager").invoke(null);
            if (pm == null) {
                return null;
            }
            Method getPkgs = pm.getClass().getMethod("getPackagesForUid", int.class);
            getPkgs.setAccessible(true);
            return (String[]) getPkgs.invoke(pm, uid);
        } catch (Throwable err) {
            System.err.println("vdagent caller uid check failed: " + unwrap(err));
            return null;
        }
    }

    private final class VdAgentBinder extends Binder {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == INTERFACE_TRANSACTION) {
                if (reply != null) {
                    reply.writeString(Protocol.VD_BINDER_DESCRIPTOR);
                }
                return true;
            }
            int callingUid = Binder.getCallingUid();
            if (!isAllowedBinderCaller(callingUid)) {
                throw new SecurityException("Unauthorized caller uid=" + callingUid);
            }
            switch (code) {
                case Protocol.VD_TX_PING: {
                    data.enforceInterface(Protocol.VD_BINDER_DESCRIPTOR);
                    if (reply != null) {
                        reply.writeNoException();
                        reply.writeInt(Protocol.VERSION);
                    }
                    return true;
                }
                case Protocol.VD_TX_ATTACH_SURFACE: {
                    data.enforceInterface(Protocol.VD_BINDER_DESCRIPTOR);
                    int slot = data.readInt();
                    IBinder clientToken = data.readStrongBinder();
                    Surface surface = data.readInt() != 0 ? Surface.CREATOR.createFromParcel(data) : null;
                    int width = data.readInt();
                    int height = data.readInt();
                    int densityDpi = data.readInt();
                    int displayId = attachSurface(
                            callingUid, slot, clientToken, surface, width, height, densityDpi);
                    if (reply != null) {
                        reply.writeNoException();
                        reply.writeInt(displayId);
                    }
                    return true;
                }
                case Protocol.VD_TX_SET_SURFACE_NULL: {
                    data.enforceInterface(Protocol.VD_BINDER_DESCRIPTOR);
                    int slot = data.readInt();
                    if (ownsSlot(callingUid, slot)) {
                        setSurfaceNull(callingUid, slot);
                    }
                    if (reply != null) {
                        reply.writeNoException();
                    }
                    return true;
                }
                case Protocol.VD_TX_RESIZE: {
                    data.enforceInterface(Protocol.VD_BINDER_DESCRIPTOR);
                    int slot = data.readInt();
                    int width = data.readInt();
                    int height = data.readInt();
                    int densityDpi = data.readInt();
                    if (ownsSlot(callingUid, slot)) {
                        resizeSlot(callingUid, slot, width, height, densityDpi);
                    }
                    if (reply != null) {
                        reply.writeNoException();
                    }
                    return true;
                }
                case Protocol.VD_TX_RELEASE_SLOT: {
                    data.enforceInterface(Protocol.VD_BINDER_DESCRIPTOR);
                    int slot = data.readInt();
                    if (ownsSlot(callingUid, slot)) {
                        releaseSlot(callingUid, slot);
                    }
                    if (reply != null) {
                        reply.writeNoException();
                    }
                    return true;
                }
                case Protocol.VD_TX_RELEASE_ALL: {
                    data.enforceInterface(Protocol.VD_BINDER_DESCRIPTOR);
                    releaseAllSlotsForUid(callingUid);
                    if (reply != null) {
                        reply.writeNoException();
                    }
                    return true;
                }
                case Protocol.VD_TX_FORWARD_MOTION: {
                    data.enforceInterface(Protocol.VD_BINDER_DESCRIPTOR);
                    int displayId = data.readInt();
                    int action = data.readInt();
                    long downTime = data.readLong();
                    long eventTime = data.readLong();
                    int metaState = data.readInt();
                    int pointerCount = data.readInt();
                    boolean ok = false;
                    boolean allowed = ownsDisplay(callingUid, displayId);
                    if (displayId > 0 && pointerCount > 0 && pointerCount <= MAX_POINTERS) {
                        MotionScratch scratch = motionScratch.get();
                        int actionMasked = action & MotionEvent.ACTION_MASK;
                        boolean isRelease = actionMasked == MotionEvent.ACTION_UP
                                || actionMasked == MotionEvent.ACTION_POINTER_UP
                                || actionMasked == MotionEvent.ACTION_CANCEL;
                        for (int i = 0; i < pointerCount; i++) {
                            scratch.props[i].clear();
                            scratch.props[i].id = data.readInt();
                            scratch.props[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
                            scratch.coords[i].clear();
                            scratch.coords[i].x = data.readFloat();
                            scratch.coords[i].y = data.readFloat();
                            float p = data.readFloat();
                            float sz = data.readFloat();
                            scratch.coords[i].pressure = (!isRelease && p <= 0.0f) ? 1.0f : p;
                            scratch.coords[i].size = sz;
                        }
                        if (allowed) {
                            MotionEvent ev = MotionEvent.obtain(
                                    downTime,
                                    eventTime,
                                    action,
                                    pointerCount,
                                    scratch.props,
                                    scratch.coords,
                                    metaState,
                                    0,
                                    1.0f,
                                    1.0f,
                                    0,
                                    0,
                                    InputDevice.SOURCE_TOUCHSCREEN,
                                    0);
                            try {
                                ok = inputBridge.forwardEvent(displayId, ev);
                                if (actionMasked == MotionEvent.ACTION_DOWN) {
                                    System.err.println("vdagent motion DOWN display=" + displayId
                                            + " x=" + scratch.coords[0].x
                                            + " y=" + scratch.coords[0].y + " ok=" + ok);
                                }
                            } finally {
                                ev.recycle();
                            }
                        }
                    } else if (pointerCount > MAX_POINTERS) {
                        // Drain unexpected oversized payloads best-effort (protocol max is 10).
                        for (int i = 0; i < pointerCount && i < 64; i++) {
                            data.readInt();
                            data.readFloat();
                            data.readFloat();
                            data.readFloat();
                            data.readFloat();
                        }
                    }
                    if ((flags & IBinder.FLAG_ONEWAY) == 0 && reply != null) {
                        reply.writeNoException();
                        reply.writeInt(ok ? 1 : 0);
                    }
                    return true;
                }
                case Protocol.VD_TX_FORWARD_KEY: {
                    data.enforceInterface(Protocol.VD_BINDER_DESCRIPTOR);
                    int displayId = data.readInt();
                    int keyCode = data.readInt();
                    boolean ok = false;
                    if (ownsDisplay(callingUid, displayId)) {
                        ok = inputBridge.sendKey(displayId, keyCode);
                        System.err.println("vdagent key display=" + displayId
                                + " code=" + keyCode + " ok=" + ok);
                    }
                    if ((flags & IBinder.FLAG_ONEWAY) == 0 && reply != null) {
                        reply.writeNoException();
                        reply.writeInt(ok ? 1 : 0);
                    }
                    return true;
                }
                case Protocol.VD_TX_FOCUS_DISPLAY: {
                    data.enforceInterface(Protocol.VD_BINDER_DESCRIPTOR);
                    int displayId = data.readInt();
                    int focusFlags = data.dataAvail() > 0 ? data.readInt() : 0;
                    boolean allowCache = (focusFlags & 1) == 0;
                    Session.FocusResult res;
                    if (ownsDisplay(callingUid, displayId)) {
                        res = Session.focusDisplayWithDetails(displayId, allowCache);
                        System.err.println("vdagent focusDisplay display=" + displayId
                                + " ok=" + res.ok + " " + res.details);
                    } else {
                        res = new Session.FocusResult(false, "forbidden");
                    }
                    if ((flags & IBinder.FLAG_ONEWAY) == 0 && reply != null) {
                        reply.writeNoException();
                        reply.writeInt(res.ok ? 1 : 0);
                        reply.writeString(res.details);
                    }
                    return true;
                }
                default:
                    return super.onTransact(code, data, reply, flags);
            }
        }
    }

    private static Throwable unwrap(Throwable err) {
        Throwable cur = err;
        for (int i = 0; i < 8 && cur instanceof java.lang.reflect.InvocationTargetException
                && cur.getCause() != null && cur.getCause() != cur; i++) {
            cur = cur.getCause();
        }
        return cur;
    }
}
