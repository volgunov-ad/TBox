package vad.dashing.tbox.radio;

import android.content.Context;
import android.hardware.radio.ProgramSelector;
import android.hardware.radio.RadioManager;
import android.hardware.radio.RadioMetadata;
import android.hardware.radio.RadioTuner;
import android.media.AudioManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Privileged A9 FM/AM helper. Started as root (rootsvc) or shell (ADB): both uids
 * may call Broadcast Radio. TBox itself is denied ACCESS_BROADCAST_RADIO.
 *
 * Listens on 127.0.0.1:8771. Band 0 AM / 1 FM, frequency in kHz.
 */
public final class A9RadioHalMain {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int PORT = 8771;
    private static final int BAND_AM = 0;
    private static final int BAND_FM = 1;

    private final Object lock = new Object();
    private Context appContext;
    private AudioManager audioManager;
    private Object carAudioManager;
    private Object audioPatch;
    private boolean configured;
    private RadioManager radioManager;
    private RadioTuner tuner;
    private HandlerThread callbackThread;
    private int moduleId = -1;
    private int band = BAND_FM;
    private int frequencyKhz;
    private boolean muted = true;
    private String stationName;
    private String lastError = "not opened";

    public static void main(String[] args) {
        Looper.prepareMainLooper();
        final A9RadioHalMain helper = new A9RadioHalMain();
        Thread accept = new Thread(new Runnable() {
            @Override
            public void run() {
                helper.serve();
            }
        }, "a9radio-accept");
        accept.setDaemon(true);
        accept.start();
        Looper.loop();
    }

    private void serve() {
        ServerSocket server;
        try {
            server = new ServerSocket(PORT, 4, InetAddress.getByName("127.0.0.1"));
        } catch (Exception error) {
            System.err.println("a9radio bind " + error.getMessage());
            System.exit(1);
            return;
        }
        System.err.println("a9radio listening uid=" + android.os.Process.myUid());
        while (true) {
            try {
                final Socket client = server.accept();
                Thread worker = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        handleClient(client);
                    }
                }, "a9radio-client");
                worker.setDaemon(true);
                worker.start();
            } catch (Exception error) {
                System.err.println("a9radio accept " + error.getMessage());
            }
        }
    }

    private void handleClient(Socket client) {
        try {
            client.setSoTimeout(8_000);
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(client.getInputStream(), UTF8));
            OutputStreamWriter writer = new OutputStreamWriter(client.getOutputStream(), UTF8);
            String line = reader.readLine();
            String reply = dispatchOnMain(line == null ? "" : line.trim());
            writer.write(reply);
            writer.write('\n');
            writer.flush();
        } catch (Exception ignored) {
        } finally {
            try {
                client.close();
            } catch (Exception ignored) {
            }
        }
    }

    private String dispatchOnMain(final String line) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return dispatch(line);
        }
        final String[] reply = new String[1];
        final CountDownLatch done = new CountDownLatch(1);
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                reply[0] = dispatch(line);
                done.countDown();
            }
        });
        try {
            if (!done.await(6, TimeUnit.SECONDS)) {
                return "ERR timeout";
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return "ERR interrupted";
        }
        return reply[0] == null ? "ERR timeout" : reply[0];
    }

    private String dispatch(String line) {
        if (line.equals("PING")) {
            return "OK pong=1";
        }
        if (line.equals("CLOSE")) {
            synchronized (lock) {
                closeTunerLocked();
            }
            return "OK closed=1";
        }
        if (line.equals("SNAPSHOT")) {
            synchronized (lock) {
                ensureTunerLocked();
                refreshLocked();
                return snapshotLineLocked();
            }
        }
        if (line.startsWith("MUTE ")) {
            boolean wantMute = line.endsWith("1");
            synchronized (lock) {
                if (!ensureTunerLocked()) {
                    return snapshotLineLocked();
                }
                try {
                    setAudibleLocked(!wantMute);
                    lastError = null;
                } catch (Throwable error) {
                    lastError = "mute " + error.getMessage();
                }
                refreshLocked();
                return snapshotLineLocked();
            }
        }
        if (line.startsWith("SEEK ")) {
            boolean next = line.endsWith("1");
            synchronized (lock) {
                if (!ensureTunerLocked()) {
                    return snapshotLineLocked();
                }
                try {
                    ensureConfiguredLocked();
                    int before = frequencyKhz;
                    tuner.scan(next ? RadioTuner.DIRECTION_UP : RadioTuner.DIRECTION_DOWN, true);
                    waitForProgramLocked(before, 2_500);
                    lastError = null;
                } catch (Throwable error) {
                    lastError = "seek " + error.getMessage();
                }
                refreshLocked();
                return snapshotLineLocked();
            }
        }
        if (line.startsWith("BAND ")) {
            int target = line.endsWith("0") ? BAND_AM : BAND_FM;
            synchronized (lock) {
                if (!ensureTunerLocked()) {
                    return snapshotLineLocked();
                }
                try {
                    int freq = target == BAND_AM ? 531 : 87500;
                    configureBandLocked(target);
                    tuner.tune(ProgramSelector.createAmFmSelector(target, freq));
                    band = target;
                    frequencyKhz = freq;
                    waitForProgramLocked(0, 1_500);
                    lastError = null;
                } catch (Throwable error) {
                    lastError = "band " + error.getMessage();
                }
                refreshLocked();
                return snapshotLineLocked();
            }
        }
        return "ERR unknown command";
    }

    private boolean ensureTunerLocked() {
        if (tuner != null) {
            return true;
        }
        try {
            if (appContext == null) {
                appContext = systemContext();
            }
            if (radioManager == null) {
                radioManager = new RadioManager(appContext);
            }
            if (audioManager == null) {
                audioManager = (AudioManager) appContext.getSystemService(Context.AUDIO_SERVICE);
            }
            List<RadioManager.ModuleProperties> modules = new ArrayList<RadioManager.ModuleProperties>();
            int listed = radioManager.listModules(modules);
            if (listed != RadioManager.STATUS_OK || modules.isEmpty()) {
                lastError = "no radio modules";
                return false;
            }
            RadioManager.ModuleProperties chosen = pickModule(modules);
            moduleId = chosen.getId();
            if (callbackThread == null) {
                callbackThread = new HandlerThread("a9radio-cb");
                callbackThread.start();
            }
            tuner = radioManager.openTuner(
                    moduleId,
                    null,
                    true,
                    new RadioTuner.Callback() {
                        @Override
                        public void onProgramInfoChanged(RadioManager.ProgramInfo info) {
                            synchronized (lock) {
                                applyProgramLocked(info);
                            }
                        }

                        @Override
                        public void onConfigurationChanged(RadioManager.BandConfig config) {
                            synchronized (lock) {
                                configured = true;
                            }
                        }

                        @Override
                        public void onError(int status) {
                            synchronized (lock) {
                                lastError = "tuner status " + status;
                            }
                        }
                    },
                    new Handler(callbackThread.getLooper()));
            if (tuner == null) {
                lastError = "openTuner failed";
                return false;
            }
            lastError = null;
            configureBandLocked(BAND_FM);
            if (frequencyKhz <= 0) {
                tuner.tune(ProgramSelector.createAmFmSelector(BAND_FM, 87500));
                frequencyKhz = 87500;
                band = BAND_FM;
            }
            refreshLocked();
            return true;
        } catch (Throwable error) {
            error.printStackTrace();
            lastError = describe(error);
            closeTunerLocked();
            return false;
        }
    }

    private static RadioManager.ModuleProperties pickModule(
            List<RadioManager.ModuleProperties> modules) {
        RadioManager.ModuleProperties fallback = modules.get(0);
        for (int i = 0; i < modules.size(); i++) {
            RadioManager.ModuleProperties module = modules.get(i);
            String name = (module.getServiceName() + " " + module.getImplementor())
                    .toLowerCase(Locale.US);
            if (name.contains("mock") || name.contains("dummy") || name.contains("satellite")) {
                continue;
            }
            return module;
        }
        return fallback;
    }

    private void refreshLocked() {
        if (tuner == null) {
            return;
        }
        try {
            RadioManager.ProgramInfo[] info = new RadioManager.ProgramInfo[1];
            int status = tuner.getProgramInformation(info);
            if (status == RadioManager.STATUS_OK && info[0] != null) {
                applyProgramLocked(info[0]);
            }
        } catch (Throwable ignored) {
        }
    }

    private void ensureConfiguredLocked() throws Exception {
        if (!configured) {
            configureBandLocked(band);
        }
    }

    private void configureBandLocked(int targetBand) throws Exception {
        RadioManager.BandConfig config = bandConfig(targetBand);
        configured = false;
        tuner.setConfiguration(config);
        band = targetBand;
        long deadline = System.currentTimeMillis() + 800;
        while (!configured && System.currentTimeMillis() < deadline) {
            lock.wait(50);
        }
        configured = true;
    }

    private static RadioManager.BandConfig bandConfig(int targetBand) throws Exception {
        if (targetBand == BAND_AM) {
            Class<?> descClass = Class.forName("android.hardware.radio.RadioManager$AmBandDescriptor");
            Object descriptor = descClass
                    .getConstructor(
                            int.class, int.class, int.class, int.class, int.class, boolean.class)
                    .newInstance(0, BAND_AM, 531, 1629, 9, false);
            Class<?> configClass = Class.forName("android.hardware.radio.RadioManager$AmBandConfig");
            return (RadioManager.BandConfig) configClass.getConstructor(descClass).newInstance(descriptor);
        }
        Class<?> descClass = Class.forName("android.hardware.radio.RadioManager$FmBandDescriptor");
        Object descriptor = descClass
                .getConstructor(
                        int.class, int.class, int.class, int.class, int.class,
                        boolean.class, boolean.class, boolean.class, boolean.class, boolean.class)
                .newInstance(0, BAND_FM, 87500, 108000, 50, true, false, false, false, false);
        Class<?> configClass = Class.forName("android.hardware.radio.RadioManager$FmBandConfig");
        return (RadioManager.BandConfig) configClass.getConstructor(descClass).newInstance(descriptor);
    }

    private void waitForProgramLocked(int previousKhz, int timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            refreshProgramLocked();
            if (frequencyKhz > 0 && frequencyKhz != previousKhz) {
                return;
            }
            try {
                lock.wait(100);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        refreshProgramLocked();
    }

    private void refreshProgramLocked() {
        try {
            RadioManager.ProgramInfo[] info = new RadioManager.ProgramInfo[1];
            int status = tuner.getProgramInformation(info);
            if (status == RadioManager.STATUS_OK && info[0] != null) {
                applyProgramLocked(info[0]);
            }
        } catch (Throwable ignored) {
        }
    }

    private void applyProgramLocked(RadioManager.ProgramInfo info) {
        if (info == null) {
            return;
        }
        int channel = info.getChannel();
        if (channel > 0) {
            frequencyKhz = channel;
            band = channel <= 1710 ? BAND_AM : BAND_FM;
        }
        try {
            RadioMetadata metadata = info.getMetadata();
            if (metadata != null) {
                String ps = metadata.getString(RadioMetadata.METADATA_KEY_RDS_PS);
                if (ps != null && ps.trim().length() > 0) {
                    stationName = ps.trim();
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private String snapshotLineLocked() {
        if (tuner == null) {
            String reason = lastError == null ? "unavailable" : lastError.replace(' ', '_');
            if (reason.length() > 180) {
                reason = reason.substring(0, 180);
            }
            return "ERR " + reason;
        }
        String name = stationName == null || stationName.length() == 0
                ? "-"
                : stationName.replace(' ', '_');
        return "OK available=1 band=" + band
                + " freq=" + frequencyKhz
                + " muted=" + (muted ? 1 : 0)
                + " name=" + name;
    }

    private void setAudibleLocked(boolean audible) throws Exception {
        if (audible) {
            requestFocusLocked();
            openAudioPatchLocked();
            muted = false;
        } else {
            releaseAudioPatchLocked();
            muted = true;
        }
    }

    private void requestFocusLocked() {
        if (audioManager == null) {
            return;
        }
        audioManager.requestAudioFocus(
                null,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN);
    }

    private void openAudioPatchLocked() throws Exception {
        if (audioPatch != null) {
            return;
        }
        Object manager = carAudioManager();
        if (manager == null) {
            return;
        }
        Method create = manager.getClass().getMethod(
                "createAudioPatch", String.class, int.class, int.class);
        audioPatch = create.invoke(manager, "", 1, 1);
    }

    private void releaseAudioPatchLocked() {
        if (audioPatch == null || carAudioManager == null) {
            audioPatch = null;
            return;
        }
        try {
            Method release = carAudioManager.getClass().getMethod(
                    "releaseAudioPatch", audioPatch.getClass());
            release.invoke(carAudioManager, audioPatch);
        } catch (Throwable ignored) {
        }
        audioPatch = null;
    }

    private Object carAudioManager() {
        if (carAudioManager != null) {
            return carAudioManager;
        }
        String[] audioClasses = {
                "com.wt.media.WtAudio",
                "com.wt.media.client.WtAudio",
        };
        for (int i = 0; i < audioClasses.length; i++) {
            try {
                Class<?> wtAudio = Class.forName(audioClasses[i]);
                Method getter;
                try {
                    getter = wtAudio.getMethod("getWtAudioManager", Context.class);
                } catch (NoSuchMethodException missing) {
                    getter = wtAudio.getMethod("createWtAudioManager", Context.class);
                }
                Object manager = getter.invoke(null, appContext);
                if (manager != null) {
                    carAudioManager = manager;
                    return manager;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private void closeTunerLocked() {
        releaseAudioPatchLocked();
        configured = false;
        if (tuner != null) {
            try {
                tuner.close();
            } catch (Throwable ignored) {
            }
            tuner = null;
        }
    }

    private static String describe(Throwable error) {
        StringBuilder text = new StringBuilder();
        Throwable current = error;
        int depth = 0;
        while (current != null && depth < 5) {
            if (depth > 0) {
                text.append('/');
            }
            text.append(current.getClass().getSimpleName());
            String message = current.getMessage();
            if (message != null && message.length() > 0) {
                text.append('_').append(message.replace(' ', '_').replace('\n', '_'));
            }
            current = current.getCause();
            depth++;
        }
        return text.toString();
    }

    private static Context systemContext() throws Exception {
        Class<?> atClass = Class.forName("android.app.ActivityThread");
        Method systemMain = atClass.getMethod("systemMain");
        Object thread = systemMain.invoke(null);
        return (Context) atClass.getMethod("getSystemContext").invoke(thread);
    }
}
