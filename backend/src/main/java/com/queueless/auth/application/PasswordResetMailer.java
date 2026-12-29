package com.queueless.auth.application;

import com.queueless.notification.api.EmailMessage;
import com.queueless.notification.api.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends the link after the token is saved, on another thread, so the response time does not reveal
 * whether the account exists.
 */
@Component
class PasswordResetMailer {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetMailer.class);

    private final EmailSender emailSender;
    private final String publicUrl;

    PasswordResetMailer(EmailSender emailSender, @Value("${queueless.public-url}") String publicUrl) {
        this.emailSender = emailSender;
        this.publicUrl = publicUrl;
    }

    @Async
    @TransactionalEventListener
    void send(PasswordResetService.ResetRequested request) {
        // The token sits after '#', which browsers never send to a server, so it stays out of access logs.
        String body = """
                Someone asked to reset the password of your QueueLess account.

                Choose a new password here. The link works once, for %d minutes:
                %s/reset-password#token=%s

                If this was not you, ignore this email. Your password has not changed.
                """.formatted(PasswordResetService.LINK_TTL.toMinutes(), publicUrl, request.rawToken());
        try {
            emailSender.send(new EmailMessage(request.email(), "Reset your QueueLess password", body));
        } catch (MailException ex) {
            // The person can ask again. The cause can name the recipient, so only its type is logged.
            log.error("Password reset email was not sent: {}", ex.getClass().getSimpleName());
        }
    }
}
