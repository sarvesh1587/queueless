package com.queueless.appointment.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import com.queueless.doctor.api.DoctorDirectory.WorkingPeriod;

/**
 * Finds free times. Slots are worked out on demand and never stored, so a change of schedule needs no clean-up.
 * This only proposes: the exclusion constraint on the appointment table has the last word.
 */
public final class SlotCalculator {

    /** Start times off this grid would leave gaps nobody can use. */
    private static final Duration GRID = Duration.ofMinutes(5);

    private final List<WorkingPeriod> periods;
    private final List<Slot> taken;

    public record Slot(Instant start, Instant end) {

        boolean overlaps(Instant otherStart, Instant otherEnd) {
            return start.isBefore(otherEnd) && otherStart.isBefore(end);
        }
    }

    public SlotCalculator(List<WorkingPeriod> periods, List<Slot> taken) {
        this.periods = periods;
        this.taken = taken.stream().sorted(Comparator.comparing(Slot::start)).toList();
    }

    /** Free slots of one length, placed back to back around what is already taken. */
    public List<Slot> free(Duration length, Instant notBefore) {
        List<Slot> slots = new ArrayList<>();
        for (WorkingPeriod period : periods) {
            if (!hasCapacity(period, length)) {
                continue;
            }
            Instant start = period.start();
            while (!start.plus(length).isAfter(period.end())) {
                Optional<Slot> blocker = blocker(start, start.plus(length));
                if (blocker.isPresent()) {
                    start = blocker.get().end();
                    continue;
                }
                if (!start.isBefore(notBefore)) {
                    slots.add(new Slot(start, start.plus(length)));
                }
                start = start.plus(length);
            }
        }
        return slots;
    }

    public boolean isFree(Instant start, Duration length) {
        Instant end = start.plus(length);
        return start.toEpochMilli() % GRID.toMillis() == 0
                && blocker(start, end).isEmpty()
                && periods.stream().anyMatch(period -> !start.isBefore(period.start()) && !end.isAfter(period.end())
                        && hasCapacity(period, length));
    }

    /** Whether the doctor works during the whole of a time that is already booked. */
    public boolean isCovered(Instant start, Instant end) {
        return periods.stream().anyMatch(period -> !start.isBefore(period.start()) && !end.isAfter(period.end()));
    }

    private Optional<Slot> blocker(Instant start, Instant end) {
        return taken.stream().filter(slot -> slot.overlaps(start, end)).findFirst();
    }

    /** Part of a period can be reserved for walk-ins. Bookings stop once they fill the rest. */
    private boolean hasCapacity(WorkingPeriod period, Duration length) {
        if (period.walkInShare() == 0) {
            return true;
        }
        long bookable = Duration.between(period.start(), period.end()).toSeconds() * (100 - period.walkInShare()) / 100;
        long booked = taken.stream().filter(slot -> slot.overlaps(period.start(), period.end()))
                .mapToLong(slot -> Duration.between(slot.start(), slot.end()).toSeconds()).sum();
        return booked + length.toSeconds() <= bookable;
    }
}
