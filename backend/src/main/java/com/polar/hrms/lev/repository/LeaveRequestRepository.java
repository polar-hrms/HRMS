package com.polar.hrms.lev.repository;

import com.polar.hrms.lev.entity.LeaveRequest;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, UUID> {

    @Query("""
            select r from LeaveRequest r
            where r.leaveRequestId = :id and r.isDeleted = false
            """)
    Optional<LeaveRequest> findActiveById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from LeaveRequest r
            where r.leaveRequestId = :id and r.isDeleted = false
            """)
    Optional<LeaveRequest> findActiveByIdForUpdate(@Param("id") UUID id);

    @Query("""
            select r from LeaveRequest r
            where r.employeeId = :employeeId and r.isDeleted = false
            order by r.appliedAt desc, r.startDate desc
            """)
    List<LeaveRequest> findForEmployee(@Param("employeeId") UUID employeeId);

    @Query("""
            select r from LeaveRequest r
            where r.isDeleted = false
              and (cast(:status as string) is null or r.requestStatus = :status)
              and (cast(:employeeId as uuid) is null or r.employeeId = :employeeId)
              and (cast(:leaveTypeId as uuid) is null or r.leaveTypeId = :leaveTypeId)
              and (cast(:from as date) is null or r.endDate >= :from)
              and (cast(:to as date) is null or r.startDate <= :to)
            """)
    Page<LeaveRequest> searchTenant(
            @Param("status") String status,
            @Param("employeeId") UUID employeeId,
            @Param("leaveTypeId") UUID leaveTypeId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            Pageable pageable);

    @Query("""
            select r from LeaveRequest r
            where r.isDeleted = false
              and r.employeeId in :employeeIds
              and (cast(:status as string) is null or r.requestStatus = :status)
              and (cast(:employeeId as uuid) is null or r.employeeId = :employeeId)
              and (cast(:leaveTypeId as uuid) is null or r.leaveTypeId = :leaveTypeId)
              and (cast(:from as date) is null or r.endDate >= :from)
              and (cast(:to as date) is null or r.startDate <= :to)
            """)
    Page<LeaveRequest> searchScoped(
            @Param("employeeIds") Collection<UUID> employeeIds,
            @Param("status") String status,
            @Param("employeeId") UUID employeeId,
            @Param("leaveTypeId") UUID leaveTypeId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            Pageable pageable);

    @Query("""
            select count(r) > 0 from LeaveRequest r
            where r.employeeId = :employeeId
              and r.isDeleted = false
              and r.requestStatus in ('PENDING', 'APPROVED')
              and r.startDate <= :endDate
              and r.endDate >= :startDate
              and (cast(:excludedId as uuid) is null or r.leaveRequestId <> :excludedId)
            """)
    boolean existsOverlapping(
            @Param("employeeId") UUID employeeId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("excludedId") UUID excludedId);

    @Query("""
            select r from LeaveRequest r
            where r.leaveRequestId in :ids and r.isDeleted = false
            """)
    List<LeaveRequest> findActiveByIds(@Param("ids") Collection<UUID> ids);

    long countByRequestStatusAndIsDeletedFalse(String requestStatus);

    List<LeaveRequest> findByRequestStatusAndIsDeletedFalse(String requestStatus);

    List<LeaveRequest> findByRequestStatusAndIsDeletedFalseAndEmployeeIdIn(
            String requestStatus, java.util.Collection<UUID> employeeIds);

    @Query("""
            select count(r) > 0 from LeaveRequest r
            where r.employeeId = :employeeId
              and r.isDeleted = false
              and r.requestStatus = 'APPROVED'
              and r.startDate <= :date
              and r.endDate >= :date
            """)
    boolean existsApprovedCovering(
            @Param("employeeId") UUID employeeId,
            @Param("date") LocalDate date);

    long countByRequestStatusAndIsDeletedFalseAndEmployeeIdIn(
            String requestStatus, Collection<UUID> employeeIds);

    @Query("""
            select count(r) from LeaveRequest r
            where r.isDeleted = false
              and r.requestStatus = 'APPROVED'
              and r.reviewedAt >= :from and r.reviewedAt < :to
            """)
    long countApprovedReviewedBetween(
            @Param("from") Instant from,
            @Param("to") Instant to);

    @Query("""
            select count(distinct r.employeeId) from LeaveRequest r
            where r.isDeleted = false
              and r.requestStatus = 'APPROVED'
              and r.startDate <= :date
              and r.endDate >= :date
            """)
    long countEmployeesOnLeaveOn(@Param("date") LocalDate date);

    @Query("""
            select r from LeaveRequest r
            where r.isDeleted = false
              and r.requestStatus = 'APPROVED'
              and r.startDate <= :to
              and r.endDate >= :from
              and r.employeeId in :employeeIds
            order by r.startDate asc, r.endDate asc
            """)
    List<LeaveRequest> findApprovedForEmployeesBetween(
            @Param("employeeIds") Collection<UUID> employeeIds,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /**
     * Phase 10 dashboard distribution (DASH-006): approved requests whose
     * approval timestamp falls in the tenant-local month, grouped by leave
     * type. The window matches {@code countApprovedReviewedBetween}, so the
     * chart request count sums to {@code leave.approvedThisMonth}.
     */
    @Query("""
            select r.leaveTypeId, count(r), coalesce(sum(r.totalDays), 0)
            from LeaveRequest r
            where r.isDeleted = false
              and r.requestStatus = 'APPROVED'
              and r.reviewedAt >= :from and r.reviewedAt < :to
            group by r.leaveTypeId
            """)
    List<Object[]> countApprovedByLeaveTypeReviewedBetween(
            @Param("from") Instant from,
            @Param("to") Instant to);
}
