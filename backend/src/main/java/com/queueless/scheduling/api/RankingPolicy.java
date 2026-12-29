package com.queueless.scheduling.api;

/** A queue's ranking rules. Bonuses are in minutes of waiting. {@link QueueRanker} explains how they work together. */
public record RankingPolicy(int appointmentBonus, int priorityBonus, int urgentBonus, int returningBonus, int maxBonus,
                            int agingAfterMinutes, double agingFactor, int streakLimit, int streakWaitMinutes) {

    public static final RankingPolicy DEFAULT = new RankingPolicy(30, 45, 120, 20, 150, 60, 1.0, 3, 30);
}
