package com.polar.hrms.emp.repository;

import com.polar.hrms.emp.entity.EmployeeFamily;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmployeeFamilyRepository extends JpaRepository<EmployeeFamily, UUID> {

    @Query("""
            select f from EmployeeFamily f
            where f.employeeId = :employeeId and f.isDeleted = false
            order by f.relation asc, f.fullName asc
            """)
    List<EmployeeFamily> findActiveByEmployee(@Param("employeeId") UUID employeeId);

    @Query("""
            select f from EmployeeFamily f
            where f.familyMemberId = :id and f.employeeId = :employeeId
              and f.isDeleted = false
            """)
    Optional<EmployeeFamily> findActiveById(@Param("id") UUID id,
                                             @Param("employeeId") UUID employeeId);
}
