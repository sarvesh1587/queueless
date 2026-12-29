package com.queueless.auth.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.queueless.auth.domain.AppUser;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

    @Query("select u from AppUser u where lower(u.email) = :normalizedEmail")
    Optional<AppUser> findByNormalizedEmail(String normalizedEmail);

    /** Sign-in and password reset both take this lock, so a sign-in with the old password cannot slip past a reset. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from AppUser u where u.id = :id")
    Optional<AppUser> findForUpdate(UUID id);

    /** One statement, so parallel guesses are all counted. An old lockout that has ended starts the count again. */
    @Modifying
    @Query(nativeQuery = true, value = """
            UPDATE app_user SET
                failed_attempts = CASE WHEN locked_until <= :now THEN 1 ELSE failed_attempts + 1 END,
                locked_until = CASE WHEN (CASE WHEN locked_until <= :now THEN 1 ELSE failed_attempts + 1 END) >= :limit
                                    THEN CAST(:lockUntil AS timestamptz) END
            WHERE id = :id AND (locked_until IS NULL OR locked_until <= :now)
            """)
    void countFailedAttempt(UUID id, Instant now, int limit, Instant lockUntil);
}
