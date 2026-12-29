package com.queueless.notification.application;

/** Hands a text message to a provider. */
interface SmsSender {

    /** Throws when the provider did not accept the message. */
    void send(String phone, String text);

    /** False when messages are only written to a file. */
    boolean delivers();
}
