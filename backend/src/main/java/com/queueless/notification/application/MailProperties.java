package com.queueless.notification.application;

import java.nio.file.Path;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("queueless.mail")
record MailProperties(@NotNull Mode mode, @NotBlank String from, @NotNull Path captureDirectory) {

    enum Mode { CAPTURE, SMTP }
}
