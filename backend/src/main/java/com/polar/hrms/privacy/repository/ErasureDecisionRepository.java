package com.polar.hrms.privacy.repository;

import com.polar.hrms.privacy.entity.ErasureDecision;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ErasureDecisionRepository extends JpaRepository<ErasureDecision, UUID> {

    List<ErasureDecision> findByTenantIdAndErasureRequestIdAndIsDeletedFalseOrderByDecidedAtDesc(
            UUID tenantId, UUID erasureRequestId);
}
