package com.queueless.scheduling.api;

import java.time.Duration;
import java.time.Instant;

/** An estimate as people see it: a range in steps of five minutes, because an exact time would promise too much. */
public record WaitRange(int fromMinutes, int toMinutes) {

    private static final int STEP = 5;

    public static WaitRange until(Instant expected, Instant now) {
        double minutes = Math.max(0, Duration.between(now, expected).toSeconds() / 60.0);
        int from = (int) Math.floor(minutes * 0.8 / STEP) * STEP;
        int to = (int) Math.ceil(minutes * 1.25 / STEP) * STEP;
        return new WaitRange(from, Math.max(to, from + STEP));
    }
}
