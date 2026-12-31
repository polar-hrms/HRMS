package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.SysReferenceEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sys_workflow_templates", schema = "polar_sys")
public class SysWorkflowTemplate extends SysReferenceEntity {

    @Id
    @Column(name = "template_id", nullable = false, updatable = false)
    private UUID templateId;

    @Column(name = "template_code", nullable = false, length = 80)
    private String templateCode;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "entity_type", nullable = false, length = 40)
    private String entityType;

    @Column(name = "version", nullable = false)
    private int version;

    @Column(name = "description", length = 255)
    private String description;

    @Column(name = "is_default", nullable = false)
    private boolean defaultTemplate;

    protected SysWorkflowTemplate() {
    }

    public SysWorkflowTemplate(String templateCode, String name, String entityType, int version,
                               String description, boolean defaultTemplate, UUID actorId) {
        this.templateId = UUID.randomUUID();
        initializeCommon(actorId);
        this.templateCode = templateCode;
        this.name = name;
        this.entityType = entityType;
        this.version = version;
        this.description = description;
        this.defaultTemplate = defaultTemplate;
    }

    public void update(String name, String description, boolean defaultTemplate,
                       boolean active, UUID actorId) {
        this.name = name;
        this.description = description;
        this.defaultTemplate = defaultTemplate;
        changeActive(active, actorId);
    }

    public UUID getTemplateId() {
        return templateId;
    }

    public String getTemplateCode() {
        return templateCode;
    }

    public String getName() {
        return name;
    }

    public String getEntityType() {
        return entityType;
    }

    public int getVersion() {
        return version;
    }

    public String getDescription() {
        return description;
    }

    public boolean isDefaultTemplate() {
        return defaultTemplate;
    }
}
