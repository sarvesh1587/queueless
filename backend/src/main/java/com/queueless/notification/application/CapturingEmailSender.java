package com.queueless.notification.application;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import com.queueless.notification.api.EmailMessage;
import com.queueless.notification.api.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailSendException;
import org.springframework.stereotype.Component;

/** For development: keeps each message in a file. Nothing is delivered, and the log says so. */
@Component
@ConditionalOnProperty(name = "queueless.mail.mode", havingValue = "capture")
class CapturingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(CapturingEmailSender.class);

    private final MailProperties properties;

    CapturingEmailSender(MailProperties properties) {
        this.properties = properties;
    }

    @Override
    public void send(EmailMessage message) {
        Path file = properties.captureDirectory().resolve(System.currentTimeMillis() + "-" + UUID.randomUUID() + ".txt");
        try {
            Files.createDirectories(properties.captureDirectory());
            Files.writeString(file, "To: %s%nFrom: %s%nSubject: %s%n%n%s%n"
                    .formatted(message.to(), properties.from(), message.subject(), message.body()));
        } catch (IOException ex) {
            throw new MailSendException("Could not capture the email", ex);
        }
        log.info("Email captured in {}. It was NOT sent, because MAIL_MODE is capture.", file);
    }

    @Override
    public boolean delivers() {
        return false;
    }
}
