package com.polar.hrms.auth.repository;

import com.polar.hrms.auth.entity.MfaCredential;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface MfaCredentialRepository extends JpaRepository<MfaCredential, UUID> {

    Optional<MfaCredential> findByOwnerTypeAndOwnerIdAndIsDeletedFalse(
            String ownerType, UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select c from MfaCredential c
            where c.ownerType = :ownerType
              and c.ownerId = :ownerId
              and c.isDeleted = false
            """)
    Optional<MfaCredential> findForUpdate(
            @Param("ownerType") String ownerType,
            @Param("ownerId") UUID ownerId);
}
