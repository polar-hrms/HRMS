package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.TenantSubscriptionRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantSubscriptionRequestRepository
        extends JpaRepository<TenantSubscriptionRequest, UUID> {

    List<TenantSubscriptionRequest> findAllByTenantIdAndIsDeletedFalseOrderByCreatedAtDesc(
            UUID tenantId);

    Optional<TenantSubscriptionRequest> findByRequestIdAndTenantIdAndIsDeletedFalse(
            UUID requestId, UUID tenantId);

    Optional<TenantSubscriptionRequest> findFirstByTenantIdAndRequestStatusAndIsDeletedFalse(
            UUID tenantId, String requestStatus);
}
