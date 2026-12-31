package com.polar.hrms.att.repository;

import com.polar.hrms.att.entity.AttendanceHistory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Insert/read-only access to the append-only history table (D-37). The
 * interface intentionally does not extend JpaRepository so update and delete
 * operations are not available to callers.
 */
public interface AttendanceHistoryRepository extends Repository<AttendanceHistory, UUID> {

    AttendanceHistory save(AttendanceHistory history);

    @org.springframework.data.jpa.repository.Query("""
            select h from AttendanceHistory h
            where h.attendanceId = :attendanceId
            order by h.effectiveFrom asc, h.attendanceHistoryId asc
            """)
    List<AttendanceHistory> findForAttendance(
            @org.springframework.data.repository.query.Param("attendanceId") UUID attendanceId);

    @org.springframework.data.jpa.repository.Query("""
            select h from AttendanceHistory h
            order by h.createdAt desc, h.attendanceHistoryId desc
            """)
    List<AttendanceHistory> findRecent(Pageable pageable);
}
