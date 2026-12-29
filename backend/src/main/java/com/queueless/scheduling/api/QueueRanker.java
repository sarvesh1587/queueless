package com.queueless.scheduling.api;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Decides who is next.
 *
 * <p>Tokens that authorised staff marked EMERGENCY come first, oldest first. Everyone else gets a score in minutes:
 *
 * <pre>
 * score = w + a * max(0, w - T) + min(B_max, b_urgency + b_appointment + b_returning)
 * </pre>
 *
 * where {@code w} is minutes waited, {@code T} is when aging speeds up and {@code a} by how much. The highest score is
 * next; equal scores go to the earlier token.
 *
 * <p><b>Why nobody waits for ever.</b> A bonus is a head start, and it is capped. Someone who arrives now can have at
 * most {@code B_max} points, while a waiting person's score only grows. Once that score passes {@code B_max}, no later
 * arrival can overtake them, except an emergency. With the default settings this happens after 105 minutes.
 *
 * <p><b>Streaks.</b> A steady flow of booked and priority patients could still hold back walk-ins for that long. So
 * after {@code streakLimit} such calls in a row, the next call goes to the best placed walk-in who has waited
 * {@code streakWaitMinutes}, unless an urgent patient or an emergency is on top.
 *
 * <p>This class only orders people. It never judges how ill anyone is.
 */
public final class QueueRanker {

    public enum Reason { EMERGENCY, URGENT, PRIORITY, APPOINTMENT, FAIR_TURN, WAITING_TIME }

    public record Choice(WaitingToken token, Reason reason) {
    }

    private final RankingPolicy policy;

    public QueueRanker(RankingPolicy policy) {
        this.policy = policy;
    }

    public double score(WaitingToken token, Instant now) {
        // Negative for a booked patient who is early, so coming early gains nothing over other arrivals.
        double waited = Duration.between(token.waitingFrom(), now).toMillis() / 60_000.0;
        double aging = policy.agingFactor() * Math.max(0, waited - policy.agingAfterMinutes());
        return waited + aging + bonus(token);
    }

    private int bonus(WaitingToken token) {
        int urgency = switch (token.urgency()) {
            case ROUTINE, EMERGENCY -> 0;
            case PRIORITY -> policy.priorityBonus();
            case URGENT -> policy.urgentBonus();
        };
        return Math.min(policy.maxBonus(), urgency
                + (token.booked() ? policy.appointmentBonus() : 0)
                + (token.returning() ? policy.returningBonus() : 0));
    }

    private Comparator<WaitingToken> order(Instant now) {
        return (a, b) -> {
            boolean emergencyA = a.urgency() == Urgency.EMERGENCY;
            boolean emergencyB = b.urgency() == Urgency.EMERGENCY;
            if (emergencyA != emergencyB) {
                return emergencyA ? -1 : 1;
            }
            int first = emergencyA ? a.waitingFrom().compareTo(b.waitingFrom())
                    : Double.compare(score(b, now), score(a, now));
            return first != 0 ? first : Integer.compare(a.order(), b.order());
        };
    }

    /** {@code streak} counts booked or priority tokens called in a row since the last walk-in. */
    public Optional<Choice> next(List<WaitingToken> waiting, Instant now, int streak) {
        Comparator<WaitingToken> order = order(now);
        Optional<WaitingToken> top = waiting.stream().min(order);
        if (top.isEmpty()) {
            return Optional.empty();
        }
        boolean mayYield = !top.get().isPlain()
                && top.get().urgency() != Urgency.EMERGENCY && top.get().urgency() != Urgency.URGENT;
        if (streak >= policy.streakLimit() && mayYield) {
            Instant longEnough = now.minus(Duration.ofMinutes(policy.streakWaitMinutes()));
            Optional<WaitingToken> walkIn = waiting.stream()
                    .filter(token -> token.isPlain() && !token.waitingFrom().isAfter(longEnough)).min(order);
            if (walkIn.isPresent()) {
                return Optional.of(new Choice(walkIn.get(), Reason.FAIR_TURN));
            }
        }
        return Optional.of(new Choice(top.get(), reason(top.get())));
    }

    /** Everyone waiting, in the order they would be called if nobody else came. */
    public List<WaitingToken> line(List<WaitingToken> waiting, Instant now, int streak) {
        List<WaitingToken> left = new ArrayList<>(waiting);
        List<WaitingToken> line = new ArrayList<>(left.size());
        int calledInARow = streak;
        while (!left.isEmpty()) {
            WaitingToken next = next(left, now, calledInARow).orElseThrow().token();
            calledInARow = streakAfter(next, calledInARow);
            left.remove(next);
            line.add(next);
        }
        return line;
    }

    public int streakAfter(WaitingToken called, int streak) {
        return called.isPlain() ? 0 : streak + 1;
    }

    private static Reason reason(WaitingToken token) {
        return switch (token.urgency()) {
            case EMERGENCY -> Reason.EMERGENCY;
            case URGENT -> Reason.URGENT;
            case PRIORITY -> Reason.PRIORITY;
            case ROUTINE -> token.booked() ? Reason.APPOINTMENT : Reason.WAITING_TIME;
        };
    }
}
