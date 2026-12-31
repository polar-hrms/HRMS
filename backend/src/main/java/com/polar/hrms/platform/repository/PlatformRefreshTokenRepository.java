package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.PlatformRefreshToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlatformRefreshTokenRepository
        extends JpaRepository<PlatformRefreshToken, UUID> {

    Optional<PlatformRefreshToken> findByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM PlatformRefreshToken t WHERE t.platformRefreshTokenId = :id")
    Optional<PlatformRefreshToken> findByIdForUpdate(@Param("id") UUID id);

    List<PlatformRefreshToken> findByPlatformUserIdAndRevokedAtIsNullAndReplacedByIsNullAndExpiresAtAfterOrderByIssuedAtDesc(
            UUID platformUserId, Instant now);

    Optional<PlatformRefreshToken> findByPlatformRefreshTokenIdAndPlatformUserId(
            UUID id, UUID platformUserId);

    @Modifying
    @Query("UPDATE PlatformRefreshToken t SET t.revokedAt = :now, t.updatedAt = :now, "
            + "t.rowVersion = t.rowVersion + 1 "
            + "WHERE t.platformUserId = :userId AND t.revokedAt IS NULL")
    int revokeAllForUser(@Param("userId") UUID userId, @Param("now") Instant now);
}
