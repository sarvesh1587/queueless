package com.queueless.auth.domain;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.nio.charset.StandardCharsets;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

/** Length matters more than symbols. BCrypt reads only the first 72 bytes, so longer input is refused, not cut. */
public final class PasswordPolicy {

    public static final int MIN_CHARACTERS = 10;
    public static final int MAX_BYTES = 72;
    public static final String DESCRIPTION = "Use at least 10 characters, and at most 72.";

    private PasswordPolicy() {
    }

    public static boolean accepts(String password) {
        return password != null && password.length() >= MIN_CHARACTERS && !password.isBlank()
                && password.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES;
    }

    @Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER})
    @Retention(RetentionPolicy.RUNTIME)
    @Constraint(validatedBy = Validator.class)
    public @interface AcceptablePassword {

        String message() default DESCRIPTION;

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};
    }

    public static class Validator implements ConstraintValidator<AcceptablePassword, String> {

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            return accepts(value);
        }
    }
}
