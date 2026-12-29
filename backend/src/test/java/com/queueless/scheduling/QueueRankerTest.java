package com.queueless.scheduling;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import com.queueless.scheduling.api.QueueRanker;
import com.queueless.scheduling.api.QueueRanker.Reason;
import com.queueless.scheduling.api.RankingPolicy;
import com.queueless.scheduling.api.Urgency;
import com.queueless.scheduling.api.WaitingToken;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class QueueRankerTest {

    private static final Instant NOW = Instant.parse("2027-01-04T05:00:00Z");
    private final QueueRanker ranker = new QueueRanker(RankingPolicy.DEFAULT);

    private static WaitingToken token(int order, Urgency urgency, boolean booked, int waitedMinutes) {
        return new WaitingToken(UUID.randomUUID(), order, urgency, booked, false,
                NOW.minus(Duration.ofMinutes(waitedMinutes)));
    }

    private static WaitingToken walkIn(int order, int waitedMinutes) {
        return token(order, Urgency.ROUTINE, false, waitedMinutes);
    }

    private void assertNext(WaitingToken expected, Reason reason, int streak, WaitingToken... others) {
        List<WaitingToken> all = new ArrayList<>(List.of(others));
        all.add(expected);
        QueueRanker.Choice choice = ranker.next(all, NOW, streak).orElseThrow();
        assertThat(choice.token()).isEqualTo(expected);
        assertThat(choice.reason()).isEqualTo(reason);
    }

    @Test
    void nobodyWaitingMeansNobodyIsNext() {
        assertThat(ranker.next(List.of(), NOW, 0)).isEmpty();
    }

    @Test
    void equalWalkInsAreServedInOrderOfArrival() {
        assertNext(walkIn(1, 10), Reason.WAITING_TIME, 0, walkIn(2, 10), walkIn(3, 4));
    }

    @Test
    void emergencyBeatsAnyScoreAndTheOldestEmergencyIsFirst() {
        assertNext(token(9, Urgency.EMERGENCY, false, 5), Reason.EMERGENCY, 10,
                token(10, Urgency.EMERGENCY, false, 1), walkIn(1, 600));
    }

    @Test
    void bonusesAreAHeadStartInMinutes() {
        assertThat(ranker.score(token(1, Urgency.PRIORITY, true, 10), NOW)).isCloseTo(85, within(0.01));
        // Urgent and booked and back from a test would be 170, and the cap makes it 150.
        assertThat(ranker.score(new WaitingToken(UUID.randomUUID(), 1, Urgency.URGENT, true, true, NOW), NOW))
                .isCloseTo(150, within(0.01));
        // From 60 minutes on, every minute counts twice.
        assertThat(ranker.score(walkIn(1, 90), NOW)).isCloseTo(120, within(0.01));
    }

    @Test
    void longWaitOvertakesAFreshBooking() {
        assertNext(token(2, Urgency.ROUTINE, true, 0), Reason.APPOINTMENT, 0, walkIn(1, 29));
        assertNext(walkIn(1, 31), Reason.WAITING_TIME, 0, token(2, Urgency.ROUTINE, true, 0));
    }

    @Test
    void afterThreeBookedCallsAWalkInWhoWaitedGetsATurn() {
        WaitingToken booked = token(5, Urgency.ROUTINE, true, 20);
        assertNext(booked, Reason.APPOINTMENT, 2, walkIn(1, 35));
        assertNext(walkIn(1, 35), Reason.FAIR_TURN, 3, booked);
        // Not yet waited long enough.
        assertNext(booked, Reason.APPOINTMENT, 3, walkIn(1, 25));
        // An urgent patient does not give way.
        assertNext(token(6, Urgency.URGENT, false, 0), Reason.URGENT, 3, walkIn(1, 35));
    }

    @Test
    void calledWalkInEndsTheStreak() {
        assertThat(ranker.streakAfter(walkIn(1, 5), 4)).isZero();
        assertThat(ranker.streakAfter(token(1, Urgency.ROUTINE, true, 5), 4)).isEqualTo(5);
    }

    /**
     * The promise in the class comment, tried on random busy days: once someone has waited 105 minutes, only people
     * who were already ahead at that moment, or emergencies, are called before them.
     */
    @Test
    void nobodyArrivingLaterOvertakesSomeoneWhoHasWaitedLongEnough() {
        Random random = new Random(7);
        for (int day = 0; day < 200; day++) {
            List<WaitingToken> waiting = new ArrayList<>();
            WaitingToken patientOne = walkIn(0, 105);
            waiting.add(patientOne);
            Instant time = NOW;
            int streak = random.nextInt(5);
            List<UUID> later = new ArrayList<>();
            for (int call = 1; call < 60; call++) {
                Urgency urgency = Urgency.values()[random.nextInt(3)];
                WaitingToken arrival = new WaitingToken(UUID.randomUUID(), call, urgency, random.nextBoolean(),
                        random.nextBoolean(), time.plusSeconds(1));
                waiting.add(arrival);
                later.add(arrival.id());
                time = time.plus(Duration.ofMinutes(5));
                WaitingToken next = ranker.next(waiting, time, streak).orElseThrow().token();
                streak = ranker.streakAfter(next, streak);
                waiting.remove(next);
                if (next.equals(patientOne)) {
                    break;
                }
                assertThat(later).as("a later arrival went first").doesNotContain(next.id());
            }
            assertThat(waiting).doesNotContain(patientOne);
        }
    }
}
