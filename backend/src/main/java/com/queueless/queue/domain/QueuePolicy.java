package com.queueless.queue.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.queueless.scheduling.api.RankingPolicy;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Version;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.data.domain.Persistable;

@Entity
public class QueuePolicy implements Persistable<UUID> {

    @Id
    private UUID queueId;

    @TenantId
    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    private int appointmentBonus;
    private int priorityBonus;
    private int urgentBonus;
    private int returningBonus;
    private int maxBonus;
    private int agingAfterMinutes;
    private BigDecimal agingFactor;
    private int streakLimit;
    private int streakWaitMinutes;
    private int graceMinutes = 15;
    private int urgentAlertMinutes = 20;

    @Version
    private Integer version;

    @UpdateTimestamp
    private Instant updatedAt;

    protected QueuePolicy() {
    }

    public QueuePolicy(UUID queueId) {
        this.queueId = queueId;
        edit(RankingPolicy.DEFAULT, graceMinutes, urgentAlertMinutes);
    }

    public final void edit(RankingPolicy ranking, int graceMinutes, int urgentAlertMinutes) {
        this.appointmentBonus = ranking.appointmentBonus();
        this.priorityBonus = ranking.priorityBonus();
        this.urgentBonus = ranking.urgentBonus();
        this.returningBonus = ranking.returningBonus();
        this.maxBonus = ranking.maxBonus();
        this.agingAfterMinutes = ranking.agingAfterMinutes();
        this.agingFactor = BigDecimal.valueOf(ranking.agingFactor());
        this.streakLimit = ranking.streakLimit();
        this.streakWaitMinutes = ranking.streakWaitMinutes();
        this.graceMinutes = graceMinutes;
        this.urgentAlertMinutes = urgentAlertMinutes;
    }

    public RankingPolicy ranking() {
        return new RankingPolicy(appointmentBonus, priorityBonus, urgentBonus, returningBonus, maxBonus,
                agingAfterMinutes, agingFactor.doubleValue(), streakLimit, streakWaitMinutes);
    }

    @Override
    public UUID getId() {
        return queueId;
    }

    @Override
    public boolean isNew() {
        return version == null;
    }

    public int getGraceMinutes() {
        return graceMinutes;
    }

    public int getUrgentAlertMinutes() {
        return urgentAlertMinutes;
    }

    public int getVersion() {
        return version;
    }
}
