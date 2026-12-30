package com.queueless.notification.application;

import java.time.Duration;
import java.util.function.Predicate;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Circuit breakers for the outside providers. When half of the last ten attempts failed or took too long, sending stops
 * for 30 seconds, and then two attempts decide whether it goes on. Without this, each message of a backlog would wait
 * for its own timeout and hold up the messages for the other channel.
 *
 * <p>A refused attempt fails like any other: the event goes to its retry queue, so nothing is lost.
 */
@Component
class ProviderBreakers {

    private static final Logger log = LoggerFactory.getLogger(ProviderBreakers.class);

    private final CircuitBreakerRegistry registry = CircuitBreakerRegistry.ofDefaults();

    ProviderBreakers(MeterRegistry meters) {
        TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(registry).bindTo(meters);
    }

    /** {@code outage} tells a failure of the provider from a message it was right to refuse. */
    CircuitBreaker of(String provider, Predicate<Throwable> outage) {
        CircuitBreaker breaker = registry.circuitBreaker(provider, CircuitBreakerConfig.custom()
                .slidingWindowSize(10).minimumNumberOfCalls(5)
                .failureRateThreshold(50)
                .slowCallDurationThreshold(Duration.ofSeconds(4)).slowCallRateThreshold(80)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .permittedNumberOfCallsInHalfOpenState(2)
                .recordException(outage)
                .build());
        breaker.getEventPublisher().onStateTransition(event ->
                log.warn("Circuit breaker for {}: {}", provider, event.getStateTransition()));
        return breaker;
    }
}
