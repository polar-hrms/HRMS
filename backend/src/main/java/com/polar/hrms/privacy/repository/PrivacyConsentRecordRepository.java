package com.polar.hrms.privacy.repository;

import com.polar.hrms.privacy.entity.PrivacyConsentRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PrivacyConsentRecordRepository
        extends JpaRepository<PrivacyConsentRecord, UUID> {

    Optional<PrivacyConsentRecord>
            findFirstByTenantIdAndUserIdAndPurposeAndIsDeletedFalseOrderByRecordedAtDescConsentIdDesc(
                    UUID tenantId, UUID userId, String purpose);

    boolean existsByTenantIdAndUserIdAndNoticeIdAndPurposeAndActionAndIsDeletedFalse(
            UUID tenantId, UUID userId, UUID noticeId, String purpose, String action);

    List<PrivacyConsentRecord>
            findByTenantIdAndUserIdAndIsDeletedFalseOrderByRecordedAtDescConsentIdDesc(
                    UUID tenantId, UUID userId);
}
