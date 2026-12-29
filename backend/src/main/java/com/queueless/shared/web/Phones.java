package com.queueless.shared.web;

/** The one accepted phone format, shared by every form. */
public final class Phones {

    public static final String PATTERN = "^$|^\\+[1-9][0-9]{7,14}$";
    public static final String MESSAGE = "Use the international format, such as +919812345678.";

    private Phones() {
    }

    public static String clean(String phone) {
        return phone == null || phone.isBlank() ? null : phone.strip();
    }
}
