package com.polar.hrms.emp.repository;

import com.polar.hrms.emp.entity.EmployeeImportRowError;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface EmployeeImportRowErrorRepository
        extends JpaRepository<EmployeeImportRowError, UUID> {

    @Query("""
            select e from EmployeeImportRowError e
            where e.tenantId = :tenantId and e.importJobId = :jobId
            order by e.rowNumber asc, e.columnName asc, e.importRowErrorId asc
            """)
    List<EmployeeImportRowError> findForJob(
            @Param("tenantId") UUID tenantId,
            @Param("jobId") UUID jobId);
}
