package com.polar.hrms.lev.repository;

import com.polar.hrms.lev.entity.LeaveApprovalWorkflow;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface LeaveApprovalWorkflowRepository
        extends JpaRepository<LeaveApprovalWorkflow, UUID> {

    @Query("""
            select w from LeaveApprovalWorkflow w
            where w.leavePolicyId = :policyId
              and w.isDeleted = false
              and w.isActive = true
            """)
    Optional<LeaveApprovalWorkflow> findActiveByPolicy(@Param("policyId") UUID policyId);

    @Query("""
            select w from LeaveApprovalWorkflow w
            where w.workflowId = :id and w.isDeleted = false
            """)
    Optional<LeaveApprovalWorkflow> findActiveById(@Param("id") UUID id);

    @Query("""
            select coalesce(max(w.version), 0) from LeaveApprovalWorkflow w
            where w.leavePolicyId = :policyId and w.isDeleted = false
            """)
    int maxVersionForPolicy(@Param("policyId") UUID policyId);
}
