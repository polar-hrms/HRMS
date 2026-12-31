package com.polar.hrms.emp.repository;

import com.polar.hrms.emp.entity.EmployeeCustomValue;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmployeeCustomValueRepository extends JpaRepository<EmployeeCustomValue, UUID> {

    @Query("""
            select v from EmployeeCustomValue v
            where v.employeeId = :employeeId and v.isDeleted = false
            """)
    List<EmployeeCustomValue> findForEmployee(@Param("employeeId") UUID employeeId);

    @Query("""
            select v from EmployeeCustomValue v
            where v.employeeId = :employeeId
              and v.customFieldId = :customFieldId
              and v.isDeleted = false
            """)
    Optional<EmployeeCustomValue> findForEmployeeAndField(
            @Param("employeeId") UUID employeeId,
            @Param("customFieldId") UUID customFieldId);

    @Query("""
            select v from EmployeeCustomValue v
            where v.employeeId in :employeeIds and v.isDeleted = false
            """)
    List<EmployeeCustomValue> findForEmployees(@Param("employeeIds") Collection<UUID> employeeIds);
}
