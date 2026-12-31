package com.polar.hrms.auth.repository;

import com.polar.hrms.auth.entity.MfaRecoveryCode;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MfaRecoveryCodeRepository extends JpaRepository<MfaRecoveryCode, UUID> {

    List<MfaRecoveryCode> findByMfaCredentialIdAndIsDeletedFalse(UUID mfaCredentialId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from MfaRecoveryCode r
            where r.mfaCredentialId = :credentialId
              and r.codeHash = :codeHash
              and r.usedAt is null
              and r.isDeleted = false
            """)
    Optional<MfaRecoveryCode> findUsableForUpdate(
            @Param("credentialId") UUID credentialId,
            @Param("codeHash") String codeHash);
}
