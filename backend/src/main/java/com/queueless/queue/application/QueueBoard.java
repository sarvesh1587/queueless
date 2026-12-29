package com.queueless.queue.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.queueless.audit.api.ActorNames;
import com.queueless.department.api.DepartmentDirectory;
import com.queueless.department.api.DepartmentDirectory.DepartmentInfo;
import com.queueless.department.api.DepartmentDirectory.VisitType;
import com.queueless.doctor.api.DoctorDirectory;
import com.queueless.doctor.api.DoctorDirectory.DoctorInfo;
import com.queueless.patient.api.PatientDirectory;
import com.queueless.patient.api.PatientDirectory.PatientInfo;
import com.queueless.queue.application.LineForecast.Forecast;
import com.queueless.queue.application.QueueSnapshot.Entry;
import com.queueless.queue.domain.Queue;
import com.queueless.queue.domain.QueueDay;
import com.queueless.queue.domain.QueueToken;
import com.queueless.queue.domain.ServiceCounter;
import com.queueless.queue.domain.TokenStatus;
import com.queueless.queue.persistence.QueueDayRepository;
import com.queueless.queue.persistence.QueueRepository;
import com.queueless.queue.persistence.QueueTokenRepository;
import com.queueless.queue.persistence.ServiceCounterRepository;
import com.queueless.scheduling.api.WaitRange;
import com.queueless.shared.security.CurrentUser;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The live view of queues for staff. */
@Service
@Transactional(readOnly = true)
public class QueueBoard {

    private static final String VIEW = "hasAuthority('QUEUE_VIEW')";
    private static final List<TokenStatus> DISPLAY_ORDER = List.of(TokenStatus.IN_SERVICE, TokenStatus.CALLED,
            TokenStatus.WAITING, TokenStatus.ON_HOLD, TokenStatus.SKIPPED);

    private final QueueRepository queues;
    private final QueueDayRepository dayRows;
    private final QueueTokenRepository tokens;
    private final ServiceCounterRepository counters;
    private final QueueDays days;
    private final QueueAccess access;
    private final LineForecast forecasts;
    private final PatientDirectory patients;
    private final DoctorDirectory doctors;
    private final DepartmentDirectory departments;
    private final ActorNames names;
    private final JdbcClient jdbc;
    private final Clock clock;

    QueueBoard(QueueRepository queues, QueueDayRepository dayRows, QueueTokenRepository tokens,
               ServiceCounterRepository counters, QueueDays days, QueueAccess access, LineForecast forecasts,
               PatientDirectory patients, DoctorDirectory doctors, DepartmentDirectory departments, ActorNames names,
               JdbcClient jdbc, Clock clock) {
        this.queues = queues;
        this.dayRows = dayRows;
        this.tokens = tokens;
        this.counters = counters;
        this.days = days;
        this.access = access;
        this.forecasts = forecasts;
        this.patients = patients;
        this.doctors = doctors;
        this.departments = departments;
        this.names = names;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Names used by every lane of a board, read once. */
    private record Lookup(Map<UUID, DoctorInfo> doctors, Map<UUID, DepartmentInfo> departments,
                          Map<UUID, VisitType> types, Map<UUID, ServiceCounter> rooms) {
    }

    private Lookup lookup() {
        return new Lookup(byId(doctors.all(), DoctorInfo::id), byId(departments.all(), DepartmentInfo::id),
                byId(departments.visitTypes(), VisitType::id),
                byId(counters.findAllByOrderByName(), ServiceCounter::getId));
    }

    @PreAuthorize(VIEW)
    public QueueSnapshot one(CurrentUser user, UUID queueId) {
        return snapshot(user, access.doctorOf(user), access.open(user, queueId), lookup());
    }

    /** Every active queue the person works with, one lane each. */
    @PreAuthorize(VIEW)
    public List<QueueSnapshot> ofBranch(CurrentUser user, UUID branchId) {
        if (!user.coversBranch(branchId)) {
            throw QueueAccess.notFound();
        }
        DoctorInfo self = access.doctorOf(user);
        Lookup lookup = lookup();
        return queues.findAllByOrderByName().stream().filter(Queue::isActive)
                .filter(queue -> queue.getBranchId().equals(branchId) && access.covers(user, self, queue))
                .map(queue -> snapshot(user, self, queue, lookup)).toList();
    }

    private QueueSnapshot snapshot(CurrentUser user, DoctorInfo self, Queue queue, Lookup lookup) {
        LocalDate today = days.today(queue);
        Optional<QueueDay> found = dayRows.findByQueueIdAndServiceDate(queue.getId(), today);
        String department = lookup.departments().get(queue.getDepartmentId()).name();
        String doctor = queue.getDoctorId() == null ? null : lookup.doctors().get(queue.getDoctorId()).name();
        boolean pauses = user.may("QUEUE_CONTROL") || user.may("CONSULT");
        if (found.isEmpty()) {
            // Nobody has come yet, so there is no row for today.
            return new QueueSnapshot(queue.getId(), queue.getName(), queue.getCode(), queue.getBranchId(),
                    queue.getDepartmentId(), department, queue.getDoctorId(), doctor, today, QueueDay.Status.OPEN, null,
                    0, clock.instant(), pauses, user.may("QUEUE_CONTROL"), false, 0, 0, 0, List.of());
        }
        QueueDay day = found.get();
        List<QueueToken> active = tokens.findByQueueDayIdAndStatusIn(day.getId(), TokenService.ACTIVE);
        Forecast forecast = forecasts.of(queue, day, active);
        Instant now = clock.instant();
        Map<UUID, PatientInfo> people = patients.findAll(active.stream().map(QueueToken::getPatientId).toList());
        List<QueueToken> ordered = new ArrayList<>(active);
        ordered.sort(Comparator.<QueueToken>comparingInt(t -> DISPLAY_ORDER.indexOf(t.getStatus()))
                .thenComparingInt(t -> forecast.line().indexOf(t.getId())).thenComparing(QueueToken::getQueuedAt));
        List<Entry> entries = ordered.stream().map(t -> {
            PatientInfo patient = people.get(t.getPatientId());
            Instant call = forecast.calls().get(t.getId());
            int place = forecast.line().indexOf(t.getId());
            return new Entry(t.getId(), t.getCode(), t.getStatus(), t.getLane(), t.getUrgency(), t.isReturning(),
                    t.getPatientId(), patient.fullName(), patient.number(),
                    t.getConsultationTypeId() == null ? null : lookup.types().get(t.getConsultationTypeId()).name(),
                    t.getQueuedAt(), t.getWaitStartsAt(), t.getCalledAt(), t.getStartedAt(), t.getServingDoctorId(),
                    t.getServingDoctorId() == null ? null : lookup.doctors().get(t.getServingDoctorId()).name(),
                    t.getCounterId() == null ? null : lookup.rooms().get(t.getCounterId()).getName(),
                    place < 0 ? null : place + 1, call == null ? null : WaitRange.until(call, now),
                    access.allowed(user, self, day, t));
        }).toList();
        boolean open = day.getStatus() == QueueDay.Status.OPEN;
        boolean closed = day.getStatus() == QueueDay.Status.CLOSED;
        Counts counts = counts(day.getId());
        return new QueueSnapshot(queue.getId(), queue.getName(), queue.getCode(), queue.getBranchId(),
                queue.getDepartmentId(), department, queue.getDoctorId(), doctor, today, day.getStatus(),
                day.getPausedReason(), day.getRevision(), now, pauses && !closed, user.may("QUEUE_CONTROL") && !closed,
                user.may("TOKEN_CALL") && open && !forecast.line().isEmpty(), forecast.line().size(), counts.served(),
                counts.missed(), entries);
    }

    private record Counts(int served, int missed) {
    }

    private Counts counts(UUID dayId) {
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE status = 'COMPLETED') AS served,
                       count(*) FILTER (WHERE status = 'NO_SHOW') AS missed
                FROM queue_token WHERE queue_day_id = ?
                """).param(dayId).query(Counts.class).single();
    }

    public record HistoryEntry(String type, TokenStatus status, String actor, String reason, Instant at) {
    }

    @PreAuthorize(VIEW)
    public List<HistoryEntry> history(CurrentUser user, UUID tokenId) {
        QueueToken token = tokens.findInTenant(tokenId).orElseThrow(QueueAccess::notFound);
        access.open(user, tokens.findQueueId(token.getQueueDayId()));
        record Row(String type, TokenStatus toStatus, UUID actorId, String reason, Instant occurredAt) {
        }
        List<Row> rows = jdbc.sql("""
                SELECT type, to_status, actor_id, reason, occurred_at FROM queue_event
                WHERE token_id = ? ORDER BY occurred_at, id
                """).param(tokenId).query((rs, i) -> new Row(rs.getString("type"),
                TokenStatus.valueOf(rs.getString("to_status")), rs.getObject("actor_id", UUID.class),
                rs.getString("reason"), rs.getTimestamp("occurred_at").toInstant())).list();
        Map<UUID, String> actors = names.namesOf(rows.stream().map(Row::actorId).filter(id -> id != null).distinct().toList());
        return rows.stream().map(row -> new HistoryEntry(row.type(), row.toStatus(),
                row.actorId() == null ? null : actors.get(row.actorId()), row.reason(), row.occurredAt())).toList();
    }

    public record DoctorDay(UUID doctorId, int served, int waiting, int missed, Integer averageMinutes, Double rating) {
    }

    /** The signed-in doctor's numbers for today. */
    @PreAuthorize("hasAuthority('CONSULT')")
    public DoctorDay myDay(CurrentUser user) {
        DoctorInfo self = access.doctorOf(user);
        int waiting = 0;
        LocalDate today = null;
        for (Queue queue : queues.findAllByOrderByName()) {
            if (queue.isActive() && access.covers(user, self, queue)) {
                today = days.today(queue);
                waiting += dayRows.findByQueueIdAndServiceDate(queue.getId(), today)
                        .map(day -> tokens.findByQueueDayIdAndStatusIn(day.getId(), List.of(TokenStatus.WAITING)).size())
                        .orElse(0);
            }
        }
        if (today == null) {
            return new DoctorDay(self.id(), 0, 0, 0, null, null);
        }
        int people = waiting;
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE t.status = 'COMPLETED') AS served,
                       count(*) FILTER (WHERE t.status = 'NO_SHOW') AS missed,
                       round(avg(t.service_seconds) FILTER (WHERE t.status = 'COMPLETED' AND NOT t.auto_closed) / 60) AS minutes,
                       round(avg(f.rating), 1) AS rating
                FROM queue_token t LEFT JOIN feedback f ON f.token_id = t.id
                WHERE t.serving_doctor_id = ? AND t.service_date = ?
                """).params(self.id(), today).query((rs, i) -> new DoctorDay(self.id(), rs.getInt("served"), people,
                rs.getInt("missed"), rs.getObject("minutes") == null ? null : rs.getInt("minutes"),
                rs.getObject("rating") == null ? null : rs.getDouble("rating"))).single();
    }

    static <T> Map<UUID, T> byId(List<T> items, Function<T, UUID> id) {
        return items.stream().collect(Collectors.toMap(id, Function.identity()));
    }
}
