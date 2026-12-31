package vad.dashing.rootsvc.daemon;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.Charset;

import vad.dashing.dclwm.Protocol;
import vad.dashing.rootsvc.policy.FrameworkWatchState;

/** Marker that VdAgent was needed in this kernel boot. */
public final class VdWanted {
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private VdWanted() {
    }

    public static void markWanted() {
        String bootId = ProcFs.readBootId();
        if (bootId.length() == 0) {
            return;
        }
        File file = new File(Protocol.VD_WANTED_FILE);
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(file);
            out.write(bootId.getBytes(UTF8));
            out.write('\n');
            out.flush();
            file.setReadable(true, false);
        } catch (Exception error) {
            ServiceLog.warn("vd wanted write " + error.getMessage());
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    public static boolean isWantedThisBoot() {
        File file = new File(Protocol.VD_WANTED_FILE);
        if (!file.isFile()) {
            return false;
        }
        String marker = ProcFs.readSmall(file, 128);
        return FrameworkWatchState.wantedForBoot(marker, ProcFs.readBootId());
    }
}
