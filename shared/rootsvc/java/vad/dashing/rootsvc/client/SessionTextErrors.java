package vad.dashing.rootsvc.client;

/**
 * Maps Session text {@code ERR…} replies onto JSON {@code err}/{@code msg}.
 * Pure Java for unit tests; used by the daemon {@code SessionJsonBridge}.
 */
public final class SessionTextErrors {
    /** JSON error fields derived from a Session text reply. */
    public static final class Mapped {
        public final String err;
        public final String msg;

        public Mapped(String err, String msg) {
            this.err = err;
            this.msg = msg;
        }
    }

    private SessionTextErrors() {
    }

    /**
     * @param trimmed Session reply with leading/trailing whitespace already removed
     * @return mapped JSON error, or {@code null} when the line is not an {@code ERR…} reply
     */
    public static Mapped mapError(String trimmed) {
        if (trimmed == null || !trimmed.startsWith("ERR")) {
            return null;
        }
        // Session keeps "ERR launcher" for DCL/self tasks; JSON contract is forbidden + msg=launcher
        // (see DCL_ROOT_SERVICE_FOR_VENDOR_RU.md §5.2).
        if (trimmed.startsWith("ERR launcher")) {
            return new Mapped(RootSvcProtocol.ERR_FORBIDDEN, "launcher");
        }
        if (trimmed.startsWith("ERR forbidden")) {
            return new Mapped(RootSvcProtocol.ERR_FORBIDDEN, msgAfterErr(trimmed));
        }
        if (trimmed.startsWith("ERR bad_args") || trimmed.startsWith("ERR unknown")) {
            return new Mapped(RootSvcProtocol.ERR_BAD_ARGS, msgAfterErr(trimmed));
        }
        if (trimmed.startsWith("ERR not_found") || trimmed.contains(" not_found")) {
            return new Mapped("not_found", msgAfterErr(trimmed));
        }
        return new Mapped(RootSvcProtocol.ERR_FAILED, msgAfterErr(trimmed));
    }

    private static String msgAfterErr(String trimmed) {
        if (trimmed.startsWith("ERR ")) {
            String rest = trimmed.substring(4).trim();
            return rest.length() == 0 ? "failed" : rest;
        }
        return trimmed;
    }
}
