package com.polar.hrms.platform.service;

import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.platform.dto.TenantNotificationDtos.TenantNotificationTemplateRequest;
import com.polar.hrms.platform.dto.TenantNotificationDtos.TenantNotificationTemplateResponse;
import com.polar.hrms.platform.entity.SysNotificationTemplate;
import com.polar.hrms.platform.entity.TenantNotificationTemplate;
import com.polar.hrms.platform.repository.SysNotificationTemplateRepository;
import com.polar.hrms.platform.repository.TenantNotificationTemplateRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Tenant-admin administration of copy-on-write notification overrides.
 *
 * <p>The platform template list is the source of the rows shown to a tenant.
 * A tenant row is stored only after the admin saves copy; resetting is done by
 * deactivating the override so resolution falls back to the platform row.</p>
 */
@Service
public class TenantNotificationService {

    private final SysNotificationTemplateRepository platformTemplateRepository;
    private final TenantNotificationTemplateRepository overrideRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;

    public TenantNotificationService(
            SysNotificationTemplateRepository platformTemplateRepository,
            TenantNotificationTemplateRepository overrideRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor) {
        this.platformTemplateRepository = platformTemplateRepository;
        this.overrideRepository = overrideRepository;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
    }

    public List<TenantNotificationTemplateResponse> list(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Map<UUID, TenantNotificationTemplate> overrides = overrideRepository
                    .findAllByTenantIdAndIsDeletedFalse(tenantId)
                    .stream()
                    .collect(Collectors.toMap(
                            TenantNotificationTemplate::getSysTemplateId,
                            Function.identity(),
                            (first, second) -> first));
            return platformTemplateRepository.findAllByIsDeletedFalseOrderByTemplateCodeAsc()
                    .stream()
                    .map(template -> toResponse(template, overrides.get(template.getTemplateId())))
                    .toList();
        });
    }

    public TenantNotificationTemplateResponse save(
            UUID sysTemplateId,
            TenantNotificationTemplateRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        return transactionCallback.executeInTenant(tenantId, () -> {
            SysNotificationTemplate platformTemplate = platformTemplateRepository.findById(sysTemplateId)
                    .filter(template -> !template.isDeleted())
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.NOT_FOUND,
                            "NOT_FOUND",
                            "Notification template was not found"));

            TenantNotificationTemplate override = overrideRepository
                    .findFirstByTenantIdAndSysTemplateIdAndIsDeletedFalse(tenantId, sysTemplateId)
                    .orElse(null);
            if (override == null) {
                override = new TenantNotificationTemplate(
                        tenantId,
                        sysTemplateId,
                        request.subjectTemplate(),
                        normalizeBody(request.bodyTemplate()),
                        actorId);
                if (Boolean.FALSE.equals(request.active())) {
                    override.changeActive(false, actorId);
                }
            } else {
                override.update(
                        request.subjectTemplate(),
                        normalizeBody(request.bodyTemplate()),
                        request.active() == null || request.active(),
                        actorId);
            }
            overrideRepository.saveAndFlush(override);
            return toResponse(platformTemplate, override);
        });
    }

    private TenantNotificationTemplateResponse toResponse(
            SysNotificationTemplate platformTemplate,
            TenantNotificationTemplate override) {
        String subject = override != null && override.getSubjectTemplate() != null
                ? override.getSubjectTemplate()
                : platformTemplate.getSubjectTemplate();
        String body = override != null && override.getBodyTemplate() != null
                ? override.getBodyTemplate()
                : platformTemplate.getBodyTemplate();
        return new TenantNotificationTemplateResponse(
                override == null ? null : override.getTemplateId(),
                platformTemplate.getTemplateId(),
                platformTemplate.getTemplateCode(),
                platformTemplate.getChannel(),
                platformTemplate.getLocale(),
                platformTemplate.getDescription(),
                platformTemplate.getSubjectTemplate(),
                platformTemplate.getBodyTemplate(),
                subject,
                body,
                override != null,
                override == null ? platformTemplate.isActive() : override.isActive(),
                override == null ? platformTemplate.getUpdatedAt() : override.getUpdatedAt());
    }

    private String normalizeBody(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        return body;
    }
}
