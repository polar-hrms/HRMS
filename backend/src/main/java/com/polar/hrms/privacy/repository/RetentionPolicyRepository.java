package com.polar.hrms.privacy.repository;

import com.polar.hrms.privacy.entity.RetentionPolicy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RetentionPolicyRepository extends JpaRepository<RetentionPolicy, UUID> {

    Optional<RetentionPolicy> findFirstByTenantIdIsNullAndCategoryAndIsDeletedFalse(String category);

    Optional<RetentionPolicy> findFirstByTenantIdAndCategoryAndIsDeletedFalse(
            UUID tenantId, String category);

    List<RetentionPolicy> findByTenantIdIsNullAndIsDeletedFalseOrderByCategoryAsc();

    List<RetentionPolicy> findByTenantIdAndIsDeletedFalseOrderByCategoryAsc(UUID tenantId);
}
