package com.polar.hrms.privacy.repository;

import com.polar.hrms.privacy.entity.PrivacyNotice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PrivacyNoticeRepository extends JpaRepository<PrivacyNotice, UUID> {

    Optional<PrivacyNotice> findFirstByTenantIdAndIsDeletedFalseOrderByPublishedAtDesc(
            UUID tenantId);

    Optional<PrivacyNotice> findFirstByTenantIdIsNullAndIsDeletedFalseOrderByPublishedAtDesc();

    List<PrivacyNotice> findByTenantIdAndIsDeletedFalseOrderByPublishedAtDesc(UUID tenantId);

    List<PrivacyNotice> findByTenantIdIsNullAndIsDeletedFalseOrderByPublishedAtDesc();

    boolean existsByTenantIdAndVersionAndIsDeletedFalse(UUID tenantId, String version);

    boolean existsByTenantIdIsNullAndVersionAndIsDeletedFalse(String version);
}
