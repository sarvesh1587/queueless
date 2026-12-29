package com.queueless.shared.error;

/** An expected refusal. It is reported to the client as is and never logged as a fault. */
public class BusinessException extends RuntimeException {

    private final ErrorCode code;

    public BusinessException(ErrorCode code) {
        super(code.defaultMessage());
        this.code = code;
    }

    /** Explains this particular refusal. The text is shown to people, so it must name no patient. */
    public BusinessException(ErrorCode code, String detail) {
        super(detail);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
