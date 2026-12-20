package moi3.performance;

import java.util.HashSet;
import java.util.Set;

/**
 * Failure bookkeeping for the optional tile theme: decides which throwables a tile may swallow (everything a page
 * build or refresh can reasonably throw, and OutOfMemoryError, which the theme answers by dropping its own objects;
 * never StackOverflowError, ThreadDeath and the other VM errors) and
 * writes each distinct failure to the log once, with a short stack summary and a hard cap on the number of lines.
 * Nothing here allocates unless a failure is actually reported.
 */
public final class TileFailures {
    private static final int MAX_LINES = 48;
    private static final Set<String> seen = new HashSet<String>();
    private static int lines;

    private TileFailures() {
    }

    /** True for failures a tile may survive: exceptions, linkage errors (a class that cannot load) and assertion errors. */
    public static boolean recoverable(Throwable failure) {
        return failure instanceof Exception || failure instanceof LinkageError || failure instanceof AssertionError;
    }

    /** True for what the theme can answer by falling back: recoverable failures and OutOfMemoryError (its objects are released). */
    public static boolean survivable(Throwable failure) {
        return recoverable(failure) || failure instanceof OutOfMemoryError;
    }

    /** Reports a swallowed failure once per key; rethrows what must not be swallowed (ThreadDeath, StackOverflowError...). */
    public static void fail(String key, Throwable failure) {
        check(failure);
        once(key, null, failure);
    }

    /** Rethrows what must not be swallowed and silently passes everything else. */
    public static void check(Throwable failure) {
        if (survivable(failure)) return;
        if (failure instanceof Error) throw (Error) failure;
        throw new IllegalStateException(failure);
    }

    /** Logs the message (default: key + " FAILED", plus a stack summary when there is a throwable) the first time the key is seen. */
    public static void once(String key, String message, Throwable failure) {
        synchronized (seen) {
            if (lines >= MAX_LINES || !seen.add(key)) return;
            lines++;
            StringBuilder line = new StringBuilder("[TILE LOOK] ").append(message == null ? key + " FAILED" : message);
            if (failure != null) {
                line.append(": ");
                summary(failure, line);
            }
            if (lines == MAX_LINES) line.append(" (log limit reached, further tile look failures are not logged)");
            System.err.println(line.toString());
        }
    }

    static void summary(Throwable failure, StringBuilder line) {
        line.append(failure);
        StackTraceElement[] stack = failure.getStackTrace();
        int count = Math.min(stack.length, 4);
        for (int i = 0; i < count; i++) {
            line.append(i == 0 ? " at " : " < ").append(stack[i].getClassName()).append('.').append(stack[i].getMethodName())
                .append(':').append(stack[i].getLineNumber());
        }
        Throwable cause = failure.getCause();
        if (cause != null && cause != failure) {
            line.append(" caused by ").append(cause);
            StackTraceElement[] causeStack = cause.getStackTrace();
            if (causeStack.length > 0) {
                line.append(" at ").append(causeStack[0].getClassName()).append('.').append(causeStack[0].getMethodName())
                    .append(':').append(causeStack[0].getLineNumber());
            }
        }
    }
}
