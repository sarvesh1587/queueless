package com.queueless.queue.application;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.department.api.DepartmentDirectory;
import com.queueless.department.api.DepartmentDirectory.DepartmentInfo;
import com.queueless.doctor.api.DoctorDirectory;
import com.queueless.doctor.api.DoctorDirectory.DoctorInfo;
import com.queueless.notification.api.NotificationType;
import com.queueless.notification.api.Notifications;
import com.queueless.queue.domain.Queue;
import com.queueless.queue.domain.QueueDay;
import com.queueless.queue.domain.QueuePolicy;
import com.queueless.queue.domain.QueueToken;
import com.queueless.queue.domain.TokenStatus;
import com.queueless.queue.persistence.QueuePolicyRepository;
import com.queueless.queue.persistence.QueueRepository;
import com.queueless.queue.persistence.QueueTokenRepository;
import com.queueless.scheduling.api.RankingPolicy;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.Constraints;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Setting queues up, and opening and closing them for the day. */
@Service
@Transactional
public class QueueService {

    private static final String CONFIGURE = "hasAuthority('QUEUE_CONFIGURE')";
    /** A doctor pauses their own line for a break. Closing the day is for managers. */
    private static final String PAUSE = "hasAnyAuthority('QUEUE_CONTROL', 'CONSULT')";

    private final QueueRepository queues;
    private final QueuePolicyRepository policies;
    private final QueueTokenRepository tokens;
    private final QueueDays days;
    private final QueueAccess access;
    private final QueueJournal journal;
    private final DepartmentDirectory departments;
    private final DoctorDirectory doctors;
    private final Notifications notifications;
    private final AuditRecorder audit;
    private final Clock clock;

    QueueService(QueueRepository queues, QueuePolicyRepository policies, QueueTokenRepository tokens, QueueDays days,
                 QueueAccess access, QueueJournal journal, DepartmentDirectory departments, DoctorDirectory doctors,
                 Notifications notifications, AuditRecorder audit, Clock clock) {
        this.queues = queues;
        this.policies = policies;
        this.tokens = tokens;
        this.days = days;
        this.access = access;
        this.journal = journal;
        this.departments = departments;
        this.doctors = doctors;
        this.notifications = notifications;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('QUEUE_VIEW')")
    public List<Queue> list(CurrentUser user) {
        DoctorInfo self = access.doctorOf(user);
        return queues.findAllByOrderByName().stream().filter(queue -> access.covers(user, self, queue)).toList();
    }

    @PreAuthorize(CONFIGURE)
    public Queue create(CurrentUser user, UUID departmentId, UUID doctorId, String name, String code,
                        boolean allowsRemoteJoin) {
        DepartmentInfo department = departments.find(departmentId).filter(DepartmentInfo::active)
                .orElseThrow(QueueAccess::notFound);
        if (doctorId != null) {
            doctors.find(doctorId).filter(DoctorInfo::active)
                    .filter(doctor -> doctor.departmentId().equals(departmentId)).orElseThrow(QueueAccess::notFound);
        }
        Queue saved = save(new Queue(department.branchId(), departmentId, doctorId, name, code, allowsRemoteJoin));
        policies.saveAndFlush(new QueuePolicy(saved.getId()));
        audit.record(user.userId(), "QUEUE_CREATED", "QUEUE", saved.getId());
        return saved;
    }

    @PreAuthorize(CONFIGURE)
    public Queue update(CurrentUser user, UUID id, String name, boolean allowsRemoteJoin, boolean active, int version) {
        Queue queue = access.open(user, id);
        if (queue.getVersion() != version) {
            throw new BusinessException(ErrorCode.STALE_VERSION);
        }
        if (!active && queue.isActive() && hasPeople(days.lockToday(queue))) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "People are still in this queue. Close its day first.");
        }
        queue.edit(name, allowsRemoteJoin, active);
        audit.record(user.userId(), "QUEUE_CHANGED", "QUEUE", id);
        return save(queue);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('QUEUE_VIEW')")
    public QueuePolicy policy(CurrentUser user, UUID id) {
        return policies.findOfQueue(access.open(user, id).getId()).orElseThrow();
    }

    @PreAuthorize(CONFIGURE)
    public QueuePolicy changePolicy(CurrentUser user, UUID id, RankingPolicy ranking, int graceMinutes,
                                    int urgentAlertMinutes, int version) {
        QueuePolicy policy = policies.findOfQueue(access.open(user, id).getId()).orElseThrow();
        if (policy.getVersion() != version) {
            throw new BusinessException(ErrorCode.STALE_VERSION);
        }
        policy.edit(ranking, graceMinutes, urgentAlertMinutes);
        audit.record(user.userId(), "QUEUE_POLICY_CHANGED", "QUEUE", id);
        return policies.saveAndFlush(policy);
    }

    @PreAuthorize(PAUSE)
    public void pause(CurrentUser user, UUID id, String reason) {
        control(user, id, "QUEUE_PAUSED", day -> {
            day.pause(reason);
            tokens.findByQueueDayIdAndStatusIn(day.getId(), List.of(TokenStatus.WAITING)).forEach(token ->
                    notifications.toPatient(token.getPatientId(), NotificationType.QUEUE_DELAYED,
                            Map.of("code", token.getCode())));
        });
    }

    @PreAuthorize(PAUSE)
    public void resume(CurrentUser user, UUID id) {
        control(user, id, "QUEUE_RESUMED", QueueDay::resume);
    }

    @PreAuthorize("hasAuthority('QUEUE_CONTROL')")
    public void close(CurrentUser user, UUID id) {
        control(user, id, "QUEUE_CLOSED", day -> close(day, user.userId()));
    }

    /** For the night job: a day nobody closed must not stay open. */
    public void closeForgotten(UUID dayId) {
        QueueDay day = days.lock(dayId);
        if (day.getStatus() != QueueDay.Status.CLOSED) {
            close(day, null);
            journal.changed(queues.findInTenant(day.getQueueId()).orElseThrow(), day);
        }
    }

    private void close(QueueDay day, UUID actorId) {
        day.close();
        for (QueueToken token : tokens.findByQueueDayIdAndStatusIn(day.getId(), TokenService.ACTIVE)) {
            TokenStatus from = token.getStatus();
            token.closeWithDay(clock.instant());
            journal.record(token, "DAY_CLOSED", from, actorId, null);
        }
    }

    private void control(CurrentUser user, UUID id, String action, Consumer<QueueDay> change) {
        Queue queue = access.open(user, id);
        QueueDay day = days.lockToday(queue);
        change.accept(day);
        journal.changed(queue, day);
        audit.record(user.userId(), action, "QUEUE", id);
    }

    private boolean hasPeople(QueueDay day) {
        return !tokens.findByQueueDayIdAndStatusIn(day.getId(), TokenService.ACTIVE).isEmpty();
    }

    private Queue save(Queue queue) {
        try {
            return queues.saveAndFlush(queue);
        } catch (DataIntegrityViolationException ex) {
            switch (Constraints.violated(ex)) {
                case "queue_one_per_doctor" -> throw new BusinessException(ErrorCode.ALREADY_EXISTS,
                        "This doctor already has a queue.");
                case "queue_one_pool_per_department" -> throw new BusinessException(ErrorCode.ALREADY_EXISTS,
                        "This department already has a shared queue.");
                default -> throw ex;
            }
        }
    }
}
