package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.TenantNotificationTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantNotificationTemplateRepository
        extends JpaRepository<TenantNotificationTemplate, UUID> {

    List<TenantNotificationTemplate> findAllByTenantIdAndIsDeletedFalse(UUID tenantId);

    Optional<TenantNotificationTemplate> findFirstByTenantIdAndSysTemplateIdAndIsDeletedFalseAndIsActiveTrue(
            UUID tenantId, UUID sysTemplateId);

    Optional<TenantNotificationTemplate> findFirstByTenantIdAndSysTemplateIdAndIsDeletedFalse(
            UUID tenantId, UUID sysTemplateId);
}
