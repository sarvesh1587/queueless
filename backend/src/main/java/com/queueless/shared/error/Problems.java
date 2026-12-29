package com.queueless.shared.error;

import java.net.URI;

import com.queueless.shared.web.RequestIdFilter;
import org.slf4j.MDC;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

/** Builds the one RFC 9457 error shape used by controllers and by the security filters. */
public final class Problems {

    private Problems() {
    }

    public static ProblemDetail of(ErrorCode code) {
        return of(code, code.status(), code.defaultMessage());
    }

    public static ProblemDetail of(ErrorCode code, HttpStatusCode status, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create("urn:queueless:error:" + code.name().toLowerCase().replace('_', '-')));
        problem.setProperty("code", code.name());
        problem.setProperty("requestId", MDC.get(RequestIdFilter.MDC_KEY));
        return problem;
    }
}
