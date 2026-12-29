package com.queueless.auth.application;

import java.security.SecureRandom;
import java.util.Base64;

import com.queueless.shared.security.Sha256;

/** Random 256-bit tokens. A plain SHA-256 is enough to store them, because they cannot be guessed like a password. */
final class OpaqueToken {

    private static final SecureRandom RANDOM = new SecureRandom();

    private OpaqueToken() {
    }

    static String generate() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String value) {
        return Sha256.hex(value);
    }
}
