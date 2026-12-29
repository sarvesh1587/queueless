package com.queueless.queue.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.department.api.DepartmentDirectory;
import com.queueless.department.api.DepartmentDirectory.VisitType;
import com.queueless.doctor.api.DoctorDirectory;
import com.queueless.doctor.api.DoctorDirectory.DoctorInfo;
import com.queueless.notification.api.NotificationType;
import com.queueless.notification.api.Notifications;
import com.queueless.patient.api.PatientDirectory;
import com.queueless.patient.api.PatientDirectory.PatientInfo;
import com.queueless.queue.api.CheckIns;
import com.queueless.queue.domain.Queue;
import com.queueless.queue.domain.QueueDay;
import com.queueless.queue.domain.QueuePolicy;
import com.queueless.queue.domain.QueueToken;
import com.queueless.queue.domain.ServiceCounter;
import com.queueless.queue.domain.TokenAction;
import com.queueless.queue.domain.TokenStatus;
import com.queueless.queue.persistence.QueuePolicyRepository;
import com.queueless.queue.persistence.QueueRepository;
import com.queueless.queue.persistence.QueueTokenRepository;
import com.queueless.queue.persistence.ServiceCounterRepository;
import com.queueless.scheduling.api.QueueRanker;
import com.queueless.scheduling.api.Urgency;
import com.queueless.scheduling.api.WaitingToken;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import com.queueless.shared.security.RateLimiter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Everything that changes a token. Each command locks the queue's day first and reads the token after that, so two
 * people pressing buttons at the same moment are served one after the other and always see the latest state.
 */
@Service
@Transactional
public class TokenService implements CheckIns {

    static final List<TokenStatus> ACTIVE = List.of(TokenStatus.WAITING, TokenStatus.CALLED, TokenStatus.IN_SERVICE,
            TokenStatus.ON_HOLD, TokenStatus.SKIPPED);

    private final QueueRepository queues;
    private final QueuePolicyRepository policies;
    private final QueueTokenRepository tokens;
    private final ServiceCounterRepository counters;
    private final QueueDays days;
    private final QueueAccess access;
    private final QueueJournal journal;
    private final ServiceTimeStats stats;
    private final PatientDirectory patients;
    private final DoctorDirectory doctors;
    private final DepartmentDirectory departments;
    private final Notifications notifications;
    private final AuditRecorder audit;
    private final RateLimiter limiter;
    private final Clock clock;

    TokenService(QueueRepository queues, QueuePolicyRepository policies, QueueTokenRepository tokens,
                 ServiceCounterRepository counters, QueueDays days, QueueAccess access, QueueJournal journal,
                 ServiceTimeStats stats, PatientDirectory patients, DoctorDirectory doctors,
                 DepartmentDirectory departments, Notifications notifications, AuditRecorder audit, RateLimiter limiter,
                 Clock clock) {
        this.queues = queues;
        this.policies = policies;
        this.tokens = tokens;
        this.counters = counters;
        this.days = days;
        this.access = access;
        this.journal = journal;
        this.stats = stats;
        this.patients = patients;
        this.doctors = doctors;
        this.departments = departments;
        this.notifications = notifications;
        this.audit = audit;
        this.limiter = limiter;
        this.clock = clock;
    }

    /** What the person who pressed the button needs to know. */
    public record Issued(UUID id, UUID queueId, String code, TokenStatus status) {
        static Issued of(Queue queue, QueueToken token) {
            return new Issued(token.getId(), queue.getId(), token.getCode(), token.getStatus());
        }
    }

    // ---- Joining a queue

    @PreAuthorize("hasAuthority('TOKEN_ISSUE')")
    public Issued walkIn(CurrentUser user, UUID queueId, UUID patientId, UUID consultationTypeId, Urgency urgency) {
        Queue queue = active(access.open(user, queueId));
        Urgency recorded = urgency == null ? Urgency.ROUTINE : urgency;
        if (recorded != Urgency.ROUTINE && !user.may(TokenAction.SET_URGENCY.permission())) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED, "You are not authorised to record urgency.");
        }
        PatientInfo patient = patients.find(patientId).orElseThrow(QueueAccess::notFound);
        if (consultationTypeId != null) {
            departments.visitType(consultationTypeId).filter(VisitType::active)
                    .filter(type -> type.departmentId().equals(queue.getDepartmentId()))
                    .orElseThrow(QueueAccess::notFound);
        }
        QueueDay day = lineFor(queue, patient.id());
        QueueToken token = QueueToken.walkIn(day, queue.getCode(), patient.id(), consultationTypeId, recorded,
                clock.instant());
        if (recorded != Urgency.ROUTINE) {
            audit.record(user.userId(), "URGENCY_SET_" + recorded, "TOKEN", null);
        }
        return add(queue, day, token, user.userId());
    }

    /** From home. The token waits on hold until reception marks the person as arrived. */
    @PreAuthorize("hasAuthority('PATIENT_SELF')")
    public Issued joinRemotely(CurrentUser user, UUID queueId) {
        limiter.acquire("queue-join:" + user.userId(), 10, Duration.ofHours(1));
        Queue queue = queues.findInTenant(queueId).filter(Queue::isActive).filter(Queue::allowsRemoteJoin)
                .orElseThrow(QueueAccess::notFound);
        QueueDay day = lineFor(queue, self(user).id());
        day.requireOpen();
        return add(queue, day, QueueToken.remote(day, queue.getCode(), self(user).id(), clock.instant()), user.userId());
    }

    @Override
    public void arrive(UUID actorId, BookedVisit visit) {
        Queue queue = queues.findByDoctorIdAndActiveTrue(visit.doctorId())
                .or(() -> queues.findPool(visit.departmentId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.NO_QUEUE));
        QueueDay day = lineFor(queue, visit.patientId());
        Duration grace = Duration.ofMinutes(policy(queue).getGraceMinutes());
        add(queue, day, QueueToken.forAppointment(day, queue.getCode(), visit.patientId(), visit.consultationTypeId(),
                visit.appointmentId(), visit.bookedFor(), grace, clock.instant()), actorId);
    }

    private QueueDay lineFor(Queue queue, UUID patientId) {
        QueueDay day = days.lockToday(queue);
        day.requireNotClosed();
        if (tokens.isInLine(day.getId(), patientId, ACTIVE)) {
            throw new BusinessException(ErrorCode.ALREADY_IN_QUEUE);
        }
        return day;
    }

    private Issued add(Queue queue, QueueDay day, QueueToken token, UUID actorId) {
        journal.record(token, "ISSUED", null, actorId, null);
        journal.changed(queue, day);
        return Issued.of(queue, token);
    }

    // ---- Calling

    @PreAuthorize("hasAuthority('TOKEN_CALL')")
    public Issued callNext(CurrentUser user, UUID queueId, UUID doctorId, UUID counterId) {
        Queue queue = active(access.open(user, queueId));
        QueueDay day = days.lockToday(queue);
        day.requireOpen();
        DoctorInfo doctor = callingDoctor(user, queue, doctorId);
        requireFree(doctor, day);
        List<QueueToken> line = tokens.findByQueueDayIdAndStatusIn(day.getId(), List.of(TokenStatus.WAITING));
        QueueRanker ranker = new QueueRanker(policy(queue).ranking());
        QueueRanker.Choice choice = ranker.next(line.stream().map(QueueToken::toWaiting).toList(), clock.instant(),
                day.getStreak()).orElseThrow(() -> new BusinessException(ErrorCode.QUEUE_EMPTY));
        QueueToken token = line.stream().filter(t -> t.getId().equals(choice.token().id())).findFirst().orElseThrow();
        call(queue, day, token, doctor, counterId, choice.token(), user.userId(), choice.reason().name());
        return Issued.of(queue, token);
    }

    /** Picks someone out of turn, so it goes into the audit log. */
    @PreAuthorize("hasAuthority('TOKEN_CALL')")
    public Issued call(CurrentUser user, UUID tokenId, UUID doctorId, UUID counterId, String reason) {
        return change(user, tokenId, TokenAction.CALL, (place, token) -> {
            place.day().requireOpen();
            DoctorInfo doctor = callingDoctor(user, place.queue(), doctorId);
            requireFree(doctor, place.day());
            call(place.queue(), place.day(), token, doctor, counterId, token.toWaiting(), user.userId(), reason);
            audit.record(user.userId(), "TOKEN_CALLED_OUT_OF_TURN", "TOKEN", tokenId);
        });
    }

    private void call(Queue queue, QueueDay day, QueueToken token, DoctorInfo doctor, UUID counterId,
                      WaitingToken ranked, UUID actorId, String reason) {
        TokenStatus from = token.getStatus();
        day.setStreak(new QueueRanker(policy(queue).ranking()).streakAfter(ranked, day.getStreak()));
        token.call(doctor.id(), room(queue, doctor, counterId), clock.instant());
        journal.record(token, "CALLED", from, actorId, reason);
        tellPatient(token);
        journal.changed(queue, day);
    }

    private void tellPatient(QueueToken token) {
        String room = token.getCounterId() == null ? "the reception desk"
                : counters.findInTenant(token.getCounterId()).map(ServiceCounter::getName).orElseThrow();
        notifications.toPatient(token.getPatientId(), NotificationType.TOKEN_CALLED,
                Map.of("code", token.getCode(), "room", room));
    }

    /** A doctor calls for themselves. Reception calls for the queue's doctor, or names one for a shared queue. */
    private DoctorInfo callingDoctor(CurrentUser user, Queue queue, UUID doctorId) {
        DoctorInfo self = access.doctorOf(user);
        if (self != null) {
            return self;
        }
        UUID wanted = queue.getDoctorId() != null ? queue.getDoctorId() : doctorId;
        if (wanted == null) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "Choose the doctor who will see the patient.");
        }
        return doctors.find(wanted).filter(DoctorInfo::active)
                .filter(doctor -> doctor.departmentId().equals(queue.getDepartmentId()))
                .orElseThrow(QueueAccess::notFound);
    }

    private void requireFree(DoctorInfo doctor, QueueDay day) {
        if (tokens.isDoctorWith(doctor.id(), day.getServiceDate(), TokenStatus.CALLED)) {
            throw new BusinessException(ErrorCode.DOCTOR_BUSY);
        }
    }

    private UUID room(Queue queue, DoctorInfo doctor, UUID counterId) {
        List<ServiceCounter> rooms = counters.findAllByOrderByName().stream()
                .filter(room -> room.isActive() && room.getBranchId().equals(queue.getBranchId())).toList();
        if (counterId != null) {
            return rooms.stream().map(ServiceCounter::getId).filter(counterId::equals).findFirst()
                    .orElseThrow(QueueAccess::notFound);
        }
        return rooms.stream().filter(room -> doctor.id().equals(room.getCurrentDoctorId())).map(ServiceCounter::getId)
                .findFirst().orElse(null);
    }

    @PreAuthorize("hasAuthority('TOKEN_CALL')")
    public Issued recall(CurrentUser user, UUID tokenId) {
        return change(user, tokenId, TokenAction.RECALL, (place, token) -> {
            token.call(token.getServingDoctorId(), token.getCounterId(), clock.instant());
            finish(place, token, "RECALLED", TokenStatus.CALLED, user, null);
            tellPatient(token);
        });
    }

    // ---- Everything else

    @PreAuthorize("hasAuthority('TOKEN_CALL')")
    public Issued skip(CurrentUser user, UUID tokenId) {
        return simple(user, tokenId, TokenAction.SKIP, "SKIPPED", null, (token, now) -> token.skip());
    }

    @PreAuthorize("hasAuthority('TOKEN_CALL')")
    public Issued hold(CurrentUser user, UUID tokenId, String reason) {
        return simple(user, tokenId, TokenAction.HOLD, "HELD", reason, QueueToken::hold);
    }

    @PreAuthorize("hasAuthority('TOKEN_CALL')")
    public Issued release(CurrentUser user, UUID tokenId) {
        return simple(user, tokenId, TokenAction.RELEASE, "RELEASED", null, QueueToken::release);
    }

    @PreAuthorize("hasAuthority('TOKEN_CALL')")
    public Issued cancel(CurrentUser user, UUID tokenId, String reason) {
        return simple(user, tokenId, TokenAction.CANCEL, "CANCELLED", reason, (token, now) -> token.cancel("STAFF", now));
    }

    @PreAuthorize("hasAuthority('TOKEN_CALL')")
    public Issued noShow(CurrentUser user, UUID tokenId) {
        return simple(user, tokenId, TokenAction.NO_SHOW, "NO_SHOW", null, QueueToken::markNoShow);
    }

    @PreAuthorize("hasAuthority('CONSULT')")
    public Issued start(CurrentUser user, UUID tokenId) {
        return simple(user, tokenId, TokenAction.START, "STARTED", null, QueueToken::start);
    }

    @PreAuthorize("hasAuthority('CONSULT')")
    public Issued complete(CurrentUser user, UUID tokenId) {
        return simple(user, tokenId, TokenAction.COMPLETE, "COMPLETED", null, (token, now) -> {
            token.complete(now);
            int planned = Optional.ofNullable(token.getConsultationTypeId()).flatMap(departments::visitType)
                    .map(VisitType::durationMinutes).orElse(LineForecast.DEFAULT_MINUTES);
            stats.learn(token.getServingDoctorId(), token.getConsultationTypeId(), token.getServiceSeconds(), planned);
        });
    }

    /** Recorded by staff the hospital has authorised. It is never worked out by the software. */
    @PreAuthorize("hasAuthority('URGENCY_SET')")
    public Issued setUrgency(CurrentUser user, UUID tokenId, Urgency urgency, String reason) {
        return change(user, tokenId, TokenAction.SET_URGENCY, (place, token) -> {
            token.setUrgency(urgency);
            audit.record(user.userId(), "URGENCY_SET_" + urgency, "TOKEN", tokenId);
            finish(place, token, "URGENCY_" + urgency, token.getStatus(), user, reason);
        });
    }

    /** Both queues are locked in the order of their IDs, so two opposite moves cannot block each other. */
    @PreAuthorize("hasAuthority('TOKEN_REASSIGN')")
    public Issued reassign(CurrentUser user, UUID tokenId, UUID targetQueueId, String reason) {
        UUID sourceDayId = tokens.findQueueDayId(tokenId).orElseThrow(QueueAccess::notFound);
        Queue target = active(access.open(user, targetQueueId));
        UUID sourceQueueId = tokens.findQueueId(sourceDayId);
        if (sourceQueueId.equals(targetQueueId)) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "The token is already in this queue.");
        }
        QueueDay source;
        QueueDay destination;
        if (sourceQueueId.compareTo(targetQueueId) < 0) {
            source = days.lock(sourceDayId);
            destination = days.lockToday(target);
        } else {
            destination = days.lockToday(target);
            source = days.lock(sourceDayId);
        }
        Queue from = access.open(user, sourceQueueId);
        if (!from.getBranchId().equals(target.getBranchId())) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "Tokens can move only within one branch.");
        }
        source.requireNotClosed();
        destination.requireNotClosed();
        if (!source.getServiceDate().equals(destination.getServiceDate())) {
            throw new BusinessException(ErrorCode.QUEUE_CLOSED);
        }
        QueueToken token = tokenIn(tokenId, sourceDayId);
        access.require(user, token, TokenAction.REASSIGN);
        if (tokens.isInLine(destination.getId(), token.getPatientId(), ACTIVE)) {
            throw new BusinessException(ErrorCode.ALREADY_IN_QUEUE);
        }
        token.moveTo(destination);
        journal.record(token, "REASSIGNED", token.getStatus(), user.userId(), reason);
        journal.changed(from, source);
        journal.changed(target, destination);
        audit.record(user.userId(), "TOKEN_REASSIGNED", "TOKEN", tokenId);
        return Issued.of(target, token);
    }

    /** A patient gives up their own place. */
    @PreAuthorize("hasAuthority('PATIENT_SELF')")
    public void leave(CurrentUser user, UUID tokenId) {
        UUID dayId = tokens.findQueueDayId(tokenId).orElseThrow(QueueAccess::notFound);
        QueueDay day = days.lock(dayId);
        QueueToken token = tokenIn(tokenId, dayId);
        if (!token.getPatientId().equals(self(user).id())) {
            throw QueueAccess.notFound();
        }
        day.requireNotClosed();
        TokenStatus from = token.getStatus();
        token.cancel("PATIENT", clock.instant());
        journal.record(token, "CANCELLED", from, user.userId(), null);
        journal.changed(queues.findInTenant(day.getQueueId()).orElseThrow(), day);
    }

    record Place(Queue queue, QueueDay day) {
    }

    private Issued simple(CurrentUser user, UUID tokenId, TokenAction action, String event, String reason,
                          BiConsumer<QueueToken, Instant> work) {
        return change(user, tokenId, action, (place, token) -> {
            TokenStatus from = token.getStatus();
            work.accept(token, clock.instant());
            finish(place, token, event, from, user, reason);
        });
    }

    private void finish(Place place, QueueToken token, String event, TokenStatus from, CurrentUser user, String reason) {
        journal.record(token, event, from, user.userId(), reason);
        journal.changed(place.queue(), place.day());
    }

    private Issued change(CurrentUser user, UUID tokenId, TokenAction action, BiConsumer<Place, QueueToken> work) {
        UUID dayId = tokens.findQueueDayId(tokenId).orElseThrow(QueueAccess::notFound);
        QueueDay day = days.lock(dayId);
        Queue queue = access.open(user, day.getQueueId());
        QueueToken token = tokenIn(tokenId, dayId);
        access.require(user, token, action);
        day.requireNotClosed();
        work.accept(new Place(queue, day), token);
        return Issued.of(queue, token);
    }

    /** The token may have moved to another queue while this command waited for the lock. */
    private QueueToken tokenIn(UUID tokenId, UUID dayId) {
        QueueToken token = tokens.findInTenant(tokenId).orElseThrow(QueueAccess::notFound);
        if (!token.getQueueDayId().equals(dayId)) {
            throw new BusinessException(ErrorCode.BUSY);
        }
        return token;
    }

    private QueuePolicy policy(Queue queue) {
        return policies.findOfQueue(queue.getId()).orElseThrow();
    }

    private PatientInfo self(CurrentUser user) {
        return patients.ofUser(user.userId()).orElseThrow(QueueAccess::notFound);
    }

    private static Queue active(Queue queue) {
        if (!queue.isActive()) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "This queue is no longer in use.");
        }
        return queue;
    }
}
