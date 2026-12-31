package com.polar.hrms.lev.repository;

import com.polar.hrms.lev.entity.LeaveEncashmentRequest;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LeaveEncashmentRequestRepository
        extends JpaRepository<LeaveEncashmentRequest, UUID> {

    @Query("""
            select r from LeaveEncashmentRequest r
            where r.isDeleted = false
              and (cast(:status as string) is null or r.requestStatus = :status)
              and (cast(:employeeId as uuid) is null or r.employeeId = :employeeId)
            order by r.requestedAt desc
            """)
    List<LeaveEncashmentRequest> search(
            @Param("status") String status,
            @Param("employeeId") UUID employeeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from LeaveEncashmentRequest r
            where r.encashmentRequestId = :id and r.isDeleted = false
            """)
    Optional<LeaveEncashmentRequest> findActiveByIdForUpdate(@Param("id") UUID id);

    @Query("""
            select count(r) > 0 from LeaveEncashmentRequest r
            where r.employeeId = :employeeId
              and r.leaveTypeId = :leaveTypeId
              and r.balanceYear = :year
              and r.isDeleted = false
              and r.requestStatus in ('PENDING', 'APPROVED', 'PROCESSED')
            """)
    boolean existsLiveRequest(
            @Param("employeeId") UUID employeeId,
            @Param("leaveTypeId") UUID leaveTypeId,
            @Param("year") int year);
}
