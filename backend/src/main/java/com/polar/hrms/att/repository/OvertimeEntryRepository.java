package com.polar.hrms.att.repository;

import com.polar.hrms.att.entity.OvertimeEntry;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OvertimeEntryRepository extends JpaRepository<OvertimeEntry, UUID> {

    @Query("""
            select e from OvertimeEntry e
            where e.overtimeEntryId = :id and e.isDeleted = false
            """)
    Optional<OvertimeEntry> findActiveById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select e from OvertimeEntry e
            where e.overtimeEntryId = :id and e.isDeleted = false
            """)
    Optional<OvertimeEntry> findActiveByIdForUpdate(@Param("id") UUID id);

    @Query("""
            select e from OvertimeEntry e
            where e.isDeleted = false
              and e.attendanceDate between :from and :to
              and (cast(:employeeId as uuid) is null or e.employeeId = :employeeId)
              and (cast(:status as string) is null or e.approvalStatus = :status)
            order by e.attendanceDate desc, e.createdAt desc
            """)
    List<OvertimeEntry> search(
            @Param("employeeId") UUID employeeId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("status") String status);

    long countByApprovalStatusAndIsDeletedFalse(String approvalStatus);

    @Query("""
            select count(e) > 0 from OvertimeEntry e
            where e.employeeId = :employeeId
              and e.attendanceDate = :date
              and e.isDeleted = false
            """)
    boolean existsForEmployeeAndDate(
            @Param("employeeId") UUID employeeId, @Param("date") LocalDate date);

    @Query("""
            select coalesce(sum(e.otMinutes), 0) from OvertimeEntry e
            where e.employeeId = :employeeId
              and e.isDeleted = false
              and e.attendanceDate between :from and :to
            """)
    long sumMinutesBetween(
            @Param("employeeId") UUID employeeId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
