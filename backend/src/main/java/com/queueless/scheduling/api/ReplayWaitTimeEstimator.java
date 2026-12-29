package com.queueless.scheduling.api;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Plays the queue forward from now with the same ranking that will really be used: whoever is ranked first goes to the
 * doctor who is free first, for as long as such a visit usually takes. Breaks and time off are skipped over.
 */
public final class ReplayWaitTimeEstimator implements WaitTimeEstimator {

    private static final class Clock {
        private final List<Window> working;
        private Instant freeAt;

        Clock(Server server, Instant now) {
            this.working = server.working();
            this.freeAt = atWork(server.freeAt().isBefore(now) ? now : server.freeAt());
        }

        /** The same moment while working, or the end of the break. After the last period the doctor finishes the line. */
        private Instant atWork(Instant time) {
            return working.stream().filter(window -> window.end().isAfter(time)).findFirst()
                    .map(window -> window.start().isAfter(time) ? window.start() : time).orElse(time);
        }

        void serve(Instant start, Duration service) {
            freeAt = atWork(start.plus(service));
        }
    }

    @Override
    public Map<UUID, Instant> estimate(List<Expected> people, List<Server> servers, RankingPolicy policy, int streak,
                                       Instant now) {
        List<Clock> doctors = servers.stream().filter(server -> !server.working().isEmpty())
                .map(server -> new Clock(server, now)).toList();
        Map<UUID, Instant> calls = new HashMap<>();
        if (doctors.isEmpty()) {
            return calls;
        }
        QueueRanker ranker = new QueueRanker(policy);
        List<Expected> left = new ArrayList<>(people);
        int calledInARow = streak;
        while (!left.isEmpty()) {
            Clock doctor = doctors.stream().min((a, b) -> a.freeAt.compareTo(b.freeAt)).orElseThrow();
            Instant time = doctor.freeAt;
            Map<UUID, Expected> present = new HashMap<>();
            for (Expected person : left) {
                if (!person.from().isAfter(time)) {
                    present.put(person.token().id(), person);
                }
            }
            if (present.isEmpty()) {
                // Nobody is there yet: the doctor waits for the next arrival.
                doctor.freeAt = doctor.atWork(left.stream().map(Expected::from).min(Instant::compareTo).orElseThrow());
                continue;
            }
            WaitingToken next = ranker.next(present.values().stream().map(Expected::token).toList(), time, calledInARow)
                    .orElseThrow().token();
            Expected chosen = present.get(next.id());
            calls.put(next.id(), time);
            calledInARow = ranker.streakAfter(next, calledInARow);
            doctor.serve(time, chosen.service());
            left.remove(chosen);
        }
        return calls;
    }
}
