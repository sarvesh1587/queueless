package com.queueless.shared.error;

import org.springframework.http.HttpStatus;

/** Stable codes clients can branch on. The wording of a message may change; a code may not. */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Some fields are not valid."),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "The request could not be read."),
    NOT_AUTHENTICATED(HttpStatus.UNAUTHORIZED, "Sign in to continue."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "The email or password is not correct."),
    TWO_FACTOR_REQUIRED(HttpStatus.UNAUTHORIZED, "Enter the code from your authenticator app."),
    SESSION_EXPIRED(HttpStatus.UNAUTHORIZED, "Your session has ended. Sign in again."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "You do not have permission to do this."),
    CSRF_REJECTED(HttpStatus.FORBIDDEN, "The security token is missing or out of date. Try again."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Not found."),
    CONFLICT(HttpStatus.CONFLICT, "This conflicts with existing data."),
    STALE_VERSION(HttpStatus.CONFLICT, "Someone else changed this record. Reload and try again."),
    EMAIL_ALREADY_REGISTERED(HttpStatus.CONFLICT, "An account with this email already exists."),
    RESET_LINK_INVALID(HttpStatus.UNPROCESSABLE_CONTENT, "This reset link has expired or was already used."),
    VERIFY_LINK_INVALID(HttpStatus.UNPROCESSABLE_CONTENT, "This link has expired or was already used."),
    TWO_FACTOR_INVALID(HttpStatus.UNPROCESSABLE_CONTENT, "This code is wrong or was already used."),
    PASSWORD_WRONG(HttpStatus.UNPROCESSABLE_CONTENT, "The password is not correct."),
    BUSY(HttpStatus.CONFLICT, "Someone else is changing this right now. Try again."),
    ALREADY_EXISTS(HttpStatus.CONFLICT, "This name or code is already in use."),
    IDEMPOTENCY_KEY_REUSED(HttpStatus.UNPROCESSABLE_CONTENT, "This request key was already used for something else."),
    RULE_VIOLATED(HttpStatus.UNPROCESSABLE_CONTENT, "This is not allowed right now."),
    APPLICATIONS_CLOSED(HttpStatus.UNPROCESSABLE_CONTENT, "New hospitals cannot apply at the moment."),
    SLOT_UNAVAILABLE(HttpStatus.CONFLICT, "This time is no longer free. Pick another one."),
    PATIENT_TIME_CONFLICT(HttpStatus.CONFLICT, "The patient already has an appointment at this time."),
    INVALID_TRANSITION(HttpStatus.UNPROCESSABLE_CONTENT, "This token cannot do that now."),
    QUEUE_CLOSED(HttpStatus.UNPROCESSABLE_CONTENT, "This queue is closed for today."),
    QUEUE_PAUSED(HttpStatus.UNPROCESSABLE_CONTENT, "This queue is paused."),
    QUEUE_EMPTY(HttpStatus.UNPROCESSABLE_CONTENT, "Nobody is waiting in this queue."),
    DOCTOR_BUSY(HttpStatus.CONFLICT, "This doctor already has a patient called."),
    ALREADY_IN_QUEUE(HttpStatus.CONFLICT, "This patient already has a token in this queue."),
    NO_QUEUE(HttpStatus.UNPROCESSABLE_CONTENT, "No queue is set up for this doctor or department."),
    LINK_CODE_INVALID(HttpStatus.UNPROCESSABLE_CONTENT, "This code is wrong, expired or already used."),
    TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Wait a few minutes and try again."),
    REQUEST_FAILED(HttpStatus.BAD_REQUEST, "The request could not be completed."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong on our side.");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
