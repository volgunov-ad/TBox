package vad.dashing.rootsvc.policy;

/**
 * Distinguishes {@code system_server} death from a dead provider process.
 * Pure Java: matches exception class names so unit tests need no Android stubs.
 */
public final class DeadSystemCause {
    public static final int MAX_CAUSE_DEPTH = 8;

    private DeadSystemCause() {
    }

    public static boolean hasDeadBinderException(Throwable err) {
        return findDeadBinder(err) != null;
    }

    public static boolean hasDeadSystemException(Throwable err) {
        Throwable cur = err;
        for (int depth = 0; depth < MAX_CAUSE_DEPTH && cur != null; depth++) {
            if (isDeadSystemName(cur.getClass().getName())
                    || "DeadSystemException".equals(cur.getClass().getSimpleName())) {
                return true;
            }
            Throwable next = nextCause(cur);
            if (next == cur) {
                break;
            }
            cur = next;
        }
        return false;
    }

    /**
     * @param pingAlive {@code true}/{@code false} from {@code IBinder.pingBinder()} on
     *     {@code IActivityManager}; {@code null} when that Binder cannot be obtained
     */
    public static boolean isSystemServerDead(Throwable err, Boolean pingAlive) {
        if (!hasDeadBinderException(err)) {
            return false;
        }
        if (pingAlive == null) {
            return hasDeadSystemException(err);
        }
        return !pingAlive.booleanValue();
    }

    public static String deadBinderSimpleName(Throwable err) {
        Throwable found = findDeadBinder(err);
        if (found == null) {
            return null;
        }
        if (hasDeadSystemException(err)) {
            return "DeadSystemException";
        }
        return found.getClass().getSimpleName();
    }

    private static Throwable findDeadBinder(Throwable err) {
        Throwable cur = err;
        for (int depth = 0; depth < MAX_CAUSE_DEPTH && cur != null; depth++) {
            if (isDeadBinderName(cur.getClass().getName())) {
                return cur;
            }
            Throwable next = nextCause(cur);
            if (next == cur) {
                break;
            }
            cur = next;
        }
        return null;
    }

    private static Throwable nextCause(Throwable err) {
        Throwable cause = err.getCause();
        if (cause == null || cause == err) {
            return null;
        }
        return cause;
    }

    private static boolean isDeadBinderName(String name) {
        return "android.os.DeadObjectException".equals(name)
                || "android.os.DeadSystemException".equals(name)
                || name.endsWith(".DeadObjectException")
                || name.endsWith(".DeadSystemException")
                || name.endsWith("$DeadObjectException")
                || name.endsWith("$DeadSystemException");
    }

    private static boolean isDeadSystemName(String name) {
        return "android.os.DeadSystemException".equals(name)
                || name.endsWith(".DeadSystemException")
                || name.endsWith("$DeadSystemException");
    }
}
