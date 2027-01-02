package vad.dashing.rootsvc.policy;

/**
 * Decision table for {@code vd.ensure_agent} after a {@code PUSH_BINDER} attempt.
 * The supervisor executes the chosen action; this class only classifies.
 */
public final class VdPushPolicy {
    public enum Kind {
        OK,
        DEAD_SYSTEM,
        REFUSED_OR_EOF,
        IAM_NULL,
        TIMEOUT,
        PROVIDER_DEAD,
        OTHER
    }

    public enum Next {
        RETURN_OK,
        RESTART_RETRY,
        WAIT_IAM,
        FIRST_TIMEOUT,
        SECOND_TIMEOUT_RESTART,
        RETURN_ERROR
    }

    private VdPushPolicy() {
    }

    public static Kind classifyResponse(String response) {
        if (response == null) {
            return Kind.REFUSED_OR_EOF;
        }
        String trimmed = response.trim();
        if (trimmed.startsWith("OK")) {
            return Kind.OK;
        }
        if (containsToken(trimmed, "DeadObjectException")
                || containsToken(trimmed, "DeadSystemException")) {
            return Kind.DEAD_SYSTEM;
        }
        if (containsToken(trimmed, "iam_null")) {
            return Kind.IAM_NULL;
        }
        if (containsToken(trimmed, "provider_dead")) {
            return Kind.PROVIDER_DEAD;
        }
        return Kind.OTHER;
    }

    public static Kind classifySocketFailure(boolean readTimeout) {
        return readTimeout ? Kind.TIMEOUT : Kind.REFUSED_OR_EOF;
    }

    /**
     * Android 9 {@code LocalSocket} reports {@code SO_RCVTIMEO} as
     * {@code IOException("Try again")} / {@code EAGAIN}, not {@code SocketTimeoutException}.
     */
    public static boolean isReadTimeout(Throwable err) {
        Throwable cur = err;
        for (int depth = 0; depth < 8 && cur != null; depth++) {
            String name = cur.getClass().getName();
            if (name.indexOf("SocketTimeout") >= 0) {
                return true;
            }
            String msg = cur.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase();
                if (lower.indexOf("try again") >= 0
                        || lower.indexOf("eagain") >= 0
                        || lower.indexOf("timed out") >= 0
                        || lower.indexOf("timeout") >= 0) {
                    return true;
                }
            }
            Throwable next = cur.getCause();
            if (next == null || next == cur) {
                break;
            }
            cur = next;
        }
        return false;
    }

    /**
     * @param consecutiveTimeouts including the current timeout when {@code kind} is TIMEOUT
     */
    public static Next afterPush(Kind kind, int consecutiveTimeouts) {
        if (kind == Kind.OK) {
            return Next.RETURN_OK;
        }
        if (kind == Kind.DEAD_SYSTEM || kind == Kind.REFUSED_OR_EOF) {
            return Next.RESTART_RETRY;
        }
        if (kind == Kind.IAM_NULL) {
            return Next.WAIT_IAM;
        }
        if (kind == Kind.TIMEOUT) {
            return consecutiveTimeouts >= 2 ? Next.SECOND_TIMEOUT_RESTART : Next.FIRST_TIMEOUT;
        }
        return Next.RETURN_ERROR;
    }

    public static boolean shouldRestartImmediately(Kind kind) {
        return kind == Kind.DEAD_SYSTEM || kind == Kind.REFUSED_OR_EOF;
    }

    private static boolean containsToken(String text, String token) {
        return text.indexOf(token) >= 0;
    }
}
