package com.queueless.notification.api;

import java.util.Set;

import static com.queueless.notification.api.NotificationType.Channel.EMAIL;
import static com.queueless.notification.api.NotificationType.Channel.IN_APP;
import static com.queueless.notification.api.NotificationType.Channel.SMS;

/** What people are told, where, and in which words. {name} stands for a detail given with the request. */
public enum NotificationType {

    APPOINTMENT_BOOKED("Appointment booked", "With {doctor} on {when}, at {branch}.", IN_APP, EMAIL),
    APPOINTMENT_MOVED("Appointment moved", "Your new time with {doctor} is {when}, at {branch}.", IN_APP, EMAIL),
    APPOINTMENT_CANCELLED("Appointment cancelled", "Your appointment with {doctor} on {when} is cancelled.", IN_APP, EMAIL),
    APPOINTMENT_REMINDER("Upcoming appointment",
            "You see {doctor} on {when}, at {branch}. Please check in at reception.", IN_APP, EMAIL, SMS),
    APPOINTMENT_MISSED("Appointment missed", "You did not check in for {doctor} on {when}. You can book a new time.",
            IN_APP, EMAIL),
    DOCTOR_AWAY("Your doctor is not available", "{doctor} cannot see you on {when}. Please pick another time.",
            IN_APP, EMAIL, SMS),
    TOKEN_APPROACHING("Almost your turn", "Token {code}: about {ahead} ahead of you. Please be near the waiting area.",
            IN_APP, SMS),
    TOKEN_CALLED("It is your turn", "Token {code}: please go to {room}.", IN_APP, SMS),
    QUEUE_DELAYED("The queue is paused",
            "Token {code}: the doctor is taking a break. You keep your place, and your waiting time may grow.", IN_APP, SMS),
    SLOT_OFFERED("An earlier time is free",
            "{doctor} can see you on {when}. The time is held for you until {until}. Accept it in the app.",
            IN_APP, EMAIL, SMS),
    URGENT_WAITING("Urgent patient still waiting", "Token {code} in {queue} has waited {minutes} minutes.", IN_APP);

    public enum Channel { IN_APP, EMAIL, SMS }

    private final String title;
    private final String body;
    private final Set<Channel> channels;

    NotificationType(String title, String body, Channel... channels) {
        this.title = title;
        this.body = body;
        this.channels = Set.of(channels);
    }

    public String title() {
        return title;
    }

    public String body() {
        return body;
    }

    public Set<Channel> channels() {
        return channels;
    }
}
