package com.queueless.auth.domain;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordPolicyTest {

    @ParameterizedTest
    @CsvSource({"a,9,false", "a,10,true", "a,72,true", "a,73,false", "' ',12,false", "अ,24,true", "अ,25,false"})
    void countsCharactersForTheMinimumAndBytesForTheMaximum(String character, int times, boolean accepted) {
        assertThat(PasswordPolicy.accepts(character.repeat(times))).isEqualTo(accepted);
    }
}
