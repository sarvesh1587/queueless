package com.queueless.notification.application;

import com.queueless.notification.api.EmailMessage;
import com.queueless.notification.api.EmailSender;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import jakarta.mail.SendFailedException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "queueless.mail.mode", havingValue = "smtp")
class SmtpEmailSender implements EmailSender {

    private final JavaMailSender mailSender;
    private final MailProperties properties;
    private final CircuitBreaker breaker;

    SmtpEmailSender(JavaMailSender mailSender, MailProperties properties, ProviderBreakers breakers) {
        // One refused address or unreadable message says nothing about the server's health.
        this.breaker = breakers.of("email", ex -> !(ex instanceof MailParseException
                || ex.getCause() instanceof SendFailedException
                || ex instanceof MailSendException failed && failed.getFailedMessages().values().stream()
                        .anyMatch(SendFailedException.class::isInstance)));
        this.mailSender = mailSender;
        this.properties = properties;
    }

    @Override
    public void send(EmailMessage message) {
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(properties.from());
        mail.setTo(message.to());
        mail.setSubject(message.subject());
        mail.setText(message.body());
        breaker.executeRunnable(() -> mailSender.send(mail));
    }

    @Override
    public boolean delivers() {
        return true;
    }
}
