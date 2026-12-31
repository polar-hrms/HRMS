package com.polar.hrms.att.repository;

import com.polar.hrms.att.entity.AttendancePolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface AttendancePolicyRepository extends JpaRepository<AttendancePolicy, UUID> {

    @Query("""
            select p from AttendancePolicy p
            where p.tenantId = :tenantId and p.isDeleted = false
            """)
    Optional<AttendancePolicy> findActiveByTenantId(@Param("tenantId") UUID tenantId);

    @Query("""
            select p from AttendancePolicy p
            where p.attendancePolicyId = :id and p.isDeleted = false
            """)
    Optional<AttendancePolicy> findActiveById(@Param("id") UUID id);

    @Query("""
            select count(p) > 0 from AttendancePolicy p
            where p.tenantId = :tenantId and p.isDeleted = false
            """)
    boolean existsActiveForTenant(@Param("tenantId") UUID tenantId);
}
