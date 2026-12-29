package com.queueless.notification.application;

import java.net.URI;
import java.nio.file.Path;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("queueless.sms")
record SmsProperties(@NotNull Mode mode, @NotNull Path captureDirectory, URI url, String username, String password,
                     String from) {

    enum Mode { CAPTURE, HTTP }

    @AssertTrue(message = "SMS_MODE http needs SMS_URL, SMS_USERNAME, SMS_PASSWORD and SMS_FROM")
    public boolean isComplete() {
        return mode == Mode.CAPTURE || (url != null && !url.toString().isBlank() && filled(username)
                && filled(password) && filled(from));
    }

    private static boolean filled(String value) {
        return value != null && !value.isBlank();
    }

    @Override
    public String toString() {
        return "SmsProperties[mode=" + mode + "]";
    }
}
