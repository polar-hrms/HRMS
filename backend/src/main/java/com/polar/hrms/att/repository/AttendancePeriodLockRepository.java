package com.polar.hrms.att.repository;

import com.polar.hrms.att.entity.AttendancePeriodLock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttendancePeriodLockRepository extends JpaRepository<AttendancePeriodLock, UUID> {

    @Query("""
            select l from AttendancePeriodLock l
            where l.periodLockId = :id and l.isDeleted = false
            """)
    Optional<AttendancePeriodLock> findActiveById(@Param("id") UUID id);

    @Query("""
            select l from AttendancePeriodLock l
            where l.lockYear = :year
              and l.lockMonth = :month
              and l.locked = true
              and l.isDeleted = false
            """)
    Optional<AttendancePeriodLock> findActiveLock(
            @Param("year") int year, @Param("month") int month);

    @Query("""
            select count(l) > 0 from AttendancePeriodLock l
            where l.lockYear = :year
              and l.lockMonth = :month
              and l.locked = true
              and l.isDeleted = false
            """)
    boolean existsActiveLock(@Param("year") int year, @Param("month") int month);

    @Query("""
            select l from AttendancePeriodLock l
            where l.isDeleted = false
              and (cast(:year as integer) is null or l.lockYear = :year)
            order by l.lockYear desc, l.lockMonth desc, l.lockedAt desc
            """)
    List<AttendancePeriodLock> findAllForYear(@Param("year") Integer year);
}
