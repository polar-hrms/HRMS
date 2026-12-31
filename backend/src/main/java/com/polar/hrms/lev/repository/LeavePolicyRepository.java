package com.polar.hrms.lev.repository;

import com.polar.hrms.lev.entity.LeavePolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LeavePolicyRepository extends JpaRepository<LeavePolicy, UUID> {

    @Query("""
            select p from LeavePolicy p
            where p.leavePolicyId = :id and p.isDeleted = false
            """)
    Optional<LeavePolicy> findActiveById(@Param("id") UUID id);

    @Query("""
            select p from LeavePolicy p
            where p.isDeleted = false
              and (cast(:leaveTypeId as uuid) is null or p.leaveTypeId = :leaveTypeId)
              and (cast(:workLocationId as uuid) is null
                   or p.applicableWorkLocationId is null
                   or p.applicableWorkLocationId = :workLocationId)
            order by p.leaveTypeId asc, p.effectiveFrom desc, p.createdAt desc
            """)
    List<LeavePolicy> search(
            @Param("leaveTypeId") UUID leaveTypeId,
            @Param("workLocationId") UUID workLocationId);

    /**
     * Candidate active policies for a type/date whose nullable criteria all
     * match the employee context. Specificity ordering is applied by the
     * service: location+category > category > location > default.
     */
    @Query("""
            select p from LeavePolicy p
            where p.leaveTypeId = :leaveTypeId
              and p.isDeleted = false
              and p.isActive = true
              and p.effectiveFrom <= :onDate
              and (p.effectiveTo is null or p.effectiveTo >= :onDate)
            order by p.effectiveFrom desc, p.createdAt desc
            """)
    List<LeavePolicy> findApplicable(
            @Param("leaveTypeId") UUID leaveTypeId,
            @Param("onDate") LocalDate onDate);

    default List<LeavePolicy> findApplicable(
            UUID leaveTypeId,
            UUID workLocationId,
            UUID employeeCategoryId,
            UUID establishmentTypeId,
            String state,
            LocalDate onDate) {
        return findApplicable(leaveTypeId, onDate).stream()
                .filter(policy -> (policy.getApplicableWorkLocationId() == null
                            || policy.getApplicableWorkLocationId().equals(workLocationId))
                        && (policy.getApplicableEmployeeCategoryId() == null
                            || policy.getApplicableEmployeeCategoryId()
                                    .equals(employeeCategoryId))
                        && (policy.getApplicableEstablishmentTypeId() == null
                            || policy.getApplicableEstablishmentTypeId()
                                    .equals(establishmentTypeId))
                        && (policy.getApplicableState() == null
                            || policy.getApplicableState().equals(state)))
                .toList();
    }

    @Query("""
            select p from LeavePolicy p
            where p.isDeleted = false
              and p.isActive = true
              and p.effectiveFrom <= :yearEnd
              and (p.effectiveTo is null or p.effectiveTo >= :yearStart)
            order by p.leaveTypeId asc, p.effectiveFrom desc, p.createdAt desc
            """)
    List<LeavePolicy> findActiveForYear(
            @Param("yearStart") LocalDate yearStart,
            @Param("yearEnd") LocalDate yearEnd);

    @Query("""
            select count(p) > 0 from LeavePolicy p
            where p.isDeleted = false
              and p.isActive = true
              and p.leaveTypeId = :leaveTypeId
            """)
    boolean existsActiveForLeaveType(@Param("leaveTypeId") UUID leaveTypeId);

    @Query("""
            select p from LeavePolicy p
            where p.isDeleted = false
              and p.isActive = true
              and p.leaveTypeId = :leaveTypeId
              and p.effectiveFrom <= :toBound
              and (p.effectiveTo is null or p.effectiveTo >= :from)
            """)
    List<LeavePolicy> findActiveOverlapping(
            @Param("leaveTypeId") UUID leaveTypeId,
            @Param("from") LocalDate from,
            @Param("toBound") LocalDate toBound);
}
