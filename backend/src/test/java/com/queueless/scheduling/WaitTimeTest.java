package com.queueless.scheduling;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.queueless.scheduling.api.RankingPolicy;
import com.queueless.scheduling.api.ReplayWaitTimeEstimator;
import com.queueless.scheduling.api.ServiceTimes;
import com.queueless.scheduling.api.Urgency;
import com.queueless.scheduling.api.WaitRange;
import com.queueless.scheduling.api.WaitTimeEstimator.Expected;
import com.queueless.scheduling.api.WaitTimeEstimator.Server;
import com.queueless.scheduling.api.WaitTimeEstimator.Window;
import com.queueless.scheduling.api.WaitingToken;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class WaitTimeTest {

    private static final Instant NOW = Instant.parse("2027-01-04T05:00:00Z");
    private static final List<Window> ALL_DAY = List.of(new Window(NOW.minusSeconds(3600), at(600)));

    private static Instant at(int minutes) {
        return NOW.plus(Duration.ofMinutes(minutes));
    }

    private static Expected walkIn(int order, int minutes) {
        return new Expected(new WaitingToken(UUID.randomUUID(), order, Urgency.ROUTINE, false, false,
                NOW.minusSeconds(600 - order)), NOW, Duration.ofMinutes(minutes));
    }

    private static Server doctor(int freeAfter, List<Window> working) {
        return new Server(UUID.randomUUID(), at(freeAfter), working);
    }

    private static Map<UUID, Instant> estimate(List<Expected> people, Server... doctors) {
        return new ReplayWaitTimeEstimator().estimate(people, List.of(doctors), RankingPolicy.DEFAULT, 0, NOW);
    }

    @Test
    void oneDoctorSeesPeopleOneAfterTheOther() {
        Expected first = walkIn(1, 10);
        Expected second = walkIn(2, 20);
        Expected third = walkIn(3, 10);
        assertThat(estimate(List.of(first, second, third), doctor(5, ALL_DAY))).containsExactlyInAnyOrderEntriesOf(
                Map.of(first.token().id(), at(5), second.token().id(), at(15), third.token().id(), at(35)));
    }

    @Test
    void twoDoctorsShareOneLine() {
        Expected first = walkIn(1, 10);
        Expected second = walkIn(2, 10);
        Expected third = walkIn(3, 10);
        assertThat(estimate(List.of(first, second, third), doctor(0, ALL_DAY), doctor(4, ALL_DAY)))
                .containsEntry(first.token().id(), at(0)).containsEntry(second.token().id(), at(4))
                .containsEntry(third.token().id(), at(10));
    }

    @Test
    void breaksPushEverybodyBack() {
        Expected first = walkIn(1, 10);
        Expected second = walkIn(2, 10);
        List<Window> lunch = List.of(new Window(NOW, at(8)), new Window(at(60), at(120)));
        assertThat(estimate(List.of(first, second), doctor(0, lunch)))
                .containsEntry(first.token().id(), at(0)).containsEntry(second.token().id(), at(60));
    }

    @Test
    void bookedPatientOnTheWayTakesTheirTimeWhenItComes() {
        Expected walkIn = walkIn(1, 10);
        Expected late = walkIn(2, 10);
        Expected booked = new Expected(new WaitingToken(UUID.randomUUID(), 3, Urgency.ROUTINE, true, false, at(8)),
                at(8), Duration.ofMinutes(10));
        // The bonus puts the booking ahead of the second walk-in, who has waited 20 minutes by then.
        assertThat(estimate(List.of(walkIn, late, booked), doctor(0, ALL_DAY)))
                .containsEntry(booked.token().id(), at(10)).containsEntry(late.token().id(), at(20));
    }

    @Test
    void withoutADoctorThereIsNoEstimate() {
        assertThat(estimate(List.of(walkIn(1, 10)))).isEmpty();
        assertThat(estimate(List.of(walkIn(1, 10)), doctor(0, List.of()))).isEmpty();
    }

    @Test
    void peopleSeeARangeAndNeverAnExactTime() {
        assertThat(WaitRange.until(at(30), NOW)).isEqualTo(new WaitRange(20, 40));
        assertThat(WaitRange.until(at(0), NOW)).isEqualTo(new WaitRange(0, 5));
        assertThat(WaitRange.until(at(-10), NOW)).isEqualTo(new WaitRange(0, 5));
    }

    @Test
    void averagesLearnSlowlyAndIgnoreForgottenVisits() {
        assertThat(ServiceTimes.expected(0, 0, 900)).isEqualTo(900);
        double average = 0;
        for (int i = 0; i < 40; i++) {
            average = ServiceTimes.updated(average, i, 600, 900);
        }
        assertThat(ServiceTimes.expected(average, 40, 900)).isCloseTo(633, within(1.0));
        // Left open for ten hours: counts as three times the planned length.
        assertThat(ServiceTimes.updated(600, 40, 36_000, 900)).isCloseTo(0.8 * 600 + 0.2 * 2700, within(0.01));
    }
}
