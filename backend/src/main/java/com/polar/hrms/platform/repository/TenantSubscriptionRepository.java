package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.TenantSubscription;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantSubscriptionRepository extends JpaRepository<TenantSubscription, UUID> {

    Optional<TenantSubscription> findFirstByTenantIdAndSubscriptionStatusInAndIsDeletedFalseOrderByCreatedAtDesc(
            UUID tenantId, Collection<String> statuses);

    /** PADM-006: serializes live subscription writes per tenant. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from TenantSubscription s where s.tenantId = :tenantId "
            + "and s.subscriptionStatus in :statuses and s.isDeleted = false "
            + "order by s.createdAt desc")
    List<TenantSubscription> findLiveForUpdate(
            @Param("tenantId") UUID tenantId,
            @Param("statuses") Collection<String> statuses);

    List<TenantSubscription> findAllByTenantIdAndIsDeletedFalseOrderByCreatedAtDesc(UUID tenantId);
}
