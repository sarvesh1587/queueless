package com.queueless.auth.persistence;

import java.util.Optional;
import java.util.UUID;

import com.queueless.auth.domain.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    @Query("select t.sessionId from RefreshToken t where t.tokenHash = :tokenHash")
    Optional<UUID> findSessionId(String tokenHash);

    Optional<RefreshToken> findByTokenHash(String tokenHash);
}
