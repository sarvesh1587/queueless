package com.queueless.queue.domain;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static com.queueless.queue.domain.TokenStatus.CALLED;
import static com.queueless.queue.domain.TokenStatus.CANCELLED;
import static com.queueless.queue.domain.TokenStatus.COMPLETED;
import static com.queueless.queue.domain.TokenStatus.IN_SERVICE;
import static com.queueless.queue.domain.TokenStatus.NO_SHOW;
import static com.queueless.queue.domain.TokenStatus.ON_HOLD;
import static com.queueless.queue.domain.TokenStatus.SKIPPED;
import static com.queueless.queue.domain.TokenStatus.WAITING;
import static org.assertj.core.api.Assertions.assertThat;

/** Checks all 64 combinations against the table in the plan, so an accidental extra transition fails too. */
class TokenStatusTest {

    private static final Map<TokenStatus, Set<TokenStatus>> PLANNED = Map.of(
            WAITING, Set.of(CALLED, ON_HOLD, CANCELLED),
            CALLED, Set.of(CALLED, IN_SERVICE, SKIPPED, ON_HOLD, CANCELLED),
            IN_SERVICE, Set.of(COMPLETED, ON_HOLD),
            ON_HOLD, Set.of(WAITING, CANCELLED),
            SKIPPED, Set.of(CALLED, WAITING, NO_SHOW, CANCELLED),
            COMPLETED, Set.of(), CANCELLED, Set.of(), NO_SHOW, Set.of());

    @ParameterizedTest
    @EnumSource
    void onlyPlannedTransitionsArePossible(TokenStatus from) {
        for (TokenStatus to : TokenStatus.values()) {
            assertThat(from.canBecome(to)).as("%s to %s", from, to).isEqualTo(PLANNED.get(from).contains(to));
        }
        assertThat(from.isFinal()).isEqualTo(PLANNED.get(from).isEmpty());
    }
}
