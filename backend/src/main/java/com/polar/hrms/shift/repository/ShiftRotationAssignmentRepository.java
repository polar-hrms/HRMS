package com.polar.hrms.shift.repository;

import com.polar.hrms.shift.entity.ShiftRotationAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShiftRotationAssignmentRepository
        extends JpaRepository<ShiftRotationAssignment, UUID> {

    @Query("""
            select a from ShiftRotationAssignment a
            where a.employeeId = :employeeId and a.isDeleted = false
            order by a.effectiveFrom desc
            """)
    List<ShiftRotationAssignment> findHistory(@Param("employeeId") UUID employeeId);

    @Query("""
            select a from ShiftRotationAssignment a
            where a.employeeId = :employeeId
              and a.isDeleted = false
              and a.effectiveFrom <= :asOf
              and (a.effectiveTo is null or a.effectiveTo >= :asOf)
            order by a.effectiveFrom desc
            """)
    Optional<ShiftRotationAssignment> findCurrent(
            @Param("employeeId") UUID employeeId,
            @Param("asOf") LocalDate asOf);

    @Query("""
            select count(a) > 0 from ShiftRotationAssignment a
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
            select count(a) > 0 from ShiftRotationAssignment a
            where a.rotationPatternId = :patternId and a.isDeleted = false
            """)
    boolean existsForPattern(@Param("patternId") UUID patternId);
}
