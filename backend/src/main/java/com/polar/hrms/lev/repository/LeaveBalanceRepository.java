package com.polar.hrms.lev.repository;

import com.polar.hrms.lev.entity.LeaveBalance;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LeaveBalanceRepository extends JpaRepository<LeaveBalance, UUID> {

    @Query("""
            select b from LeaveBalance b
            where b.leaveBalanceId = :id and b.isDeleted = false
            """)
    Optional<LeaveBalance> findActiveById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from LeaveBalance b
            where b.leaveBalanceId = :id and b.isDeleted = false
            """)
    Optional<LeaveBalance> findActiveByIdForUpdate(@Param("id") UUID id);

    @Query("""
            select b from LeaveBalance b
            where b.employeeId = :employeeId
              and b.leaveTypeId = :leaveTypeId
              and b.balanceYear = :year
              and b.isDeleted = false
            """)
    Optional<LeaveBalance> findActiveByKey(
            @Param("employeeId") UUID employeeId,
            @Param("leaveTypeId") UUID leaveTypeId,
            @Param("year") int year);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from LeaveBalance b
            where b.employeeId = :employeeId
              and b.leaveTypeId = :leaveTypeId
              and b.balanceYear = :year
              and b.isDeleted = false
            """)
    Optional<LeaveBalance> findActiveByKeyForUpdate(
            @Param("employeeId") UUID employeeId,
            @Param("leaveTypeId") UUID leaveTypeId,
            @Param("year") int year);

    @Query("""
            select count(b) > 0 from LeaveBalance b
            where b.employeeId = :employeeId
              and b.leaveTypeId = :leaveTypeId
              and b.balanceYear = :year
              and b.isDeleted = false
            """)
    boolean existsActiveByKey(
            @Param("employeeId") UUID employeeId,
            @Param("leaveTypeId") UUID leaveTypeId,
            @Param("year") int year);

    @Query("""
            select b from LeaveBalance b
            where b.employeeId = :employeeId
              and b.balanceYear = :year
              and b.isDeleted = false
            order by b.leaveTypeId asc
            """)
    List<LeaveBalance> findForEmployeeYear(
            @Param("employeeId") UUID employeeId,
            @Param("year") int year);

    @Query("""
            select b from LeaveBalance b
            where b.isDeleted = false
              and b.balanceYear = :year
              and (cast(:employeeId as uuid) is null or b.employeeId = :employeeId)
              and (cast(:leaveTypeId as uuid) is null or b.leaveTypeId = :leaveTypeId)
            order by b.employeeId asc, b.leaveTypeId asc
            """)
    List<LeaveBalance> searchTenant(
            @Param("year") int year,
            @Param("employeeId") UUID employeeId,
            @Param("leaveTypeId") UUID leaveTypeId);

    @Query("""
            select b from LeaveBalance b
            where b.isDeleted = false
              and b.balanceYear = :year
              and b.employeeId in :employeeIds
              and (cast(:leaveTypeId as uuid) is null or b.leaveTypeId = :leaveTypeId)
            order by b.employeeId asc, b.leaveTypeId asc
            """)
    List<LeaveBalance> searchScoped(
            @Param("year") int year,
            @Param("employeeIds") Collection<UUID> employeeIds,
            @Param("leaveTypeId") UUID leaveTypeId);
}
