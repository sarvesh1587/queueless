package com.queueless.queue.application;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.queueless.branch.api.BranchDirectory;
import com.queueless.branch.api.BranchDirectory.BranchInfo;
import com.queueless.department.api.DepartmentDirectory;
import com.queueless.department.api.DepartmentDirectory.DepartmentInfo;
import com.queueless.doctor.api.DoctorDirectory;
import com.queueless.doctor.api.DoctorDirectory.DoctorInfo;
import com.queueless.patient.api.PatientDirectory;
import com.queueless.queue.application.LineForecast.Forecast;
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
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What a patient sees of the line: their own place, and other people only as token codes. */
@Service
@Transactional(readOnly = true)
@PreAuthorize("hasAuthority('PATIENT_SELF')")
public class PatientQueueService {

    private static final int LINE_PREVIEW = 8;

    private final QueueRepository queues;
    private final QueueDayRepository dayRows;
    private final QueueTokenRepository tokens;
    private final ServiceCounterRepository counters;
    private final QueueDays days;
    private final LineForecast forecasts;
    private final PatientDirectory patients;
    private final DoctorDirectory doctors;
    private final DepartmentDirectory departments;
    private final BranchDirectory branches;
    private final JdbcClient jdbc;
    private final Clock clock;

    PatientQueueService(QueueRepository queues, QueueDayRepository dayRows, QueueTokenRepository tokens,
                        ServiceCounterRepository counters, QueueDays days, LineForecast forecasts,
                        PatientDirectory patients, DoctorDirectory doctors, DepartmentDirectory departments,
                        BranchDirectory branches, JdbcClient jdbc, Clock clock) {
        this.queues = queues;
        this.dayRows = dayRows;
        this.tokens = tokens;
        this.counters = counters;
        this.days = days;
        this.forecasts = forecasts;
        this.patients = patients;
        this.doctors = doctors;
        this.departments = departments;
        this.branches = branches;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Schema(requiredProperties = {"code", "status", "you"})
    public record LinePlace(String code, TokenStatus status, boolean you) {
    }

    @Schema(requiredProperties = {"id", "queueId", "code", "status", "lane", "queueName", "departmentName",
        "branchName", "queuedAt", "queueStatus", "calculatedAt", "line"})
    public record MyToken(UUID id, UUID queueId, String code, TokenStatus status, QueueToken.Lane lane, String queueName,
                          String departmentName, String branchName, String doctorName, String room, Instant queuedAt,
                          QueueDay.Status queueStatus, String pausedReason, Integer peopleAhead, WaitRange estimatedWait,
                          Instant calculatedAt, List<LinePlace> line) {
    }

    /** Tokens still in play today, with a view of the line around them. */
    public List<MyToken> active(CurrentUser user) {
        UUID patientId = self(user);
        return tokens.findOfPatient(patientId).stream().filter(token -> !token.getStatus().isFinal())
                .map(this::describe).toList();
    }

    private MyToken describe(QueueToken token) {
        QueueDay day = dayRows.findById(token.getQueueDayId()).orElseThrow();
        Queue queue = queues.findInTenant(day.getQueueId()).orElseThrow();
        List<QueueToken> active = tokens.findByQueueDayIdAndStatusIn(day.getId(), TokenService.ACTIVE);
        Forecast forecast = forecasts.of(queue, day, active);
        Map<UUID, QueueToken> byId = QueueBoard.byId(active, QueueToken::getId);
        List<QueueToken> line = new ArrayList<>(active.stream().filter(t -> t.getStatus() == TokenStatus.IN_SERVICE
                || t.getStatus() == TokenStatus.CALLED).toList());
        forecast.line().forEach(id -> line.add(byId.get(id)));
        int place = forecast.line().indexOf(token.getId());
        int shown = Math.max(LINE_PREVIEW, line.indexOf(token) + 2);
        Instant now = clock.instant();
        Instant call = forecast.calls().get(token.getId());
        UUID doctorId = token.getServingDoctorId() == null ? queue.getDoctorId() : token.getServingDoctorId();
        return new MyToken(token.getId(), queue.getId(), token.getCode(), token.getStatus(), token.getLane(),
                queue.getName(), departments.find(queue.getDepartmentId()).map(DepartmentInfo::name).orElseThrow(),
                branches.find(queue.getBranchId()).map(BranchInfo::name).orElseThrow(),
                doctorId == null ? null : doctors.find(doctorId).map(DoctorInfo::name).orElse(null),
                token.getCounterId() == null ? null
                        : counters.findInTenant(token.getCounterId()).map(ServiceCounter::getName).orElse(null),
                token.getQueuedAt(), day.getStatus(), day.getPausedReason(), place < 0 ? null : place,
                call == null ? null : WaitRange.until(call, now), now,
                line.stream().limit(shown).map(t -> new LinePlace(t.getCode(), t.getStatus(), t == token)).toList());
    }

    @Schema(requiredProperties = {"queueId", "name", "departmentName", "branchName", "open", "waiting"})
    public record JoinableQueue(UUID queueId, String name, String departmentName, String branchName, String doctorName,
                                boolean open, int waiting) {
    }

    /** Queues the hospital lets people join from home. */
    public List<JoinableQueue> joinable(CurrentUser user) {
        self(user);
        return queues.findAllByOrderByName().stream().filter(q -> q.isActive() && q.allowsRemoteJoin()).map(q -> {
            var day = dayRows.findByQueueIdAndServiceDate(q.getId(), days.today(q));
            return new JoinableQueue(q.getId(), q.getName(),
                    departments.find(q.getDepartmentId()).map(DepartmentInfo::name).orElseThrow(),
                    branches.find(q.getBranchId()).map(BranchInfo::name).orElseThrow(),
                    q.getDoctorId() == null ? null : doctors.find(q.getDoctorId()).map(DoctorInfo::name).orElse(null),
                    day.map(d -> d.getStatus() == QueueDay.Status.OPEN).orElse(true),
                    day.map(d -> tokens.findByQueueDayIdAndStatusIn(d.getId(), List.of(TokenStatus.WAITING)).size())
                            .orElse(0));
        }).toList();
    }

    @Schema(requiredProperties = {"id", "code", "status", "queueName", "departmentName", "queuedAt"})
    public record PastVisit(UUID id, String code, TokenStatus status, String queueName, String departmentName,
                            String doctorName, Instant queuedAt, Instant completedAt, Integer rating) {
    }

    /** Finished visits, newest first. Completed ones can be rated once. */
    public List<PastVisit> past(CurrentUser user) {
        UUID patientId = self(user);
        Map<UUID, Integer> ratings = new HashMap<>();
        jdbc.sql("SELECT token_id, rating FROM feedback WHERE patient_id = ?").param(patientId)
                .query(rs -> {
                    ratings.put(rs.getObject("token_id", UUID.class), rs.getInt("rating"));
                });
        return tokens.findOfPatient(patientId).stream().filter(token -> token.getStatus().isFinal()).map(token -> {
            Queue queue = queues.findInTenant(tokens.findQueueId(token.getQueueDayId())).orElseThrow();
            return new PastVisit(token.getId(), token.getCode(), token.getStatus(), queue.getName(),
                    departments.find(queue.getDepartmentId()).map(DepartmentInfo::name).orElseThrow(),
                    token.getServingDoctorId() == null ? null
                            : doctors.find(token.getServingDoctorId()).map(DoctorInfo::name).orElse(null),
                    token.getQueuedAt(), token.getCompletedAt(), ratings.get(token.getId()));
        }).toList();
    }

    @Transactional
    public void rate(CurrentUser user, UUID tokenId, int rating, String comment) {
        UUID patientId = self(user);
        QueueToken token = tokens.findInTenant(tokenId).filter(t -> t.getPatientId().equals(patientId))
                .orElseThrow(QueueAccess::notFound);
        if (token.getStatus() != TokenStatus.COMPLETED) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "You can rate a visit once it is completed.");
        }
        int added = jdbc.sql("""
                INSERT INTO feedback (organization_id, token_id, patient_id, rating, comment) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT DO NOTHING
                """).params(user.organizationId(), tokenId, patientId, rating,
                comment == null || comment.isBlank() ? null : comment.strip()).update();
        if (added == 0) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "You have already rated this visit.");
        }
    }

    private UUID self(CurrentUser user) {
        return patients.ofUser(user.userId()).orElseThrow(QueueAccess::notFound).id();
    }
}
