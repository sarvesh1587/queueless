package com.queueless.notification.application;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** For development: keeps each message in a file. Nothing is delivered, and the log says so. */
@Component
@ConditionalOnProperty(name = "queueless.sms.mode", havingValue = "capture")
class CapturingSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(CapturingSmsSender.class);

    private final SmsProperties properties;

    CapturingSmsSender(SmsProperties properties) {
        this.properties = properties;
    }

    @Override
    public void send(String phone, String text) {
        Path file = properties.captureDirectory()
                .resolve(System.currentTimeMillis() + "-sms-" + UUID.randomUUID() + ".txt");
        try {
            Files.createDirectories(properties.captureDirectory());
            Files.writeString(file, "To: %s%n%n%s%n".formatted(phone, text));
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not capture the SMS", ex);
        }
        log.info("SMS captured in {}. It was NOT sent, because SMS_MODE is capture.", file);
    }

    @Override
    public boolean delivers() {
        return false;
    }
}
