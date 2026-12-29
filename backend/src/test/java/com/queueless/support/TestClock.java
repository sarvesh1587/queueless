package com.queueless.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** The real time plus an offset, so that tests about opening hours also pass at night. */
public class TestClock extends Clock {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private volatile Duration offset = Duration.ZERO;

    public void reset() {
        offset = Duration.ZERO;
    }

    /** Moves forward to the next time the clocks in India show {@code time}. Never back, which would expire tokens. */
    public void moveToNext(LocalTime time) {
        Instant target = LocalDate.now(ZONE).atTime(time).atZone(ZONE).toInstant();
        if (target.isBefore(Instant.now())) {
            target = LocalDate.now(ZONE).plusDays(1).atTime(time).atZone(ZONE).toInstant();
        }
        offset = Duration.between(Instant.now(), target);
    }

    public void advance(Duration by) {
        offset = offset.plus(by);
    }

    public LocalDate today() {
        return LocalDate.ofInstant(instant(), ZONE);
    }

    public Instant todayAt(int hour, int minute) {
        return today().atTime(hour, minute).atZone(ZONE).toInstant();
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return Clock.offset(Clock.system(zone), offset);
    }

    @Override
    public Instant instant() {
        return Instant.now().plus(offset);
    }
}
