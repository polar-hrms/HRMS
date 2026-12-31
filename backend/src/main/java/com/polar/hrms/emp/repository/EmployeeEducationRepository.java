package com.polar.hrms.emp.repository;

import com.polar.hrms.emp.entity.EmployeeEducation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmployeeEducationRepository extends JpaRepository<EmployeeEducation, UUID> {

    @Query("""
            select e from EmployeeEducation e
            where e.employeeId = :employeeId and e.isDeleted = false
            order by e.endDate desc nulls last, e.startDate desc nulls last
            """)
    List<EmployeeEducation> findActiveByEmployee(@Param("employeeId") UUID employeeId);

    @Query("""
            select e from EmployeeEducation e
            where e.educationId = :id and e.employeeId = :employeeId and e.isDeleted = false
            """)
    Optional<EmployeeEducation> findActiveById(@Param("id") UUID id,
                                               @Param("employeeId") UUID employeeId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update EmployeeEducation e set e.highest = false
            where e.employeeId = :employeeId and e.isDeleted = false and e.highest = true
            """)
    int clearHighest(@Param("employeeId") UUID employeeId);
}
