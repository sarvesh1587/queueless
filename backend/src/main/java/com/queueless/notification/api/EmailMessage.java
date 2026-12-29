package com.queueless.notification.api;

public record EmailMessage(String to, String subject, String body) {

    /** Recipients and bodies are personal data and may hold a secret link, so they never reach a log. */
    @Override
    public String toString() {
        return "EmailMessage[masked]";
    }
}
