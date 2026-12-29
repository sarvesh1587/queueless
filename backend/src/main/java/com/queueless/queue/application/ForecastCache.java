package com.queueless.queue.application;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.queueless.queue.application.LineForecast.Forecast;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps the calling order and the estimates of a line in Redis for a few seconds. One call to a room makes every phone,
 * desk and screen of that queue ask again, and all of them need the same forecast.
 *
 * <p>The revision of the day is part of the key, so a change to the line is never hidden: it simply uses another key and
 * nothing has to be deleted. Only identifiers and times are stored. Everything else a reader sees, such as names and
 * the state of each token, is read from PostgreSQL every time, and the next patient is always chosen there.
 */
@Component
class ForecastCache {

    /** Estimates also move with the clock, with bookings and with schedules, which have no revision here. */
    private static final int SECONDS = 10;
    private static final Duration PAUSE_AFTER_FAILURE = Duration.ofSeconds(10);
    private static final Logger log = LoggerFactory.getLogger(ForecastCache.class);

    private final StringRedisTemplate redis;
    private final JsonMapper json;
    private volatile long skipUntil = System.nanoTime();

    ForecastCache(StringRedisTemplate redis, JsonMapper json) {
        this.redis = redis;
        this.json = json;
    }

    /** {@code waiting} are the people the caller sees in the line, and a stored forecast is used only if it has the same. */
    Forecast get(UUID dayId, long revision, int rules, Instant now, Set<UUID> waiting, Supplier<Forecast> calculate) {
        // A transaction that writes sees its own changes, which nobody else may see before it commits.
        if (!TransactionSynchronizationManager.isCurrentTransactionReadOnly() || System.nanoTime() - skipUntil < 0) {
            return calculate.get();
        }
        String key = "forecast:%s:%d:%d:%d".formatted(dayId, revision, rules, now.getEpochSecond() / SECONDS);
        try {
            String stored = redis.opsForValue().get(key);
            if (stored != null) {
                Forecast forecast = json.readValue(stored, Forecast.class);
                // Another reader may have seen a newer line between its two queries.
                if (forecast.line().size() == waiting.size() && waiting.containsAll(forecast.line())) {
                    return forecast;
                }
            }
            Forecast forecast = calculate.get();
            redis.opsForValue().set(key, json.writeValueAsString(forecast), Duration.ofSeconds(SECONDS));
            return forecast;
        } catch (DataAccessException | JacksonException ex) {
            log.warn("Forecasts are calculated each time because Redis cannot be used: {}", ex.getClass().getSimpleName());
            skipUntil = System.nanoTime() + PAUSE_AFTER_FAILURE.toNanos();
            return calculate.get();
        }
    }
}
