package com.polar.hrms.att.repository;

import com.polar.hrms.att.entity.OvertimePolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface OvertimePolicyRepository extends JpaRepository<OvertimePolicy, UUID> {

    @Query("""
            select p from OvertimePolicy p
            where p.tenantId = :tenantId and p.isDeleted = false and p.isActive = true
            """)
    Optional<OvertimePolicy> findActiveByTenantId(@Param("tenantId") UUID tenantId);

    @Query("""
            select p from OvertimePolicy p
            where p.overtimePolicyId = :id and p.isDeleted = false
            """)
    Optional<OvertimePolicy> findActiveById(@Param("id") UUID id);
}
