package com.polar.hrms.att.repository;

import com.polar.hrms.att.entity.AttendanceRegularizationRequest;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttendanceRegularizationRequestRepository
        extends JpaRepository<AttendanceRegularizationRequest, UUID> {

    @Query("""
            select r from AttendanceRegularizationRequest r
            where r.regularizationRequestId = :id and r.isDeleted = false
            """)
    Optional<AttendanceRegularizationRequest> findActiveById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from AttendanceRegularizationRequest r
            where r.regularizationRequestId = :id and r.isDeleted = false
            """)
    Optional<AttendanceRegularizationRequest> findActiveByIdForUpdate(@Param("id") UUID id);

    @Query("""
            select count(r) > 0 from AttendanceRegularizationRequest r
            where r.employeeId = :employeeId
              and r.attendanceDate = :date
              and r.requestStatus = 'PENDING'
              and r.isDeleted = false
            """)
    boolean existsPending(
            @Param("employeeId") UUID employeeId,
            @Param("date") LocalDate date);

    @Query("""
            select r from AttendanceRegularizationRequest r
            where r.isDeleted = false
              and (cast(:status as string) is null or r.requestStatus = :status)
              and (cast(:employeeId as uuid) is null or r.employeeId = :employeeId)
              and (cast(:from as date) is null or r.attendanceDate >= :from)
              and (cast(:to as date) is null or r.attendanceDate <= :to)
            """)
    Page<AttendanceRegularizationRequest> searchTenant(
            @Param("status") String status,
            @Param("employeeId") UUID employeeId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            Pageable pageable);

    @Query("""
            select r from AttendanceRegularizationRequest r
            where r.isDeleted = false
              and (cast(:status as string) is null or r.requestStatus = :status)
              and (cast(:employeeId as uuid) is null or r.employeeId = :employeeId)
              and (cast(:from as date) is null or r.attendanceDate >= :from)
              and (cast(:to as date) is null or r.attendanceDate <= :to)
              and r.employeeId in :employeeIds
            """)
    Page<AttendanceRegularizationRequest> searchScoped(
            @Param("status") String status,
            @Param("employeeId") UUID employeeId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("employeeIds") Collection<UUID> employeeIds,
            Pageable pageable);

    @Query("""
            select r from AttendanceRegularizationRequest r
            where r.employeeId = :employeeId and r.isDeleted = false
            order by r.attendanceDate desc, r.createdAt desc
            """)
    List<AttendanceRegularizationRequest> findForEmployee(@Param("employeeId") UUID employeeId);

    long countByRequestStatusAndIsDeletedFalse(String requestStatus);

    long countByRequestStatusAndIsDeletedFalseAndEmployeeIdIn(
            String requestStatus, Collection<UUID> employeeIds);
}
