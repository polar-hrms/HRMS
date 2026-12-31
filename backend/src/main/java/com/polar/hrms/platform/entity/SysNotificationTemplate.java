package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.SysReferenceEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sys_notification_templates", schema = "polar_sys")
public class SysNotificationTemplate extends SysReferenceEntity {

    @Id
    @Column(name = "template_id", nullable = false, updatable = false)
    private UUID templateId;

    @Column(name = "template_code", nullable = false, length = 80)
    private String templateCode;

    @Column(name = "channel", nullable = false, length = 20)
    private String channel;

    @Column(name = "locale", nullable = false, length = 10)
    private String locale;

    @Column(name = "subject_template", length = 255)
    private String subjectTemplate;

    @Column(name = "body_template", nullable = false)
    private String bodyTemplate;

    @Column(name = "description", length = 255)
    private String description;

    protected SysNotificationTemplate() {
    }

    public SysNotificationTemplate(String templateCode, String channel, String locale,
                                   String subjectTemplate, String bodyTemplate,
                                   String description, UUID actorId) {
        this.templateId = UUID.randomUUID();
        initializeCommon(actorId);
        this.templateCode = templateCode;
        this.channel = channel;
        this.locale = locale;
        this.subjectTemplate = subjectTemplate;
        this.bodyTemplate = bodyTemplate;
        this.description = description;
    }

    public void update(String subjectTemplate, String bodyTemplate, String description,
                       boolean active, UUID actorId) {
        this.subjectTemplate = subjectTemplate;
        this.bodyTemplate = bodyTemplate;
        this.description = description;
        changeActive(active, actorId);
    }

    public UUID getTemplateId() {
        return templateId;
    }

    public String getTemplateCode() {
        return templateCode;
    }

    public String getChannel() {
        return channel;
    }

    public String getLocale() {
        return locale;
    }

    public String getSubjectTemplate() {
        return subjectTemplate;
    }

    public String getBodyTemplate() {
        return bodyTemplate;
    }

    public String getDescription() {
        return description;
    }
}
