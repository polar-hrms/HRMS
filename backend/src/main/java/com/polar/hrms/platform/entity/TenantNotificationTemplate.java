package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/**
 * Tenant copy-on-write override of a platform notification template.
 *
 * <p>The platform row remains authoritative for code, channel and locale. A
 * tenant override only stores the subject/body it wants to use for that row.</p>
 */
@Entity
@Table(name = "tenant_notification_templates", schema = "polar_sys")
public class TenantNotificationTemplate extends BaseTenantEntity {

    @Id
    @Column(name = "template_id", nullable = false, updatable = false)
    private UUID templateId;

    @Column(name = "sys_template_id", nullable = false, updatable = false)
    private UUID sysTemplateId;

    @Column(name = "subject_template", length = 255)
    private String subjectTemplate;

    @Column(name = "body_template")
    private String bodyTemplate;

    protected TenantNotificationTemplate() {
    }

    public TenantNotificationTemplate(
            UUID tenantId,
            UUID sysTemplateId,
            String subjectTemplate,
            String bodyTemplate,
            UUID actorId) {
        this.templateId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.sysTemplateId = sysTemplateId;
        this.subjectTemplate = subjectTemplate;
        this.bodyTemplate = bodyTemplate;
    }

    public void update(
            String subjectTemplate,
            String bodyTemplate,
            boolean active,
            UUID actorId) {
        this.subjectTemplate = subjectTemplate;
        this.bodyTemplate = bodyTemplate;
        changeActive(active, actorId);
    }

    public UUID getTemplateId() {
        return templateId;
    }

    public UUID getSysTemplateId() {
        return sysTemplateId;
    }

    public String getSubjectTemplate() {
        return subjectTemplate;
    }

    public String getBodyTemplate() {
        return bodyTemplate;
    }
}
