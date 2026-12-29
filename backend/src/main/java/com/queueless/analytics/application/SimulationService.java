package com.queueless.analytics.application;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import com.queueless.scheduling.api.RankingPolicy;
import com.queueless.scheduling.api.ReplayWaitTimeEstimator;
import com.queueless.scheduling.api.Urgency;
import com.queueless.scheduling.api.WaitTimeEstimator.Expected;
import com.queueless.scheduling.api.WaitTimeEstimator.Server;
import com.queueless.scheduling.api.WaitTimeEstimator.Window;
import com.queueless.scheduling.api.WaitingToken;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Answers "what if": takes the people who really came to a queue on a past day and serves them again on paper with
 * other numbers of doctors, visit lengths, arrivals or a different start of the day. Both columns of a result are simulated with the same rules,
 * so their difference comes from the change and not from the method. The measured average is shown next to them.
 */
@Service
@Transactional
@PreAuthorize("hasAuthority('ANALYTICS_VIEW')")
public class SimulationService {

    private static final int FEWEST_PEOPLE = 5;

    private final JdbcClient jdbc;
    private final JsonMapper json;

    SimulationService(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Schema(requiredProperties = {"queueId", "date", "doctors", "visitChangePercent", "arrivalChangePercent",
        "openingChangeMinutes"})
    public record Scenario(UUID queueId, LocalDate date, int doctors, int visitChangePercent, int arrivalChangePercent,
                           int openingChangeMinutes) {
    }

    @Schema(requiredProperties = {"people", "doctors", "averageWait", "longWait", "longestWait", "minutesToFinish"})
    public record Outcome(int people, int doctors, double averageWait, double longWait, double longestWait,
                          int minutesToFinish) {
    }

    @Schema(requiredProperties = {"scenario", "queueName", "asItWas", "changed"})
    public record Result(Scenario scenario, String queueName,
                         @Schema(description = "Average wait really measured that day") Double measuredWait,
                         @Schema(description = "Simulated without any change") Outcome asItWas,
                         @Schema(description = "Simulated with the change") Outcome changed) {
    }

    private record Visit(Urgency urgency, boolean onTime, Instant queuedAt, UUID doctorId, int seconds) {
    }

    public Result run(CurrentUser user, Scenario scenario) {
        record QueueInfo(UUID branchId, String name) {
        }
        QueueInfo queue = jdbc.sql("SELECT branch_id, name FROM queue WHERE id = ?").param(scenario.queueId())
                .query(QueueInfo.class).optional().filter(q -> user.coversBranch(q.branchId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        List<Visit> visits = jdbc.sql("""
                SELECT k.urgency, k.on_time, k.queued_at, k.serving_doctor_id, k.service_seconds
                FROM queue_token k JOIN queue_day d ON d.id = k.queue_day_id
                WHERE d.queue_id = ? AND d.service_date = ? AND k.status = 'COMPLETED' AND NOT k.auto_closed
                ORDER BY k.queued_at, k.number
                """).params(scenario.queueId(), scenario.date()).query((rs, i) -> new Visit(
                Urgency.valueOf(rs.getString("urgency")), rs.getBoolean("on_time"),
                rs.getTimestamp("queued_at").toInstant(), rs.getObject("serving_doctor_id", UUID.class),
                Math.max(30, rs.getInt("service_seconds")))).list();
        if (visits.size() < FEWEST_PEOPLE) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED,
                    "At least " + FEWEST_PEOPLE + " completed visits on that day are needed for a simulation.");
        }
        record Measured(Double averageWait, Instant opened) {
        }
        Measured measured = jdbc.sql("""
                SELECT round(avg(extract(epoch FROM k.first_called_at - k.queued_at)) / 60, 1) AS wait,
                       min(k.first_called_at) AS opened
                FROM queue_token k JOIN queue_day d ON d.id = k.queue_day_id
                WHERE d.queue_id = ? AND d.service_date = ? AND k.status = 'COMPLETED' AND NOT k.auto_closed
                """).params(scenario.queueId(), scenario.date()).query((rs, i) -> new Measured(
                ReportService.decimal(rs, "wait"), rs.getTimestamp("opened").toInstant())).single();
        RankingPolicy policy = policy(scenario.queueId());
        int doctorsThen = (int) visits.stream().map(Visit::doctorId).distinct().count();
        Result result = new Result(scenario, queue.name(), measured.averageWait(),
                serve(visits, doctorsThen, 0, policy, measured.opened()),
                serve(withArrivals(visits, scenario.arrivalChangePercent()), scenario.doctors(),
                        scenario.visitChangePercent(), policy,
                        measured.opened().plus(Duration.ofMinutes(scenario.openingChangeMinutes()))));
        jdbc.sql("""
                INSERT INTO simulation_run (organization_id, branch_id, queue_id, created_by, input, result)
                VALUES (?, ?, ?, ?, ?::jsonb, ?::jsonb)
                """).params(user.organizationId(), queue.branchId(), scenario.queueId(), user.userId(),
                json.writeValueAsString(scenario), json.writeValueAsString(result)).update();
        return result;
    }

    /** The newest simulations of the hospital or branch. */
    @Transactional(readOnly = true)
    public List<Result> recent(CurrentUser user) {
        return jdbc.sql("""
                SELECT result::text FROM simulation_run WHERE (?::uuid IS NULL OR branch_id = ?::uuid)
                ORDER BY created_at DESC LIMIT 10
                """).params(Arrays.asList(user.branchId(), user.branchId())).query(String.class).stream()
                .map(text -> json.readValue(text, Result.class)).toList();
    }

    private RankingPolicy policy(UUID queueId) {
        return jdbc.sql("""
                SELECT appointment_bonus, priority_bonus, urgent_bonus, returning_bonus, max_bonus, aging_after_minutes,
                       aging_factor::double precision AS aging_factor, streak_limit, streak_wait_minutes
                FROM queue_policy WHERE queue_id = ?
                """).param(queueId).query(RankingPolicy.class).single();
    }

    /** Adds or removes people evenly over the day. An added person is like the one before, one minute later. */
    static List<Visit> withArrivals(List<Visit> visits, int changePercent) {
        List<Visit> result = new ArrayList<>();
        int due = 0;
        for (Visit visit : visits) {
            due += Math.abs(changePercent);
            boolean change = due >= 100;
            if (!change || changePercent > 0) {
                result.add(visit);
            }
            for (int minute = 1; change; minute++) {
                due -= 100;
                if (changePercent > 0) {
                    result.add(new Visit(visit.urgency(), visit.onTime(), visit.queuedAt().plusSeconds(60L * minute),
                            visit.doctorId(), visit.seconds()));
                }
                change = due >= 100 && changePercent > 0;
            }
        }
        return result;
    }

    private static Outcome serve(List<Visit> visits, int doctors, int visitChangePercent, RankingPolicy policy,
                                 Instant opened) {
        List<Expected> people = new ArrayList<>();
        Map<UUID, Expected> byId = new HashMap<>();
        for (Visit visit : visits) {
            UUID id = UUID.randomUUID();
            Duration length = Duration.ofSeconds(visit.seconds() * (100L + visitChangePercent) / 100);
            Expected person = new Expected(new WaitingToken(id, people.size(), visit.urgency(), visit.onTime(), false,
                    visit.queuedAt()), visit.queuedAt(), length);
            people.add(person);
            byId.put(id, person);
        }
        List<Window> open = List.of(new Window(opened, opened.plus(Duration.ofHours(24))));
        List<Server> servers = IntStream.range(0, doctors)
                .mapToObj(i -> new Server(UUID.randomUUID(), opened, open)).toList();
        Map<UUID, Instant> calls = new ReplayWaitTimeEstimator().estimate(people, servers, policy, 0, opened);
        double[] waits = calls.entrySet().stream()
                .mapToDouble(call -> Duration.between(byId.get(call.getKey()).from(), call.getValue()).toSeconds() / 60.0)
                .sorted().toArray();
        Instant finished = calls.entrySet().stream().map(call -> call.getValue().plus(byId.get(call.getKey()).service()))
                .max(Instant::compareTo).orElse(opened);
        return new Outcome(waits.length, doctors, tenth(Arrays.stream(waits).average().orElse(0)),
                tenth(waits.length == 0 ? 0 : waits[(int) Math.ceil(waits.length * 0.9) - 1]),
                tenth(waits.length == 0 ? 0 : waits[waits.length - 1]), (int) Duration.between(opened, finished).toMinutes());
    }

    private static double tenth(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
