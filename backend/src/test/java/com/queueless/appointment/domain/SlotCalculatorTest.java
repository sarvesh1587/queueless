package com.queueless.appointment.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.queueless.appointment.domain.SlotCalculator.Slot;
import com.queueless.doctor.api.DoctorDirectory.WorkingPeriod;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SlotCalculatorTest {

    private static final Instant NINE = Instant.parse("2027-01-04T09:00:00Z");
    private static final Duration QUARTER = Duration.ofMinutes(15);

    private static Instant at(int minutesAfterNine) {
        return NINE.plusSeconds(minutesAfterNine * 60L);
    }

    private static WorkingPeriod hour(int walkInShare) {
        return new WorkingPeriod(NINE, at(60), walkInShare);
    }

    private static List<Instant> starts(SlotCalculator calculator, Duration length, Instant notBefore) {
        return calculator.free(length, notBefore).stream().map(Slot::start).toList();
    }

    @Test
    void fillsThePeriodAroundWhatIsTaken() {
        var calculator = new SlotCalculator(List.of(hour(0)), List.of(new Slot(at(15), at(35))));
        assertThat(starts(calculator, QUARTER, NINE)).containsExactly(at(0), at(35));
        assertThat(starts(calculator, Duration.ofMinutes(25), NINE)).containsExactly(at(35));
    }

    @Test
    void lastSlotMustEndInsideThePeriodAndPastTimesAreLeftOut() {
        var calculator = new SlotCalculator(List.of(hour(0)), List.of());
        assertThat(starts(calculator, Duration.ofMinutes(25), NINE)).containsExactly(at(0), at(25));
        assertThat(starts(calculator, QUARTER, at(20))).containsExactly(at(30), at(45));
    }

    @Test
    void walkInShareLimitsBookings() {
        var half = List.of(hour(50));
        assertThat(new SlotCalculator(half, List.of(new Slot(at(0), at(15)))).isFree(at(15), QUARTER)).isTrue();
        var full = new SlotCalculator(half, List.of(new Slot(at(0), at(15)), new Slot(at(30), at(45))));
        assertThat(full.isFree(at(15), QUARTER)).isFalse();
        assertThat(full.free(QUARTER, NINE)).isEmpty();
        assertThat(new SlotCalculator(List.of(hour(100)), List.of()).free(QUARTER, NINE)).isEmpty();
    }

    @Test
    void refusesOverlapsGapsBetweenPeriodsAndOddStartTimes() {
        var calculator = new SlotCalculator(List.of(hour(0), new WorkingPeriod(at(90), at(120), 0)),
                List.of(new Slot(at(0), at(15))));
        assertThat(calculator.isFree(at(15), QUARTER)).isTrue();
        assertThat(calculator.isFree(at(10), QUARTER)).isFalse();
        assertThat(calculator.isFree(at(50), QUARTER)).isFalse();
        assertThat(calculator.isFree(at(80), QUARTER)).isFalse();
        assertThat(calculator.isFree(at(17), QUARTER)).isFalse();
    }
}
