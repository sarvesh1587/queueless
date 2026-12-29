package com.queueless.shared.messaging;

import java.time.Duration;
import java.util.List;

import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Waiting times before the second, third and later attempts. */
@Validated
@ConfigurationProperties("queueless.messaging")
record MessagingProperties(@NotEmpty List<Duration> retryDelays) {
}
