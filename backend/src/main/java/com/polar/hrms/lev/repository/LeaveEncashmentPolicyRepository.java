package com.polar.hrms.lev.repository;

import com.polar.hrms.lev.entity.LeaveEncashmentPolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LeaveEncashmentPolicyRepository
        extends JpaRepository<LeaveEncashmentPolicy, UUID> {

    @Query("""
            select p from LeaveEncashmentPolicy p
            where p.isDeleted = false
            order by p.createdAt desc
            """)
    List<LeaveEncashmentPolicy> findAllVisible();

    @Query("""
            select p from LeaveEncashmentPolicy p
            where p.encashmentPolicyId = :id and p.isDeleted = false
            """)
    Optional<LeaveEncashmentPolicy> findActiveById(@Param("id") UUID id);

    @Query("""
            select p from LeaveEncashmentPolicy p
            where p.leaveTypeId = :leaveTypeId
              and p.isDeleted = false
              and p.isActive = true
            """)
    Optional<LeaveEncashmentPolicy> findActiveByLeaveType(
            @Param("leaveTypeId") UUID leaveTypeId);

    @Query("""
            select count(p) > 0 from LeaveEncashmentPolicy p
            where p.leaveTypeId = :leaveTypeId
              and p.isDeleted = false
              and p.isActive = true
              and (cast(:excludedId as uuid) is null
                   or p.encashmentPolicyId <> :excludedId)
            """)
    boolean existsActiveForLeaveType(
            @Param("leaveTypeId") UUID leaveTypeId,
            @Param("excludedId") UUID excludedId);
}
