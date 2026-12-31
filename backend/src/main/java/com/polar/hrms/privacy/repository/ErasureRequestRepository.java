package com.polar.hrms.privacy.repository;

import com.polar.hrms.privacy.entity.ErasureRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ErasureRequestRepository extends JpaRepository<ErasureRequest, UUID> {

    Optional<ErasureRequest> findByErasureRequestIdAndTenantIdAndIsDeletedFalse(
            UUID erasureRequestId, UUID tenantId);

    Optional<ErasureRequest> findFirstByTenantIdAndEmployeeIdAndStatusInAndIsDeletedFalse(
            UUID tenantId, UUID employeeId, Collection<String> statuses);

    List<ErasureRequest> findByTenantIdAndIsDeletedFalseOrderByCreatedAtDesc(UUID tenantId);

    List<ErasureRequest> findByTenantIdAndRequestedByAndIsDeletedFalseOrderByCreatedAtDesc(
            UUID tenantId, UUID requestedBy);
}
