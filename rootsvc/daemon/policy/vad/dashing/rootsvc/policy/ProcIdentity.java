package vad.dashing.rootsvc.policy;

/**
 * {@code /proc/<pid>/stat} starttime and exact {@code cmdline} argument match.
 * Protects against PID reuse when deciding whether a process is our VdAgent
 * or the same {@code system_server} instance.
 */
public final class ProcIdentity {
    public static final String VD_AGENT_MAIN = "vad.dashing.dclwm.VdAgent";

    public final int pid;
    public final long starttime;

    public ProcIdentity(int pid, long starttime) {
        this.pid = pid;
        this.starttime = starttime;
    }

    public boolean same(ProcIdentity other) {
        return other != null && pid == other.pid && starttime == other.starttime;
    }

    /**
     * Parse field 22 ({@code starttime}) from a {@code /proc/<pid>/stat} line.
     * {@code comm} may contain spaces and parentheses; the last {@code )} ends it.
     *
     * @return starttime, or {@code -1} when the line cannot be parsed
     */
    public static long parseStarttime(String statLine) {
        if (statLine == null) {
            return -1L;
        }
        int close = statLine.lastIndexOf(')');
        if (close < 0 || close + 2 >= statLine.length()) {
            return -1L;
        }
        String rest = statLine.substring(close + 1).trim();
        if (rest.length() == 0) {
            return -1L;
        }
        String[] fields = rest.split("\\s+");
        // After comm: state is field 3 (index 0); starttime is field 22 (index 19).
        if (fields.length < 20) {
            return -1L;
        }
        try {
            return Long.parseLong(fields[19]);
        } catch (NumberFormatException ignored) {
            return -1L;
        }
    }

    public static int parsePid(String statLine) {
        if (statLine == null) {
            return -1;
        }
        int space = statLine.indexOf(' ');
        if (space <= 0) {
            return -1;
        }
        try {
            return Integer.parseInt(statLine.substring(0, space).trim());
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    /**
     * {@code /proc/<pid>/cmdline} is NUL-separated. One argument must equal {@code expected}.
     */
    public static boolean cmdlineHasExactArg(byte[] cmdline, String expected) {
        if (cmdline == null || expected == null || expected.length() == 0) {
            return false;
        }
        int start = 0;
        for (int i = 0; i <= cmdline.length; i++) {
            if (i == cmdline.length || cmdline[i] == 0) {
                if (i > start && argEquals(cmdline, start, i, expected)) {
                    return true;
                }
                start = i + 1;
            }
        }
        return false;
    }

    public static boolean cmdlineHasExactArg(String cmdline, String expected) {
        if (cmdline == null) {
            return false;
        }
        byte[] raw = cmdline.getBytes(java.nio.charset.Charset.forName("UTF-8"));
        // Tests may pass a space-separated stand-in; treat NUL and keep exact tokens.
        if (cmdline.indexOf('\0') < 0 && cmdline.indexOf(' ') >= 0) {
            String[] parts = cmdline.split(" ");
            for (int i = 0; i < parts.length; i++) {
                if (expected.equals(parts[i])) {
                    return true;
                }
            }
            return false;
        }
        return cmdlineHasExactArg(raw, expected);
    }

    public static boolean isVdAgentCmdline(byte[] cmdline) {
        return cmdlineHasExactArg(cmdline, VD_AGENT_MAIN);
    }

    private static boolean argEquals(byte[] cmdline, int start, int end, String expected) {
        int len = end - start;
        if (len != expected.length()) {
            return false;
        }
        for (int i = 0; i < len; i++) {
            if ((cmdline[start + i] & 0xff) != expected.charAt(i)) {
                return false;
            }
        }
        return true;
    }
}
