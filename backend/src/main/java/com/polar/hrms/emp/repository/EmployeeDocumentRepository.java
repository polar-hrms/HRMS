package com.polar.hrms.emp.repository;

import com.polar.hrms.emp.entity.EmployeeDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmployeeDocumentRepository extends JpaRepository<EmployeeDocument, UUID> {

    @Query("""
            select d from EmployeeDocument d
            where d.employeeDocumentId = :id and d.isDeleted = false
            """)
    Optional<EmployeeDocument> findActiveById(@Param("id") UUID id);

    @Query("""
            select d from EmployeeDocument d
            where d.employeeId = :employeeId and d.isDeleted = false
            order by d.createdAt asc
            """)
    List<EmployeeDocument> findActiveByEmployeeId(@Param("employeeId") UUID employeeId);
}
