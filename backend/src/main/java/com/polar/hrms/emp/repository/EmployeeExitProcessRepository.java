package com.polar.hrms.emp.repository;

import com.polar.hrms.emp.entity.EmployeeExitProcess;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface EmployeeExitProcessRepository extends JpaRepository<EmployeeExitProcess, UUID> {

    @Query("""
            select x from EmployeeExitProcess x
            where x.employeeId = :employeeId and x.isDeleted = false
            """)
    Optional<EmployeeExitProcess> findOpenByEmployee(@Param("employeeId") UUID employeeId);

    @Query("""
            select x from EmployeeExitProcess x
            where x.exitProcessId = :id and x.employeeId = :employeeId and x.isDeleted = false
            """)
    Optional<EmployeeExitProcess> findActiveById(@Param("id") UUID id,
                                                  @Param("employeeId") UUID employeeId);

    @Query("""
            select count(x) from EmployeeExitProcess x
            where x.isDeleted = false and x.clearanceStatus <> 'COMPLETE'
            """)
    long countOpen();
}
