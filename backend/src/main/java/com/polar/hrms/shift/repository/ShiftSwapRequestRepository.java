package com.polar.hrms.shift.repository;

import com.polar.hrms.shift.entity.ShiftSwapRequest;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShiftSwapRequestRepository
        extends JpaRepository<ShiftSwapRequest, UUID> {

    @Query("""
            select r from ShiftSwapRequest r
            where r.isDeleted = false
              and (cast(:status as string) is null or r.requestStatus = :status)
              and (cast(:employeeId as uuid) is null
                   or r.requesterId = :employeeId
                   or r.targetEmployeeId = :employeeId)
            order by r.requestedAt desc
            """)
    List<ShiftSwapRequest> search(
            @Param("status") String status,
            @Param("employeeId") UUID employeeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from ShiftSwapRequest r
            where r.swapRequestId = :id and r.isDeleted = false
            """)
    Optional<ShiftSwapRequest> findActiveByIdForUpdate(@Param("id") UUID id);

    @Query("""
            select count(r) from ShiftSwapRequest r
            where r.requesterId = :employeeId
              and r.isDeleted = false
              and r.requestStatus in ('AWAITING_TARGET_CONSENT', 'PENDING', 'APPROVED')
              and r.swapDate between :from and :to
            """)
    long countForRequesterBetween(
            @Param("employeeId") UUID employeeId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    @Query("""
            select r from ShiftSwapRequest r
            where r.isDeleted = false
              and r.requestStatus = 'APPROVED'
              and r.swapDate = :date
              and (r.requesterId = :employeeId or r.targetEmployeeId = :employeeId)
            """)
    List<ShiftSwapRequest> findApprovedForEmployeeOnDate(
            @Param("employeeId") UUID employeeId,
            @Param("date") LocalDate date);
}
