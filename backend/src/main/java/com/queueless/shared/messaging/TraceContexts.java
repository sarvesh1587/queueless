package com.queueless.shared.messaging;

import java.util.HashMap;
import java.util.Map;

import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.springframework.stereotype.Component;

/**
 * Reads the current trace in the W3C form. Tracing normally follows a thread, but an event is published later by
 * another one, so the trace has to be stored with it.
 */
@Component
class TraceContexts {

    static final String HEADER = "traceparent";

    private final Tracer tracer;
    private final Propagator propagator;

    TraceContexts(Tracer tracer, Propagator propagator) {
        this.tracer = tracer;
        this.propagator = propagator;
    }

    /** Null outside a trace, for example in a timed job. */
    String current() {
        TraceContext context = tracer.currentTraceContext().context();
        if (context == null) {
            return null;
        }
        Map<String, String> headers = new HashMap<>();
        propagator.inject(context, headers, Map::put);
        return headers.get(HEADER);
    }
}
