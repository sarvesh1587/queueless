package com.queueless.shared.error;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds which database constraint refused a write, so a race can be reported as what it means. */
public final class Constraints {

    /** PostgreSQL always quotes the constraint's name last in the first line of its message. */
    private static final Pattern NAME = Pattern.compile("constraint \"([a-z0-9_]+)\"");

    private Constraints() {
    }

    /** The constraint's name, or "unknown". */
    public static String violated(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            Matcher matcher = cause.getMessage() == null ? null : NAME.matcher(cause.getMessage());
            if (matcher != null && matcher.find()) {
                return matcher.group(1);
            }
        }
        return "unknown";
    }
}
