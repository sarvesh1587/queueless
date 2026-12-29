package com.queueless.shared.security;

import java.time.Duration;
import java.util.List;

import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Counts attempts in Redis, in fixed windows shared by all instances.
 * If Redis is down it lets requests through: the per-account lockout in PostgreSQL still stops password guessing.
 */
@Component
public class RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

    /** One script, so a counter can never be left without an expiry. */
    private static final RedisScript<Long> INCREMENT = new DefaultRedisScript<>("""
            local n = redis.call('INCR', KEYS[1])
            if n == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
            return n
            """, Long.class);

    private static final RedisScript<Long> DECREMENT = new DefaultRedisScript<>("""
            if tonumber(redis.call('GET', KEYS[1]) or '0') > 0 then return redis.call('DECR', KEYS[1]) end
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;

    public RateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Counts one attempt and refuses it when the window is already full. */
    public void acquire(String key, int limit, Duration window) {
        Long used;
        try {
            used = redis.execute(INCREMENT, List.of("rate:" + key), String.valueOf(window.toMillis()));
        } catch (DataAccessException ex) {
            log.warn("Rate limit not applied because Redis is unavailable: {}", ex.getClass().getSimpleName());
            return;
        }
        if (used != null && used > limit) {
            throw new BusinessException(ErrorCode.TOO_MANY_ATTEMPTS);
        }
    }

    /** Takes back one attempt, so that only failures use up a limit many people share. */
    public void release(String key) {
        try {
            redis.execute(DECREMENT, List.of("rate:" + key));
        } catch (DataAccessException ex) {
            log.warn("Rate limit not released because Redis is unavailable: {}", ex.getClass().getSimpleName());
        }
    }

    /** Forgets the attempts counted under a key, for example after a successful sign-in. */
    public void reset(String key) {
        try {
            redis.delete("rate:" + key);
        } catch (DataAccessException ex) {
            log.warn("Rate limit not reset because Redis is unavailable: {}", ex.getClass().getSimpleName());
        }
    }
}
