package com.queueless.doctor.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import com.queueless.branch.api.BranchDirectory.Opening;
import com.queueless.doctor.api.DoctorDirectory.WorkingPeriod;

/** Turns a weekly schedule into real periods on real dates. Pure, so every edge can be tested without a database. */
public final class WorkingHours {

    private WorkingHours() {
    }

    public static List<WorkingPeriod> on(Map<LocalDate, Opening> openings, List<DoctorSchedule> schedule,
                                         List<DoctorTimeOff> timeOff, ZoneId zone) {
        List<WorkingPeriod> periods = new ArrayList<>();
        openings.forEach((date, opening) -> schedule.stream()
                .filter(row -> row.getWeekday() == date.getDayOfWeek().getValue())
                .forEach(row -> {
                    LocalTime start = later(row.getStarts(), opening.opens());
                    LocalTime end = earlier(row.getEnds(), opening.closes());
                    if (start.isBefore(end)) {
                        periods.addAll(without(timeOff, new WorkingPeriod(date.atTime(start).atZone(zone).toInstant(),
                                date.atTime(end).atZone(zone).toInstant(), row.getWalkInShare())));
                    }
                }));
        periods.sort(Comparator.comparing(WorkingPeriod::start));
        return periods;
    }

    private static List<WorkingPeriod> without(List<DoctorTimeOff> timeOff, WorkingPeriod whole) {
        List<WorkingPeriod> left = List.of(whole);
        for (DoctorTimeOff off : timeOff) {
            List<WorkingPeriod> next = new ArrayList<>();
            for (WorkingPeriod period : left) {
                addIfReal(next, period, period.start(), min(period.end(), off.getStartsAt()));
                addIfReal(next, period, max(period.start(), off.getEndsAt()), period.end());
            }
            left = next;
        }
        return left;
    }

    private static void addIfReal(List<WorkingPeriod> target, WorkingPeriod source, Instant start, Instant end) {
        if (start.isBefore(end)) {
            target.add(new WorkingPeriod(start, end, source.walkInShare()));
        }
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    private static Instant max(Instant a, Instant b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalTime earlier(LocalTime a, LocalTime b) {
        return a.isBefore(b) ? a : b;
    }

    private static LocalTime later(LocalTime a, LocalTime b) {
        return a.isAfter(b) ? a : b;
    }
}
