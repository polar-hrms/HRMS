package com.polar.hrms.emp.repository;

import com.polar.hrms.emp.entity.EmployeeImportJob;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface EmployeeImportJobRepository extends JpaRepository<EmployeeImportJob, UUID> {

    @Query("""
            select j from EmployeeImportJob j
            where j.tenantId = :tenantId and j.importJobId = :jobId and j.isDeleted = false
            """)
    Optional<EmployeeImportJob> findActive(
            @Param("tenantId") UUID tenantId,
            @Param("jobId") UUID jobId);
}
