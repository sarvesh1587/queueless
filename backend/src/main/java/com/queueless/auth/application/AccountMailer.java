package com.queueless.auth.application;

import com.queueless.notification.api.EmailMessage;
import com.queueless.notification.api.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends the link after the token is saved, on another thread, so the response time does not reveal
 * whether the account exists.
 */
@Component
class AccountMailer {

    private static final Logger log = LoggerFactory.getLogger(AccountMailer.class);

    private final EmailSender emailSender;
    private final String publicUrl;

    AccountMailer(EmailSender emailSender, @Value("${queueless.public-url}") String publicUrl) {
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
        deliver(new EmailMessage(request.email(), "Reset your QueueLess password", body));
    }

    @Async
    @TransactionalEventListener
    void send(AccountsService.Invited invitation) {
        String body = """
                %s has added you to QueueLess.

                Choose your password here. The link works once, for %d days:
                %s/reset-password#token=%s

                If it has expired, use "Forgot password" on the sign-in page.
                """.formatted(invitation.hospitalName(), AccountsService.INVITATION_TTL.toDays(), publicUrl,
                invitation.rawToken());
        deliver(new EmailMessage(invitation.email(), "Your QueueLess account at " + invitation.hospitalName(), body));
    }

    @Async
    @TransactionalEventListener
    void send(EmailVerificationService.LinkRequested request) {
        String body = """
                Please confirm that this is your email address. QueueLess then sends news about your visits here.

                The link works once, for %d hours:
                %s/confirm-email#token=%s

                If you did not open an account, ignore this email.
                """.formatted(EmailVerificationService.LINK_TTL.toHours(), publicUrl, request.rawToken());
        deliver(new EmailMessage(request.email(), "Confirm your email address", body));
    }

    private void deliver(EmailMessage message) {
        try {
            emailSender.send(message);
        } catch (RuntimeException ex) {
            // The person can ask again. The cause can name the recipient, so only its type is logged.
            log.error("Account email was not sent: {}", ex.getClass().getSimpleName());
        }
    }
}
