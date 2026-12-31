package com.polar.hrms.emp.repository;

import com.polar.hrms.emp.entity.EmployeeHistory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface EmployeeHistoryRepository extends JpaRepository<EmployeeHistory, UUID> {

    @Query("""
            select h from EmployeeHistory h
            where h.employeeId = :employeeId
            order by h.effectiveFrom asc, h.createdAt asc, h.employeeHistoryId asc
            """)
    List<EmployeeHistory> findForEmployee(@Param("employeeId") UUID employeeId);

    @Query("""
            select h from EmployeeHistory h
            order by h.createdAt desc, h.employeeHistoryId desc
            """)
    List<EmployeeHistory> findRecent(Pageable pageable);
}
