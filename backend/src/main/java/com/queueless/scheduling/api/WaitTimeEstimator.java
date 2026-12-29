package com.queueless.scheduling.api;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Predicts when each person in line will be called. A trained model can take this place once there is data for one. */
public interface WaitTimeEstimator {

    /** Someone in line, or a booked patient who is still on the way and arrives at {@code from}. */
    record Expected(WaitingToken token, Instant from, Duration service) {
    }

    record Window(Instant start, Instant end) {
    }

    /**
     * @param freeAt  when the doctor is done with the present patient
     * @param working the doctor's remaining periods today, in order; empty means the doctor is not available
     */
    record Server(UUID doctorId, Instant freeAt, List<Window> working) {
    }

    /** Expected call times. People for whom no estimate is possible are left out. */
    Map<UUID, Instant> estimate(List<Expected> people, List<Server> servers, RankingPolicy policy, int streak, Instant now);
}
