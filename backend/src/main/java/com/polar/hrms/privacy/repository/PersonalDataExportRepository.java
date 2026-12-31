package com.polar.hrms.privacy.repository;

import com.polar.hrms.privacy.entity.PersonalDataExport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PersonalDataExportRepository
        extends JpaRepository<PersonalDataExport, UUID> {

    Optional<PersonalDataExport> findByExportRequestIdAndTenantIdAndIsDeletedFalse(
            UUID exportRequestId, UUID tenantId);

    List<PersonalDataExport>
            findByTenantIdAndEmployeeIdAndIsDeletedFalseOrderByCreatedAtDesc(
                    UUID tenantId, UUID employeeId);

    List<PersonalDataExport>
            findByTenantIdAndRequestedByAndRequestedForSelfTrueAndIsDeletedFalseOrderByCreatedAtDesc(
                    UUID tenantId, UUID requestedBy);
}
