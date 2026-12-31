package com.polar.hrms.org.repository;

import com.polar.hrms.org.entity.OrganizationProfile;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface OrganizationProfileRepository extends JpaRepository<OrganizationProfile, UUID> {

    @Query("select p from OrganizationProfile p where p.tenantId = :tenantId and p.isDeleted = false")
    Optional<OrganizationProfile> findActiveByTenantId(@Param("tenantId") UUID tenantId);

    /**
     * Row lock used by employee-code generation. The lock is held until the
     * surrounding tenant transaction commits.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from OrganizationProfile p where p.tenantId = :tenantId and p.isDeleted = false")
    Optional<OrganizationProfile> findActiveByTenantIdForUpdate(@Param("tenantId") UUID tenantId);
}
