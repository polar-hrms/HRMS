package com.polar.hrms.auth.repository;

import com.polar.hrms.auth.entity.RefreshToken;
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

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshToken t where t.refreshTokenId = :id")
    Optional<RefreshToken> findByIdForUpdate(@Param("id") UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update RefreshToken t
               set t.revokedAt = :now,
                   t.updatedAt = :now,
                   t.rowVersion = t.rowVersion + 1
             where t.tenantId = :tenantId
               and t.tenantUserId = :tenantUserId
               and t.revokedAt is null
            """)
    int revokeAllForUser(
            @Param("tenantId") UUID tenantId,
            @Param("tenantUserId") UUID tenantUserId,
            @Param("now") Instant now);

    List<RefreshToken> findByTenantIdAndTenantUserIdAndRevokedAtIsNullAndReplacedByIsNullAndExpiresAtAfterOrderByIssuedAtDesc(
            UUID tenantId, UUID tenantUserId, Instant now);

    Optional<RefreshToken> findByRefreshTokenIdAndTenantIdAndTenantUserId(
            UUID refreshTokenId, UUID tenantId, UUID tenantUserId);
}
