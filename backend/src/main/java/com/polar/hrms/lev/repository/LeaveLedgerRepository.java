package com.polar.hrms.lev.repository;

import com.polar.hrms.lev.entity.LeaveLedger;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface LeaveLedgerRepository extends JpaRepository<LeaveLedger, UUID> {

    @Query("""
            select coalesce(sum(l.amountDays), 0) from LeaveLedger l
            where l.employeeId = :employeeId
              and l.leaveTypeId = :leaveTypeId
              and l.balanceYear = :year
            """)
    BigDecimal sumAmounts(
            @Param("employeeId") UUID employeeId,
            @Param("leaveTypeId") UUID leaveTypeId,
            @Param("year") int year);

    @Query("""
            select l from LeaveLedger l
            where l.employeeId = :employeeId
              and l.leaveTypeId = :leaveTypeId
              and l.balanceYear = :year
            order by l.effectiveDate asc, l.createdAt asc, l.leaveLedgerId asc
            """)
    List<LeaveLedger> findForBalance(
            @Param("employeeId") UUID employeeId,
            @Param("leaveTypeId") UUID leaveTypeId,
            @Param("year") int year);

    @Query("""
            select l from LeaveLedger l
            where l.referenceType = :referenceType and l.referenceId = :referenceId
            order by l.createdAt asc
            """)
    List<LeaveLedger> findByReference(
            @Param("referenceType") String referenceType,
            @Param("referenceId") UUID referenceId);

    @Query("""
            select count(l) from LeaveLedger l
            where l.employeeId = :employeeId
              and l.leaveTypeId = :leaveTypeId
              and l.balanceYear = :year
            """)
    long countForBalance(
            @Param("employeeId") UUID employeeId,
            @Param("leaveTypeId") UUID leaveTypeId,
            @Param("year") int year);

    @Query("""
            select count(l) > 0 from LeaveLedger l
            where l.employeeId = :employeeId
              and l.leaveTypeId = :leaveTypeId
              and l.entryType = :entryType
              and l.effectiveDate = :date
            """)
    boolean existsEntryOnDate(
            @Param("employeeId") UUID employeeId,
            @Param("leaveTypeId") UUID leaveTypeId,
            @Param("entryType") String entryType,
            @Param("date") java.time.LocalDate date);
}
