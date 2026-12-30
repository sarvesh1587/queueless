package com.queueless.shared.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FieldCipherTest {

    private static FieldCipher cipher(String key) {
        return new FieldCipher(new SecurityProperties("jwt", key, null, null, null, null, true, null));
    }

    private final FieldCipher cipher = cipher("one long random key for this test");

    @Test
    void readsBackWhatItWroteAndNeverWritesTheSameTwice() {
        String first = cipher.encrypt("secret", "asha");
        assertThat(first).startsWith("v1.").doesNotContain("secret").isNotEqualTo(cipher.encrypt("secret", "asha"));
        assertThat(cipher.decrypt(first, "asha")).isEqualTo("secret");
    }

    @Test
    void refusesAnotherOwnerAnotherKeyAndAChangedValue() {
        String stored = cipher.encrypt("secret", "asha");
        assertThatThrownBy(() -> cipher.decrypt(stored, "ravi")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> cipher("another long random key for test").decrypt(stored, "asha"))
                .isInstanceOf(IllegalStateException.class);
        char[] changed = stored.toCharArray();
        changed[10] = changed[10] == 'A' ? 'B' : 'A';
        assertThatThrownBy(() -> cipher.decrypt(new String(changed), "asha")).isInstanceOf(IllegalStateException.class);
    }
}
