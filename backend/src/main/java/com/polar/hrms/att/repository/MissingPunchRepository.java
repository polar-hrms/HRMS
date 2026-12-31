package com.polar.hrms.att.repository;

import com.polar.hrms.att.entity.MissingPunch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MissingPunchRepository extends JpaRepository<MissingPunch, UUID> {

    @Query("""
            select m from MissingPunch m
            where m.missingPunchId = :id and m.isDeleted = false
            """)
    Optional<MissingPunch> findActiveById(@Param("id") UUID id);

    @Query("""
            select m from MissingPunch m
            where m.isDeleted = false
              and m.attendanceDate between :from and :to
              and (cast(:status as string) is null or m.punchStatus = :status)
              and (cast(:employeeId as uuid) is null or m.employeeId = :employeeId)
            order by m.attendanceDate desc, m.createdAt desc
            """)
    List<MissingPunch> search(
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("status") String status,
            @Param("employeeId") UUID employeeId);

    @Query("""
            select count(m) > 0 from MissingPunch m
            where m.employeeId = :employeeId
              and m.attendanceDate = :date
              and m.isDeleted = false
            """)
    boolean existsForEmployeeAndDate(
            @Param("employeeId") UUID employeeId, @Param("date") LocalDate date);

    long countByPunchStatusAndIsDeletedFalse(String punchStatus);
}
