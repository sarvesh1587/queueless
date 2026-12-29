package com.queueless.shared.time;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Dates in messages, in the hospital's own time. */
public final class HumanTime {

    private static final DateTimeFormatter DAY_AND_TIME = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);

    private HumanTime() {
    }

    public static String dayAndTime(Instant instant, ZoneId zone) {
        return DAY_AND_TIME.withZone(zone).format(instant);
    }

    public static String time(Instant instant, ZoneId zone) {
        return TIME.withZone(zone).format(instant);
    }
}
