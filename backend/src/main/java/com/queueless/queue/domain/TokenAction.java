package com.queueless.queue.domain;

import java.util.Set;

/** What staff can do with a token, the permission it takes, and when it makes sense. */
public enum TokenAction {
    CALL("TOKEN_CALL", TokenStatus.WAITING, TokenStatus.SKIPPED),
    RECALL("TOKEN_CALL", TokenStatus.CALLED),
    SKIP("TOKEN_CALL", TokenStatus.CALLED),
    HOLD("TOKEN_CALL", TokenStatus.WAITING, TokenStatus.CALLED, TokenStatus.IN_SERVICE),
    RELEASE("TOKEN_CALL", TokenStatus.ON_HOLD, TokenStatus.SKIPPED),
    CANCEL("TOKEN_CALL", TokenStatus.WAITING, TokenStatus.CALLED, TokenStatus.ON_HOLD, TokenStatus.SKIPPED),
    NO_SHOW("TOKEN_CALL", TokenStatus.SKIPPED),
    REASSIGN("TOKEN_REASSIGN", TokenStatus.WAITING, TokenStatus.ON_HOLD, TokenStatus.SKIPPED),
    SET_URGENCY("URGENCY_SET", TokenStatus.WAITING, TokenStatus.CALLED, TokenStatus.ON_HOLD, TokenStatus.SKIPPED),
    START("CONSULT", TokenStatus.CALLED),
    COMPLETE("CONSULT", TokenStatus.IN_SERVICE);

    private final String permission;
    private final Set<TokenStatus> from;

    TokenAction(String permission, TokenStatus... from) {
        this.permission = permission;
        this.from = Set.of(from);
    }

    public String permission() {
        return permission;
    }

    public boolean fits(TokenStatus status) {
        return from.contains(status);
    }

    /** What happens in the room is up to the doctor in it. */
    public boolean needsServingDoctor(TokenStatus status) {
        return this == START || this == COMPLETE || (this == HOLD && status == TokenStatus.IN_SERVICE);
    }
}
