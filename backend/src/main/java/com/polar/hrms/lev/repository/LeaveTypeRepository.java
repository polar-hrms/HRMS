package com.polar.hrms.lev.repository;

import com.polar.hrms.lev.entity.LeaveType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LeaveTypeRepository extends JpaRepository<LeaveType, UUID> {

    @Query("""
            select t from LeaveType t
            where t.leaveTypeId = :id and t.isDeleted = false
            """)
    Optional<LeaveType> findActiveById(@Param("id") UUID id);

    @Query("""
            select t from LeaveType t
            where t.isDeleted = false
              and (:activeOnly = false or t.isActive = true)
            order by t.leaveTypeName asc, t.leaveTypeCode asc
            """)
    List<LeaveType> findAllVisible(@Param("activeOnly") boolean activeOnly);

    @Query("""
            select t from LeaveType t
            where t.isDeleted = false
              and t.isActive = true
              and upper(t.leaveTypeCode) = upper(:code)
            """)
    Optional<LeaveType> findActiveByCode(@Param("code") String code);

    @Query("""
            select count(t) > 0 from LeaveType t
            where t.isDeleted = false and lower(t.leaveTypeCode) = lower(:code)
            """)
    boolean existsActiveCode(@Param("code") String code);

    @Query("""
            select count(t) > 0 from LeaveType t
            where t.isDeleted = false
              and lower(t.leaveTypeCode) = lower(:code)
              and t.leaveTypeId <> :excludedId
            """)
    boolean existsActiveCodeExcluding(
            @Param("code") String code,
            @Param("excludedId") UUID excludedId);

    @Query("""
            select count(t) > 0 from LeaveType t
            where t.leaveTypeId = :id and t.isDeleted = false
            """)
    boolean existsActiveById(@Param("id") UUID id);

    /** Dashboard setup checklist (DASH-005): configured, active leave types. */
    long countByIsDeletedFalseAndIsActiveTrue();
}
