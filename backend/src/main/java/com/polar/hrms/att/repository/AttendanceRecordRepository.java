package com.polar.hrms.att.repository;

import com.polar.hrms.att.entity.AttendanceRecord;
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

public interface AttendanceRecordRepository extends JpaRepository<AttendanceRecord, UUID> {

    @Query("""
            select r from AttendanceRecord r
            where r.attendanceId = :id and r.isDeleted = false
            """)
    Optional<AttendanceRecord> findActiveById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from AttendanceRecord r
            where r.attendanceId = :id and r.isDeleted = false
            """)
    Optional<AttendanceRecord> findActiveByIdForUpdate(@Param("id") UUID id);

    @Query("""
            select r from AttendanceRecord r
            where r.employeeId = :employeeId
              and r.attendanceDate between :from and :to
              and r.isDeleted = false
            order by r.attendanceDate asc
            """)
    List<AttendanceRecord> findForEmployee(
            @Param("employeeId") UUID employeeId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    @Query("""
            select r from AttendanceRecord r
            where r.attendanceDate = :date
              and r.isDeleted = false
            order by r.employeeId asc
            """)
    List<AttendanceRecord> findForDate(@Param("date") LocalDate date);

    @Query("""
            select r from AttendanceRecord r
            where r.employeeId = :employeeId
              and r.attendanceDate = :date
              and r.isDeleted = false
            """)
    Optional<AttendanceRecord> findActiveByEmployeeAndDate(
            @Param("employeeId") UUID employeeId,
            @Param("date") LocalDate date);

    @Query("""
            select r from AttendanceRecord r
            where r.employeeId = :employeeId
              and r.checkInAt is not null
              and r.checkOutAt is null
              and r.isDeleted = false
            order by r.checkInAt desc
            """)
    List<AttendanceRecord> findOpenCheckIns(@Param("employeeId") UUID employeeId);

    @Query("""
            select r from AttendanceRecord r
            where r.isDeleted = false
              and r.attendanceDate between :from and :to
              and (cast(:employeeId as uuid) is null or r.employeeId = :employeeId)
              and (cast(:status as string) is null or r.attendanceStatus = :status)
            """)
    Page<AttendanceRecord> searchTenant(
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("employeeId") UUID employeeId,
            @Param("status") String status,
            Pageable pageable);

    @Query("""
            select r from AttendanceRecord r
            where r.isDeleted = false
              and r.attendanceDate between :from and :to
              and (cast(:employeeId as uuid) is null or r.employeeId = :employeeId)
              and (cast(:status as string) is null or r.attendanceStatus = :status)
              and r.employeeId in :employeeIds
            """)
    Page<AttendanceRecord> searchScoped(
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("employeeId") UUID employeeId,
            @Param("status") String status,
            @Param("employeeIds") Collection<UUID> employeeIds,
            Pageable pageable);

    /**
     * Phase 7 apply guard: any attendance row with a stamp or a presence
     * status in the requested range means the employee already worked and
     * cannot take leave for that range.
     */
    @Query("""
            select count(r) > 0 from AttendanceRecord r
            where r.employeeId = :employeeId
              and r.isDeleted = false
              and r.attendanceDate between :from and :to
              and (r.checkInAt is not null
                   or r.checkOutAt is not null
                   or r.attendanceStatus in ('PRESENT', 'HALF_DAY', 'WORK_FROM_HOME'))
            """)
    boolean existsStampInRange(
            @Param("employeeId") UUID employeeId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /**
     * Phase 8 dashboard aggregation: one grouped read for a date instead of a
     * query per employee.
     */
    @Query("""
            select r.attendanceStatus, count(r) from AttendanceRecord r
            where r.isDeleted = false
              and r.attendanceDate = :date
            group by r.attendanceStatus
            """)
    List<Object[]> countByStatusForDate(@Param("date") LocalDate date);

    @Query("""
            select r.attendanceStatus, count(r) from AttendanceRecord r
            where r.isDeleted = false
              and r.attendanceDate = :date
              and r.employeeId in :employeeIds
            group by r.attendanceStatus
            """)
    List<Object[]> countByStatusForDateAndEmployeeIds(
            @Param("date") LocalDate date,
            @Param("employeeIds") Collection<UUID> employeeIds);

    @Query("""
            select r.attendanceStatus, count(r) from AttendanceRecord r
            where r.isDeleted = false
              and r.attendanceDate between :from and :to
            group by r.attendanceStatus
            """)
    List<Object[]> countByStatusForRange(
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    @Query("""
            select count(r) from AttendanceRecord r
            where r.isDeleted = false
              and r.attendanceDate between :from and :to
              and r.lateMinutes > 0
            """)
    long countLateForRange(
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /**
     * Phase 10 dashboard trend (DASH-006): one grouped read for the whole
     * seven-day window instead of one query per day.
     */
    @Query("""
            select r.attendanceDate, r.attendanceStatus, count(r)
            from AttendanceRecord r
            where r.isDeleted = false
              and r.attendanceDate between :from and :to
            group by r.attendanceDate, r.attendanceStatus
            """)
    List<Object[]> countByStatusBetween(
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
