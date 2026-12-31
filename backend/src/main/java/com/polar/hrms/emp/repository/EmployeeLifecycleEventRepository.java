package com.polar.hrms.emp.repository;

import com.polar.hrms.emp.entity.EmployeeLifecycleEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface EmployeeLifecycleEventRepository
        extends JpaRepository<EmployeeLifecycleEvent, UUID> {

    @Query("""
            select e from EmployeeLifecycleEvent e
            where e.employeeId = :employeeId
            order by e.effectiveDate desc, e.createdAt desc
            """)
    List<EmployeeLifecycleEvent> findForEmployee(@Param("employeeId") UUID employeeId);

    @Query("""
            select count(e) > 0 from EmployeeLifecycleEvent e
            where e.employeeId = :employeeId
              and e.eventType = :eventType
              and e.effectiveDate = :effectiveDate
            """)
    boolean existsForEmployeeOn(@Param("employeeId") UUID employeeId,
                                @Param("eventType") String eventType,
                                @Param("effectiveDate") java.time.LocalDate effectiveDate);

    @Query("""
            select e from EmployeeLifecycleEvent e
            where e.eventType = :eventType
              and e.effectiveDate between :from and :to
            order by e.effectiveDate desc, e.createdAt desc
            """)
    List<EmployeeLifecycleEvent> findByEventTypeAndEffectiveDateBetween(
            @Param("eventType") String eventType,
            @Param("from") java.time.LocalDate from,
            @Param("to") java.time.LocalDate to);
}
