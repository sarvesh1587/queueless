package com.queueless.queue.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UpdateTimestamp;

/** One queue on one date. Whoever changes anything in it holds this row's lock, so changes happen one by one. */
@Entity
public class QueueDay extends BaseEntity {

    public enum Status { OPEN, PAUSED, CLOSED }

    @TenantId
    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(updatable = false)
    private UUID queueId;

    @Column(updatable = false)
    private LocalDate serviceDate;

    @Enumerated(EnumType.STRING)
    private Status status;

    private int lastNumber;

    private long revision;

    private int streak;

    private String pausedReason;

    @UpdateTimestamp
    private Instant updatedAt;

    protected QueueDay() {
    }

    public int nextNumber() {
        return ++lastNumber;
    }

    public void touch() {
        revision++;
    }

    public void setStreak(int streak) {
        this.streak = streak;
    }

    public void pause(String reason) {
        change(Status.OPEN, Status.PAUSED, "Only an open queue can be paused.");
        pausedReason = reason == null || reason.isBlank() ? null : reason.strip();
    }

    public void resume() {
        change(Status.PAUSED, Status.OPEN, "This queue is not paused.");
        pausedReason = null;
    }

    public void close() {
        requireNotClosed();
        status = Status.CLOSED;
        pausedReason = null;
    }

    public void requireNotClosed() {
        if (status == Status.CLOSED) {
            throw new BusinessException(ErrorCode.QUEUE_CLOSED);
        }
    }

    public void requireOpen() {
        requireNotClosed();
        if (status == Status.PAUSED) {
            throw new BusinessException(ErrorCode.QUEUE_PAUSED);
        }
    }

    private void change(Status from, Status to, String refusal) {
        requireNotClosed();
        if (status != from) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, refusal);
        }
        status = to;
    }

    public UUID getQueueId() {
        return queueId;
    }

    public LocalDate getServiceDate() {
        return serviceDate;
    }

    public Status getStatus() {
        return status;
    }

    public long getRevision() {
        return revision;
    }

    public int getStreak() {
        return streak;
    }

    public String getPausedReason() {
        return pausedReason;
    }
}
