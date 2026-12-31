package com.polar.hrms.lev.repository;

import com.polar.hrms.lev.entity.LeaveApprovalDelegation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface LeaveApprovalDelegationRepository
        extends JpaRepository<LeaveApprovalDelegation, UUID> {

    @Query("""
            select d from LeaveApprovalDelegation d
            where d.isDeleted = false
              and d.isActive = true
              and d.delegateEmployeeId = :delegateEmployeeId
              and d.startDate <= :onDate
              and d.endDate >= :onDate
            order by d.createdAt desc
            """)
    List<LeaveApprovalDelegation> findActiveForDelegate(
            @Param("delegateEmployeeId") UUID delegateEmployeeId,
            @Param("onDate") LocalDate onDate);

    @Query("""
            select d from LeaveApprovalDelegation d
            where d.isDeleted = false
              and d.delegatorEmployeeId = :delegatorEmployeeId
              and d.delegateEmployeeId = :delegateEmployeeId
              and d.isActive = true
              and d.startDate <= :onDate
              and d.endDate >= :onDate
            """)
    List<LeaveApprovalDelegation> findActiveBetween(
            @Param("delegatorEmployeeId") UUID delegatorEmployeeId,
            @Param("delegateEmployeeId") UUID delegateEmployeeId,
            @Param("onDate") LocalDate onDate);

    @Query("""
            select d from LeaveApprovalDelegation d
            where d.isDeleted = false
              and (d.delegatorEmployeeId = :employeeId or d.delegateEmployeeId = :employeeId)
            order by d.createdAt desc
            """)
    List<LeaveApprovalDelegation> findVisibleTo(@Param("employeeId") UUID employeeId);
}
