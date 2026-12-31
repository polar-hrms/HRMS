package com.polar.hrms.org.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/**
 * GAP-M3-03: tenant-defined custom field metadata for employee records.
 */
@Entity
@Table(name = "org_custom_field_definitions", schema = "polar_org")
public class CustomFieldDefinition extends BaseTenantEntity {

    @Id
    @Column(name = "custom_field_id", nullable = false, updatable = false)
    private UUID customFieldId;

    @Column(name = "field_key", nullable = false, length = 60)
    private String fieldKey;

    @Column(name = "label", nullable = false, length = 150)
    private String label;

    @Column(name = "field_type", nullable = false, length = 20)
    private String fieldType;

    @Column(name = "options")
    private String options;

    @Column(name = "section_name", length = 100)
    private String sectionName;

    @Column(name = "is_required", nullable = false)
    private boolean required;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected CustomFieldDefinition() {
    }

    public CustomFieldDefinition(
            UUID tenantId,
            String fieldKey,
            String label,
            String fieldType,
            String options,
            String sectionName,
            boolean required,
            int sortOrder,
            UUID actorId) {
        this.customFieldId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.fieldKey = fieldKey;
        this.label = label;
        this.fieldType = fieldType;
        this.options = options;
        this.sectionName = sectionName;
        this.required = required;
        this.sortOrder = sortOrder;
    }

    public void update(
            String label,
            String fieldType,
            String options,
            String sectionName,
            boolean required,
            int sortOrder,
            boolean active,
            UUID actorId) {
        this.label = label;
        this.fieldType = fieldType;
        this.options = options;
        this.sectionName = sectionName;
        this.required = required;
        this.sortOrder = sortOrder;
        changeActive(active, actorId);
    }

    public UUID getCustomFieldId() {
        return customFieldId;
    }

    public String getFieldKey() {
        return fieldKey;
    }

    public String getLabel() {
        return label;
    }

    public String getFieldType() {
        return fieldType;
    }

    public String getOptions() {
        return options;
    }

    public String getSectionName() {
        return sectionName;
    }

    public boolean isRequired() {
        return required;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
