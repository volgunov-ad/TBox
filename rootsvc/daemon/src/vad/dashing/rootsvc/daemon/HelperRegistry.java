package vad.dashing.rootsvc.daemon;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import vad.dashing.rootsvc.client.RootSvcProtocol;

/**
 * Tracks long-lived helpers started via {@code helper.ensure} (camd_grab, dclwm, …).
 */
public final class HelperRegistry {
    private final Map<String, Helper> helpers = new HashMap<String, Helper>();

    public synchronized JSONObject ensure(JSONObject args) throws Exception {
        if (args == null) {
            return ServiceMain.errorJson(null, RootSvcProtocol.ERR_BAD_ARGS, "args");
        }
        String name = args.optString("name", "");
        String path = args.optString("path", "");
        String sha256 = args.optString("sha256", "").toLowerCase(Locale.US);
        String version = args.optString("version", "");
        String kind = args.optString("kind", "exec"); // exec | dex
        String mainClass = args.optString("mainClass", "");
        if (!safeName(name) || path.length() == 0 || sha256.length() != 64) {
            return ServiceMain.errorJson(null, RootSvcProtocol.ERR_BAD_ARGS, "name/path/sha256");
        }
        File src = new File(path);
        if (!src.isFile()) {
            return ServiceMain.errorJson(null, RootSvcProtocol.ERR_BAD_ARGS, "missing path");
        }
        String actual = sha256(src);
        if (!sha256.equals(actual)) {
            return ServiceMain.errorJson(null, RootSvcProtocol.ERR_BAD_ARGS, "sha256 mismatch");
        }
        File destDir = new File(RootSvcProtocol.HELPERS_DIR);
        if (!destDir.exists() && !destDir.mkdirs()) {
            return ServiceMain.errorJson(null, RootSvcProtocol.ERR_FAILED, "mkdir helpers");
        }
        chmod(destDir.getAbsolutePath(), "711");
        File dest = new File(destDir, name);
        File verFile = new File(destDir, name + ".ver");
        Helper existing = helpers.get(name);
        boolean needStart = existing == null || !existing.alive()
                || !version.equals(read(verFile))
                || !dest.isFile();
        if (needStart) {
            if ("dex".equals(kind) && mainClass.length() == 0) {
                return ServiceMain.errorJson(null, RootSvcProtocol.ERR_BAD_ARGS, "mainClass");
            }
            stopOld(existing, dest.getAbsolutePath(), name, "dex".equals(kind) ? mainClass : "");
            copy(src, dest);
            dest.setExecutable(true, false);
            write(verFile, version);
            chmod(verFile.getAbsolutePath(), "644");
            Process process;
            File logFile = new File(RootSvcProtocol.HELPERS_DIR + "/" + name + ".log");
            if ("dex".equals(kind)) {
                ProcessBuilder pb = new ProcessBuilder(
                        "/system/bin/app_process",
                        "/system/bin",
                        mainClass);
                pb.environment().put("CLASSPATH", dest.getAbsolutePath());
                pb.redirectErrorStream(true);
                pb.redirectOutput(logFile);
                process = pb.start();
            } else {
                ProcessBuilder pb = new ProcessBuilder(dest.getAbsolutePath());
                pb.redirectErrorStream(true);
                pb.redirectOutput(logFile);
                process = pb.start();
            }
            // Same as helpers/*.ver: world-readable for camd / camdbench without su.
            chmod(logFile.getAbsolutePath(), "644");
            helpers.put(name, new Helper(name, process, version));
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("state", "started");
            o.put("pid", processPid(process));
            return o;
        }
        JSONObject o = new JSONObject();
        o.put("ok", true);
        o.put("state", "running");
        o.put("pid", processPid(existing.process));
        return o;
    }

    private static boolean safeName(String name) {
        if (name == null || name.length() == 0 || name.length() > 64) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!(c >= 'a' && c <= 'z')
                    && !(c >= 'A' && c <= 'Z')
                    && !(c >= '0' && c <= '9')
                    && c != '_' && c != '-' && c != '.') {
                return false;
            }
        }
        return true;
    }

    /**
     * Kill the previous copy of a helper, ours or one started elsewhere (dclwm via mb_daemon).
     * {@code ps -A} shows dex helpers as {@code app_process}, so match {@code /proc/<pid>/cmdline}:
     * argv[0] is the helper binary, or any argument is the dex main class.
     */
    private static void stopOld(Helper existing, String destPath, String name, String mainClass) {
        if (existing != null) {
            existing.process.destroy();
        }
        int self = android.os.Process.myPid();
        List<Integer> killed = new ArrayList<Integer>();
        File[] entries = new File("/proc").listFiles();
        if (entries == null) {
            return;
        }
        for (int i = 0; i < entries.length; i++) {
            int pid = parsePid(entries[i].getName());
            if (pid <= 0 || pid == self) {
                continue;
            }
            String[] argv = cmdline(pid);
            if (argv.length > 0 && helperMatches(argv, destPath, name, mainClass)) {
                android.os.Process.killProcess(pid);
                killed.add(pid);
            }
        }
        long deadline = System.currentTimeMillis() + 1_000L;
        for (int i = 0; i < killed.size(); i++) {
            while (new File("/proc/" + killed.get(i)).exists()
                    && System.currentTimeMillis() < deadline) {
                try {
                    Thread.sleep(20L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
        if (!killed.isEmpty()) {
            ServiceLog.info("helper " + name + " killed " + killed);
        }
    }

    static boolean helperMatches(String[] argv, String destPath, String name, String mainClass) {
        String exe = argv[0];
        if (exe.equals(destPath) || exe.equals(name) || exe.endsWith("/" + name)) {
            return true;
        }
        if (mainClass.length() == 0) {
            return false;
        }
        for (int i = 1; i < argv.length; i++) {
            if (argv[i].equals(mainClass)) {
                return true;
            }
        }
        return false;
    }

    private static int parsePid(String text) {
        if (text.length() == 0 || text.length() > 9) {
            return -1;
        }
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return -1;
            }
        }
        return Integer.parseInt(text);
    }

    private static String[] cmdline(int pid) {
        try {
            FileInputStream in = new FileInputStream("/proc/" + pid + "/cmdline");
            try {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] chunk = new byte[512];
                int n;
                while ((n = in.read(chunk)) > 0 && buf.size() < 4096) {
                    buf.write(chunk, 0, n);
                }
                String raw = new String(buf.toByteArray(), "UTF-8");
                List<String> parts = new ArrayList<String>();
                String[] split = raw.split("\0");
                for (int i = 0; i < split.length; i++) {
                    if (split[i].length() > 0) {
                        parts.add(split[i]);
                    }
                }
                return parts.toArray(new String[0]);
            } finally {
                in.close();
            }
        } catch (Exception gone) {
            return new String[0];
        }
    }

    private static String sha256(File file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        FileInputStream in = new FileInputStream(file);
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
        } finally {
            in.close();
        }
        byte[] dig = md.digest();
        StringBuilder sb = new StringBuilder(dig.length * 2);
        for (int i = 0; i < dig.length; i++) {
            sb.append(String.format(Locale.US, "%02x", dig[i] & 0xff));
        }
        return sb.toString();
    }

    private static void copy(File src, File dest) throws Exception {
        FileInputStream in = new FileInputStream(src);
        try {
            FileOutputStream out = new FileOutputStream(dest);
            try {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            } finally {
                out.close();
            }
        } finally {
            in.close();
        }
    }

    private static void write(File file, String text) throws Exception {
        FileOutputStream out = new FileOutputStream(file);
        try {
            out.write(text.getBytes("UTF-8"));
        } finally {
            out.close();
        }
    }

    private static void chmod(String path, String mode) {
        try {
            Process process = new ProcessBuilder("chmod", mode, path)
                    .redirectErrorStream(true)
                    .start();
            process.waitFor();
        } catch (Exception ignored) {
            // best-effort
        }
    }

    private static String read(File file) {
        try {
            if (!file.isFile()) {
                return "";
            }
            FileInputStream in = new FileInputStream(file);
            try {
                byte[] buf = new byte[(int) Math.min(file.length(), 128)];
                int n = in.read(buf);
                if (n <= 0) {
                    return "";
                }
                return new String(buf, 0, n, "UTF-8").trim();
            } finally {
                in.close();
            }
        } catch (Exception ignored) {
            return "";
        }
    }

    private static int processPid(Process process) {
        try {
            java.lang.reflect.Field f = process.getClass().getDeclaredField("pid");
            f.setAccessible(true);
            return f.getInt(process);
        } catch (Exception error) {
            return -1;
        }
    }

    private static final class Helper {
        final String name;
        final Process process;
        final String version;

        Helper(String name, Process process, String version) {
            this.name = name;
            this.process = process;
            this.version = version;
        }

        boolean alive() {
            try {
                process.exitValue();
                return false;
            } catch (IllegalThreadStateException still) {
                return true;
            }
        }
    }
}
