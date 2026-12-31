package com.polar.hrms.lev.repository;

import com.polar.hrms.lev.entity.LeaveApprovalStage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LeaveApprovalStageRepository
        extends JpaRepository<LeaveApprovalStage, UUID> {

    @Query("""
            select s from LeaveApprovalStage s
            where s.workflowId = :workflowId
              and s.isDeleted = false
              and s.isActive = true
            order by s.stageOrder asc, s.createdAt asc
            """)
    List<LeaveApprovalStage> findForWorkflow(@Param("workflowId") UUID workflowId);

    @Query("""
            select s from LeaveApprovalStage s
            where s.workflowId = :workflowId
              and s.stageOrder = :stageOrder
              and s.isDeleted = false
              and s.isActive = true
            order by s.createdAt asc
            """)
    List<LeaveApprovalStage> findForWorkflowAtOrder(
            @Param("workflowId") UUID workflowId,
            @Param("stageOrder") int stageOrder);

    @Query("""
            select s from LeaveApprovalStage s
            where s.stageId = :id and s.isDeleted = false
            """)
    Optional<LeaveApprovalStage> findActiveById(@Param("id") UUID id);
}
