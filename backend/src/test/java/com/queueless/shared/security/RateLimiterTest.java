package com.queueless.shared.security;

import java.time.Duration;

import com.queueless.shared.error.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RateLimiterTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final RateLimiter limiter = new RateLimiter(redis);

    @Test
    void refusesOnlyBeyondTheLimit() {
        when(redis.execute(any(RedisScript.class), anyList(), any())).thenReturn(5L, 6L);
        assertThatCode(() -> limiter.acquire("k", 5, Duration.ofMinutes(1))).doesNotThrowAnyException();
        assertThatThrownBy(() -> limiter.acquire("k", 5, Duration.ofMinutes(1))).isInstanceOf(BusinessException.class);
    }

    @Test
    void anOutageOfRedisDoesNotStopSignIn() {
        when(redis.execute(any(RedisScript.class), anyList(), any()))
                .thenThrow(new RedisConnectionFailureException("down"));
        when(redis.delete("rate:k")).thenThrow(new RedisConnectionFailureException("down"));
        assertThatCode(() -> limiter.acquire("k", 5, Duration.ofMinutes(1))).doesNotThrowAnyException();
        assertThatCode(() -> limiter.reset("k")).doesNotThrowAnyException();
    }
}
