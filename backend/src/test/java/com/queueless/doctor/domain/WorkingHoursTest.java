package com.queueless.doctor.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import com.queueless.branch.api.BranchDirectory.Opening;
import com.queueless.doctor.api.DoctorDirectory.WorkingPeriod;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WorkingHoursTest {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final LocalDate MONDAY = LocalDate.of(2027, 1, 4);
    private static final Map<LocalDate, Opening> OPEN_9_TO_18 =
            Map.of(MONDAY, new Opening(LocalTime.of(9, 0), LocalTime.of(18, 0)));

    private static Instant at(int hour, int minute) {
        return MONDAY.atTime(hour, minute).atZone(INDIA).toInstant();
    }

    private static DoctorSchedule monday(int from, int to) {
        return new DoctorSchedule(null, 1, LocalTime.of(from, 0), LocalTime.of(to, 0), 0);
    }

    private static DoctorTimeOff off(Instant from, Instant to) {
        return new DoctorTimeOff(null, from, to, null);
    }

    private static List<WorkingPeriod> on(List<DoctorSchedule> schedule, DoctorTimeOff... timeOff) {
        return WorkingHours.on(OPEN_9_TO_18, schedule, List.of(timeOff), INDIA);
    }

    @Test
    void scheduleIsCutToOpeningHoursAndOtherDaysAreIgnored() {
        DoctorSchedule tuesday = new DoctorSchedule(null, 2, LocalTime.of(9, 0), LocalTime.of(12, 0), 0);
        assertThat(on(List.of(monday(7, 20), tuesday))).containsExactly(new WorkingPeriod(at(9, 0), at(18, 0), 0));
    }

    @Test
    void breakIsTheGapBetweenTwoRows() {
        assertThat(on(List.of(monday(14, 17), monday(9, 13)))).containsExactly(
                new WorkingPeriod(at(9, 0), at(13, 0), 0), new WorkingPeriod(at(14, 0), at(17, 0), 0));
    }

    @Test
    void timeOffSplitsShortensOrRemovesAPeriod() {
        List<DoctorSchedule> morning = List.of(monday(9, 13));
        assertThat(on(morning, off(at(10, 0), at(10, 30)))).containsExactly(
                new WorkingPeriod(at(9, 0), at(10, 0), 0), new WorkingPeriod(at(10, 30), at(13, 0), 0));
        assertThat(on(morning, off(at(12, 0), at(20, 0)))).containsExactly(new WorkingPeriod(at(9, 0), at(12, 0), 0));
        assertThat(on(morning, off(at(8, 0), at(13, 0)))).isEmpty();
        assertThat(on(morning, off(at(15, 0), at(16, 0)), off(at(6, 0), at(9, 0))))
                .containsExactly(new WorkingPeriod(at(9, 0), at(13, 0), 0));
    }

    @Test
    void closedDayHasNoWork() {
        assertThat(WorkingHours.on(Map.of(), List.of(monday(9, 13)), List.of(), INDIA)).isEmpty();
    }
}
