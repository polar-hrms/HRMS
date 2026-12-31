package com.polar.hrms.emp.repository;

import com.polar.hrms.emp.entity.EmployeeExitClearanceItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmployeeExitClearanceItemRepository
        extends JpaRepository<EmployeeExitClearanceItem, UUID> {

    @Query("""
            select i from EmployeeExitClearanceItem i
            where i.exitProcessId = :exitProcessId and i.deleted = false
            order by i.category asc, i.itemName asc
            """)
    List<EmployeeExitClearanceItem> findForProcess(@Param("exitProcessId") UUID exitProcessId);

    @Query("""
            select i from EmployeeExitClearanceItem i
            where i.clearanceItemId = :id and i.deleted = false
            """)
    Optional<EmployeeExitClearanceItem> findActiveById(@Param("id") UUID id);

    @Query("""
            select count(i) from EmployeeExitClearanceItem i
            where i.exitProcessId = :exitProcessId and i.deleted = false
              and i.status = 'PENDING'
            """)
    long countPending(@Param("exitProcessId") UUID exitProcessId);

    @Query("""
            select count(i) > 0 from EmployeeExitClearanceItem i
            where i.exitProcessId = :exitProcessId and i.deleted = false
            """)
    boolean existsForProcess(@Param("exitProcessId") UUID exitProcessId);
}
