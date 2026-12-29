package com.queueless.auth.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.queueless.auth.domain.UserSession;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserSessionRepository extends JpaRepository<UserSession, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from UserSession s where s.id = :id")
    Optional<UserSession> findForUpdate(UUID id);

    @Modifying
    @Query("""
            update UserSession s set s.revokedAt = :now, s.revokedReason = :reason
            where s.userId = :userId and s.revokedAt is null
            """)
    int revokeAll(UUID userId, UserSession.RevokedReason reason, Instant now);
}
