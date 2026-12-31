package com.polar.hrms.shift.repository;

import com.polar.hrms.shift.entity.ShiftAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShiftAssignmentRepository extends JpaRepository<ShiftAssignment, UUID> {

    @Query("""
            select a from ShiftAssignment a
            where a.shiftAssignmentId = :id
              and a.employeeId = :employeeId
              and a.isDeleted = false
            """)
    Optional<ShiftAssignment> findActiveByIdAndEmployee(
            @Param("id") UUID id,
            @Param("employeeId") UUID employeeId);

    @Query("""
            select a from ShiftAssignment a
            where a.employeeId = :employeeId and a.isDeleted = false
            order by a.effectiveFrom desc, a.createdAt desc
            """)
    List<ShiftAssignment> findHistory(@Param("employeeId") UUID employeeId);

    @Query("""
            select a from ShiftAssignment a
            where a.employeeId = :employeeId
              and a.isDeleted = false
              and a.effectiveFrom <= :asOf
              and (a.effectiveTo is null or a.effectiveTo >= :asOf)
            """)
    Optional<ShiftAssignment> findCurrent(
            @Param("employeeId") UUID employeeId,
            @Param("asOf") LocalDate asOf);

    @Query("""
            select a from ShiftAssignment a
            where a.shiftId = :shiftId and a.isDeleted = false
            order by a.effectiveFrom desc, a.createdAt desc
            """)
    List<ShiftAssignment> findForShift(@Param("shiftId") UUID shiftId);

    @Query("""
            select a from ShiftAssignment a
            where a.employeeId = :employeeId
              and a.isDeleted = false
              and a.effectiveTo is null
            order by a.effectiveFrom desc
            """)
    List<ShiftAssignment> findOpenAssignments(@Param("employeeId") UUID employeeId);

    /**
     * Inclusive overlap probe matching the database exclusion constraint. The
     * caller passes {@code upperBound = 9999-12-31} when the new assignment is
     * open-ended so the comparison never receives a null date.
     */
    @Query("""
            select count(a) > 0 from ShiftAssignment a
            where a.employeeId = :employeeId
              and a.isDeleted = false
              and a.effectiveFrom <= :upperBound
              and (a.effectiveTo is null or a.effectiveTo >= :effectiveFrom)
            """)
    boolean existsOverlapping(
            @Param("employeeId") UUID employeeId,
            @Param("effectiveFrom") LocalDate effectiveFrom,
            @Param("upperBound") LocalDate upperBound);

    @Query("""
            select count(a) > 0 from ShiftAssignment a
            where a.shiftId = :shiftId and a.isDeleted = false
            """)
    boolean existsForShift(@Param("shiftId") UUID shiftId);

    @Query("""
            select distinct a.employeeId from ShiftAssignment a
            where a.shiftId = :shiftId and a.isDeleted = false
              and a.effectiveFrom <= :to
              and (a.effectiveTo is null or a.effectiveTo >= :from)
            """)
    List<UUID> findEmployeeIdsForShift(
            @Param("shiftId") UUID shiftId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
