package com.queueless.shared.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("queueless.security")
public record SecurityProperties(
        @NotBlank String jwtSecret,
        @NotNull Duration accessTokenTtl,
        @NotNull Duration refreshTokenTtl,
        @NotNull Duration sessionMaxAge,
        @NotNull Duration refreshReuseGrace,
        boolean cookieSecure,
        List<String> allowedOrigins) {

    @AssertTrue(message = "JWT_SECRET must be at least 32 bytes long")
    public boolean isJwtSecretLongEnough() {
        return jwtSecret != null && jwtSecret.getBytes(StandardCharsets.UTF_8).length >= 32;
    }

    /** Keeps the secret out of logs and error reports. */
    @Override
    public String toString() {
        return "SecurityProperties[jwtSecret=***]";
    }
}
