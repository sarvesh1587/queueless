package com.queueless.queue.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.queueless.department.api.DepartmentDirectory;
import com.queueless.department.api.DepartmentDirectory.VisitType;
import com.queueless.doctor.api.DoctorDirectory;
import com.queueless.doctor.api.DoctorDirectory.DoctorInfo;
import com.queueless.queue.api.ExpectedArrivals;
import com.queueless.queue.domain.Queue;
import com.queueless.queue.domain.QueueDay;
import com.queueless.queue.domain.QueuePolicy;
import com.queueless.queue.domain.QueueToken;
import com.queueless.queue.domain.TokenStatus;
import com.queueless.queue.persistence.QueuePolicyRepository;
import com.queueless.queue.persistence.QueueRepository;
import com.queueless.scheduling.api.QueueRanker;
import com.queueless.scheduling.api.Urgency;
import com.queueless.scheduling.api.WaitTimeEstimator;
import com.queueless.scheduling.api.WaitTimeEstimator.Expected;
import com.queueless.scheduling.api.WaitTimeEstimator.Server;
import com.queueless.scheduling.api.WaitTimeEstimator.Window;
import com.queueless.scheduling.api.WaitingToken;
import org.springframework.stereotype.Component;

/** Collects what the estimator needs: who waits, who is booked, which doctors work, and how fast. */
@Component
class LineForecast {

    /** When no visit type says how long a visit takes. */
    static final int DEFAULT_MINUTES = 15;
    /** Estimates further down the line would be guesses. */
    private static final int LONGEST_LINE = 150;

    private final QueuePolicyRepository policies;
    private final QueueRepository queues;
    private final DoctorDirectory doctors;
    private final DepartmentDirectory departments;
    private final ExpectedArrivals arrivals;
    private final ServiceTimeStats stats;
    private final WaitTimeEstimator estimator;
    private final ForecastCache cache;
    private final Clock clock;

    LineForecast(QueuePolicyRepository policies, QueueRepository queues, DoctorDirectory doctors,
                 DepartmentDirectory departments, ExpectedArrivals arrivals, ServiceTimeStats stats,
                 WaitTimeEstimator estimator, ForecastCache cache, Clock clock) {
        this.policies = policies;
        this.queues = queues;
        this.doctors = doctors;
        this.departments = departments;
        this.arrivals = arrivals;
        this.stats = stats;
        this.estimator = estimator;
        this.cache = cache;
        this.clock = clock;
    }

    /**
     * @param line  everyone waiting, next first
     * @param calls when each is expected to be called; empty while nobody can tell
     */
    record Forecast(List<UUID> line, Map<UUID, Instant> calls) {
    }

    Forecast of(Queue queue, QueueDay day, List<QueueToken> active) {
        Instant now = clock.instant();
        QueuePolicy policy = policies.findOfQueue(queue.getId()).orElseThrow();
        List<WaitingToken> waiting = active.stream().filter(t -> t.getStatus() == TokenStatus.WAITING)
                .map(QueueToken::toWaiting).toList();
        if (waiting.isEmpty()) {
            return new Forecast(List.of(), Map.of());
        }
        Set<UUID> people = waiting.stream().map(WaitingToken::id).collect(Collectors.toSet());
        return cache.get(day.getId(), day.getRevision(), policy.getVersion(), now, people,
                () -> calculate(queue, day, active, waiting, policy, now));
    }

    private Forecast calculate(Queue queue, QueueDay day, List<QueueToken> active, List<WaitingToken> waiting,
                               QueuePolicy policy, Instant now) {
        List<UUID> line = new QueueRanker(policy.ranking()).line(waiting, now, day.getStreak()).stream()
                .map(WaitingToken::id).toList();
        if (day.getStatus() != QueueDay.Status.OPEN || waiting.size() > LONGEST_LINE) {
            return new Forecast(line, Map.of());
        }
        ServiceTimeStats.Averages averages = stats.load();
        Map<UUID, Integer> planned = departments.visitTypes().stream()
                .collect(Collectors.toMap(VisitType::id, VisitType::durationMinutes));
        List<UUID> doctorIds = serving(queue, active);
        List<Server> servers = doctorIds.stream()
                .map(id -> server(id, day.getServiceDate(), active, averages, planned, now)).toList();
        UUID typical = doctorIds.isEmpty() ? null : doctorIds.getFirst();
        List<Expected> people = new ArrayList<>();
        for (QueueToken token : active) {
            if (token.getStatus() == TokenStatus.WAITING) {
                people.add(new Expected(token.toWaiting(), now,
                        length(averages, typical, token.getConsultationTypeId(), planned)));
            }
        }
        // A booked patient who is not here by the end of the grace period is no longer counted on.
        Instant stillLikely = now.minus(Duration.ofMinutes(policy.getGraceMinutes()));
        for (ExpectedArrivals.Arrival arrival
                : arrivals.between(doctorIds, stillLikely, now.plus(Duration.ofHours(12)))) {
            Instant from = arrival.startsAt().isBefore(now) ? now : arrival.startsAt();
            people.add(new Expected(new WaitingToken(arrival.appointmentId(), Integer.MAX_VALUE, Urgency.ROUTINE, true,
                    false, from), from, length(averages, typical, arrival.consultationTypeId(), planned)));
        }
        Map<UUID, Instant> calls = new HashMap<>(
                estimator.estimate(people, servers, policy.ranking(), day.getStreak(), now));
        calls.keySet().retainAll(Set.copyOf(line));
        return new Forecast(line, calls);
    }

    /** The queue's doctor. For a shared queue: the department's doctors who have no queue of their own. */
    private List<UUID> serving(Queue queue, List<QueueToken> active) {
        if (queue.getDoctorId() != null) {
            return List.of(queue.getDoctorId());
        }
        Set<UUID> elsewhere = queues.findAllByOrderByName().stream()
                .filter(q -> q.isActive() && q.getDoctorId() != null).map(Queue::getDoctorId).collect(Collectors.toSet());
        Set<UUID> helping = active.stream().map(QueueToken::getServingDoctorId).filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        return doctors.all().stream().filter(DoctorInfo::active)
                .filter(d -> d.departmentId().equals(queue.getDepartmentId()))
                .map(DoctorInfo::id).filter(id -> !elsewhere.contains(id) || helping.contains(id)).toList();
    }

    private Server server(UUID doctorId, LocalDate date, List<QueueToken> active, ServiceTimeStats.Averages averages,
                          Map<UUID, Integer> planned, Instant now) {
        Instant freeAt = now;
        for (QueueToken token : active) {
            if (!doctorId.equals(token.getServingDoctorId())) {
                continue;
            }
            Duration length = length(averages, doctorId, token.getConsultationTypeId(), planned);
            if (token.getStatus() == TokenStatus.IN_SERVICE) {
                // Taking longer than usual: assume it ends soon rather than in the past.
                Instant end = token.getStartedAt().plus(length);
                Duration left = Duration.between(now, end);
                freeAt = freeAt.plus(left.compareTo(Duration.ofMinutes(2)) < 0 ? Duration.ofMinutes(2) : left);
            } else if (token.getStatus() == TokenStatus.CALLED) {
                freeAt = freeAt.plus(length);
            }
        }
        List<Window> working = doctors.workingPeriods(doctorId, date, date).stream()
                .filter(period -> period.end().isAfter(now))
                .map(period -> new Window(period.start(), period.end())).toList();
        return new Server(doctorId, freeAt, working);
    }

    private static Duration length(ServiceTimeStats.Averages averages, UUID doctorId, UUID typeId,
                                   Map<UUID, Integer> planned) {
        int minutes = typeId == null ? DEFAULT_MINUTES : planned.getOrDefault(typeId, DEFAULT_MINUTES);
        return Duration.ofSeconds(Math.round(averages.expectedSeconds(doctorId, typeId, minutes)));
    }
}
