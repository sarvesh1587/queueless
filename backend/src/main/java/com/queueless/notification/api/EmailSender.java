package com.queueless.notification.api;

public interface EmailSender {

    /** Throws {@link org.springframework.mail.MailException} when the message was not handed over. */
    void send(EmailMessage message);

    /** False when messages are only written to a file. */
    boolean delivers();
}
