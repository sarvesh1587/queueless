package com.queueless.queue.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.queueless.scheduling.api.Urgency;
import com.queueless.scheduling.api.WaitingToken;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.persistence.EditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.hibernate.annotations.TenantId;

/** One person's place in a queue on one day. */
@Entity
public class QueueToken extends EditableEntity {

    public enum Lane { APPOINTMENT, WALK_IN, REMOTE }

    @TenantId
    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(updatable = false)
    private UUID issuedQueueDayId;

    private UUID queueDayId;

    @Column(updatable = false)
    private LocalDate serviceDate;

    @Column(updatable = false)
    private int number;

    @Column(updatable = false)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(updatable = false)
    private Lane lane;

    @Enumerated(EnumType.STRING)
    private TokenStatus status;

    @Enumerated(EnumType.STRING)
    private Urgency urgency = Urgency.ROUTINE;

    @Column(updatable = false)
    private UUID patientId;

    @Column(updatable = false)
    private UUID appointmentId;

    private boolean onTime;

    @Column(name = "is_returning")
    private boolean returning;

    private UUID consultationTypeId;

    private UUID servingDoctorId;

    private UUID counterId;

    private Instant waitStartsAt;

    private int waitedSeconds;

    private Instant queuedAt;

    private Instant firstCalledAt;

    private Instant calledAt;

    private Instant startedAt;

    private Instant completedAt;

    private int serviceSeconds;

    private int recallCount;

    private boolean autoClosed;

    private String endReason;

    private Instant firstEtaAt;

    private Instant approachingSentAt;

    private Instant urgentAlertAt;

    protected QueueToken() {
    }

    private QueueToken(QueueDay day, String queueCode, Lane lane, UUID patientId, UUID consultationTypeId,
                       UUID appointmentId, Instant waitStartsAt) {
        this.issuedQueueDayId = day.getId();
        this.queueDayId = day.getId();
        this.serviceDate = day.getServiceDate();
        this.number = day.nextNumber();
        this.code = "%s-%02d".formatted(queueCode, number);
        this.lane = lane;
        this.patientId = patientId;
        this.consultationTypeId = consultationTypeId;
        this.appointmentId = appointmentId;
        this.waitStartsAt = waitStartsAt;
        this.queuedAt = waitStartsAt;
        this.status = TokenStatus.WAITING;
    }

    public static QueueToken walkIn(QueueDay day, String queueCode, UUID patientId, UUID consultationTypeId,
                                    Urgency urgency, Instant now) {
        QueueToken token = new QueueToken(day, queueCode, Lane.WALK_IN, patientId, consultationTypeId, null, now);
        token.urgency = urgency;
        return token;
    }

    /** Joined from home: on hold until the person arrives, so nobody waits behind an empty chair. */
    public static QueueToken remote(QueueDay day, String queueCode, UUID patientId, Instant now) {
        QueueToken token = new QueueToken(day, queueCode, Lane.REMOTE, patientId, null, null, now);
        token.status = TokenStatus.ON_HOLD;
        return token;
    }

    /** On time, waiting counts from the booked time or arrival, whichever is later. Late, it is like a walk-in. */
    public static QueueToken forAppointment(QueueDay day, String queueCode, UUID patientId, UUID consultationTypeId,
                                            UUID appointmentId, Instant bookedFor, Duration grace, Instant now) {
        boolean onTime = !now.isAfter(bookedFor.plus(grace));
        Instant from = onTime && bookedFor.isAfter(now) ? bookedFor : now;
        QueueToken token = new QueueToken(day, queueCode, Lane.APPOINTMENT, patientId, consultationTypeId,
                appointmentId, from);
        token.onTime = onTime;
        return token;
    }

    private void become(TokenStatus next) {
        if (!status.canBecome(next)) {
            throw new BusinessException(ErrorCode.INVALID_TRANSITION, "Token " + code + " is "
                    + status.name().toLowerCase().replace('_', ' ') + ", so this is not possible.");
        }
        status = next;
    }

    public void call(UUID doctorId, UUID counterId, Instant now) {
        boolean again = status == TokenStatus.CALLED || status == TokenStatus.SKIPPED;
        become(TokenStatus.CALLED);
        this.servingDoctorId = doctorId;
        this.counterId = counterId;
        this.calledAt = now;
        if (firstCalledAt == null) {
            firstCalledAt = now;
        }
        if (again) {
            recallCount++;
        }
    }

    public void skip() {
        become(TokenStatus.SKIPPED);
    }

    public void hold(Instant now) {
        boolean fromRoom = status == TokenStatus.IN_SERVICE;
        become(TokenStatus.ON_HOLD);
        if (fromRoom) {
            serviceSeconds += secondsSince(startedAt, now);
            startedAt = null;
            returning = true;
            waitedSeconds = 0;
        } else {
            waitedSeconds = Math.max(0, secondsSince(waitStartsAt, now));
        }
        servingDoctorId = null;
        counterId = null;
    }

    /**
     * Back into the line. Time already waited before a hold is kept. Someone who missed their call, or has just
     * arrived after joining from home, starts waiting now.
     */
    public void release(Instant now) {
        boolean held = status == TokenStatus.ON_HOLD;
        boolean arriving = held && lane == Lane.REMOTE && firstCalledAt == null && waitedSeconds == 0;
        become(TokenStatus.WAITING);
        waitStartsAt = held ? now.minusSeconds(waitedSeconds) : now;
        if (arriving) {
            queuedAt = now;
        }
        waitedSeconds = 0;
        servingDoctorId = null;
        counterId = null;
    }

    public void start(Instant now) {
        become(TokenStatus.IN_SERVICE);
        startedAt = now;
    }

    public void complete(Instant now) {
        become(TokenStatus.COMPLETED);
        serviceSeconds += secondsSince(startedAt, now);
        completedAt = now;
    }

    public void cancel(String reason, Instant now) {
        become(TokenStatus.CANCELLED);
        endReason = reason;
        completedAt = now;
    }

    public void markNoShow(Instant now) {
        become(TokenStatus.NO_SHOW);
        completedAt = now;
    }

    /** At closing time nothing stays open. A forgotten consultation is flagged and left out of averages. */
    public void closeWithDay(Instant now) {
        switch (status) {
            case IN_SERVICE -> {
                complete(now);
                autoClosed = true;
            }
            case SKIPPED -> markNoShow(now);
            case WAITING, ON_HOLD, CALLED -> cancel("DAY_CLOSED", now);
            default -> throw new IllegalStateException("Token is already finished");
        }
    }

    /** The printed code and the time already waited move along. */
    public void moveTo(QueueDay target) {
        if (!status.canMoveQueue()) {
            throw new BusinessException(ErrorCode.INVALID_TRANSITION, "Token " + code + " cannot change queue now.");
        }
        queueDayId = target.getId();
        approachingSentAt = null;
        firstEtaAt = null;
    }

    public void setUrgency(Urgency urgency) {
        if (status.isFinal()) {
            throw new BusinessException(ErrorCode.INVALID_TRANSITION, "This visit is already over.");
        }
        this.urgency = urgency;
    }

    /** True the first time only, so a patient gets one such message. */
    public boolean announceApproaching(Instant now) {
        boolean first = approachingSentAt == null;
        approachingSentAt = first ? now : approachingSentAt;
        return first;
    }

    /** True once the token is urgent, has waited too long, and staff have not been told. */
    public boolean raiseUrgentAlert(int afterMinutes, Instant now) {
        boolean due = status == TokenStatus.WAITING && urgentAlertAt == null
                && (urgency == Urgency.URGENT || urgency == Urgency.EMERGENCY)
                && !waitStartsAt.plus(Duration.ofMinutes(afterMinutes)).isAfter(now);
        urgentAlertAt = due ? now : urgentAlertAt;
        return due;
    }

    /** Keeps the first estimate, to measure later how good it was. */
    public void rememberEstimate(Instant expected) {
        firstEtaAt = firstEtaAt == null ? expected : firstEtaAt;
    }

    public WaitingToken toWaiting() {
        return new WaitingToken(getId(), number, urgency, onTime, returning, waitStartsAt);
    }

    private static int secondsSince(Instant from, Instant now) {
        return (int) Duration.between(from, now).toSeconds();
    }

    public UUID getQueueDayId() {
        return queueDayId;
    }

    public LocalDate getServiceDate() {
        return serviceDate;
    }

    public int getNumber() {
        return number;
    }

    public String getCode() {
        return code;
    }

    public Lane getLane() {
        return lane;
    }

    public TokenStatus getStatus() {
        return status;
    }

    public Urgency getUrgency() {
        return urgency;
    }

    public UUID getPatientId() {
        return patientId;
    }

    public UUID getAppointmentId() {
        return appointmentId;
    }

    public boolean isReturning() {
        return returning;
    }

    public UUID getConsultationTypeId() {
        return consultationTypeId;
    }

    public UUID getServingDoctorId() {
        return servingDoctorId;
    }

    public UUID getCounterId() {
        return counterId;
    }

    public Instant getWaitStartsAt() {
        return waitStartsAt;
    }

    public Instant getQueuedAt() {
        return queuedAt;
    }

    /** False when the person is called back after a skip, a hold or another room. */
    public boolean isFirstCall() {
        return calledAt != null && calledAt.equals(firstCalledAt);
    }

    public Instant getCalledAt() {
        return calledAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public int getServiceSeconds() {
        return serviceSeconds;
    }
}
