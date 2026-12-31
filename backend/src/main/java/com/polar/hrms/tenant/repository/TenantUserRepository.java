package com.polar.hrms.tenant.repository;

import com.polar.hrms.tenant.entity.TenantUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TenantUserRepository extends JpaRepository<TenantUser, UUID> {

    boolean existsByTenantIdAndEmailIgnoreCase(UUID tenantId, String email);

    boolean existsByEmailIgnoreCaseAndIsDeletedFalse(String email);

    Optional<TenantUser> findByTenantIdAndEmailIgnoreCase(UUID tenantId, String email);

    Optional<TenantUser> findByTenantIdAndTenantUserId(UUID tenantId, java.util.UUID tenantUserId);

    boolean existsByTenantIdAndEmailIgnoreCaseAndIsDeletedFalse(UUID tenantId, String email);

    Optional<TenantUser> findByTenantIdAndEmailIgnoreCaseAndIsDeletedFalse(UUID tenantId, String email);
}
