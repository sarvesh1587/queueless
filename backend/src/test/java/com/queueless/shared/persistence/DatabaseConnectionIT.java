package com.queueless.shared.persistence;

import com.queueless.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatabaseConnectionIT extends IntegrationTest {

    @Test
    void refusesToRunAsTheTableOwner() {
        assertThatThrownBy(() -> new DatabaseRoleGuard(ownerDb).afterPropertiesSet())
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("row-level security");
    }

    @Test
    void acceptsTheApplicationRole() {
        assertThatCode(() -> new DatabaseRoleGuard(appDb).afterPropertiesSet()).doesNotThrowAnyException();
    }

    @Test
    void constraintErrorsDoNotQuotePersonalData() {
        String email = uniqueEmail();
        createUser(email);
        assertThatThrownBy(() -> appDb.sql("INSERT INTO app_user (email, full_name, password_hash) VALUES (?, 'Copy', 'x')")
                .param(email).update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("app_user_email_unique")
                .hasMessageNotContaining(email);
    }
}
