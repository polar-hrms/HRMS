package com.polar.hrms.att.repository;

import com.polar.hrms.att.entity.AttendanceHoliday;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttendanceHolidayRepository extends JpaRepository<AttendanceHoliday, UUID> {

    @Query("""
            select h from AttendanceHoliday h
            where h.holidayId = :id and h.isDeleted = false
            """)
    Optional<AttendanceHoliday> findActiveById(@Param("id") UUID id);

    @Query("""
            select h from AttendanceHoliday h
            where h.isDeleted = false
            order by h.holidayDate asc, h.holidayName asc
            """)
    List<AttendanceHoliday> findAllActive();

    /**
     * Returns every active holiday in the date range. Scoping and precedence
     * are applied by AttendanceHolidayResolver so callers all use one rule.
     */
    @Query("""
            select h from AttendanceHoliday h
            where h.isDeleted = false
              and h.holidayDate between :from and :to
            order by h.holidayDate asc
            """)
    List<AttendanceHoliday> findForRange(
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
