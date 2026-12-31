package vad.dashing.rootsvc.daemon;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import vad.dashing.rootsvc.policy.ProcIdentity;

/** {@code /proc} helpers for PID identity and VdAgent cmdline checks. */
public final class ProcFs {
    private ProcFs() {
    }

    public static ProcIdentity readIdentity(int pid) {
        if (pid <= 0) {
            return null;
        }
        String stat = readSmall(new File("/proc/" + pid + "/stat"), 1024);
        if (stat.length() == 0) {
            return null;
        }
        long start = ProcIdentity.parseStarttime(stat);
        int parsedPid = ProcIdentity.parsePid(stat);
        if (start < 0L || parsedPid != pid) {
            return null;
        }
        return new ProcIdentity(pid, start);
    }

    public static byte[] readCmdline(int pid) {
        return readBytes(new File("/proc/" + pid + "/cmdline"), 4096);
    }

    public static boolean processAlive(int pid) {
        return pid > 0 && new File("/proc/" + pid).exists();
    }

    public static int findPidByCmdlineArg(String exactArg) {
        File proc = new File("/proc");
        File[] entries = proc.listFiles();
        if (entries == null) {
            return -1;
        }
        for (int i = 0; i < entries.length; i++) {
            File entry = entries[i];
            int pid;
            try {
                pid = Integer.parseInt(entry.getName());
            } catch (NumberFormatException ignored) {
                continue;
            }
            byte[] cmdline = readCmdline(pid);
            if (ProcIdentity.cmdlineHasExactArg(cmdline, exactArg)) {
                return pid;
            }
        }
        return -1;
    }

    public static String readBootId() {
        return readSmall(new File("/proc/sys/kernel/random/boot_id"), 128).trim();
    }

    public static String readSmall(File file, int limit) {
        byte[] raw = readBytes(file, limit);
        if (raw.length == 0) {
            return "";
        }
        return new String(raw, java.nio.charset.Charset.forName("UTF-8"));
    }

    public static byte[] readBytes(File file, int limit) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(file);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[256];
            int n;
            while ((n = in.read(chunk)) > 0) {
                int room = limit - buf.size();
                if (room <= 0) {
                    break;
                }
                buf.write(chunk, 0, Math.min(n, room));
            }
            return buf.toByteArray();
        } catch (Exception ignored) {
            return new byte[0];
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
        }
    }
}
