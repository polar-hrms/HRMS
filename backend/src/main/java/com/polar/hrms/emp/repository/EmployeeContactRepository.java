package com.polar.hrms.emp.repository;

import com.polar.hrms.emp.entity.EmployeeContact;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmployeeContactRepository extends JpaRepository<EmployeeContact, UUID> {

    @Query("select c from EmployeeContact c where c.employeeContactId = :id and c.isDeleted = false")
    Optional<EmployeeContact> findActiveById(@Param("id") UUID id);

    @Query("""
            select c from EmployeeContact c
            where c.employeeId = :employeeId and c.isDeleted = false
            order by c.contactType asc, c.createdAt asc
            """)
    List<EmployeeContact> findActiveByEmployeeId(@Param("employeeId") UUID employeeId);
}
