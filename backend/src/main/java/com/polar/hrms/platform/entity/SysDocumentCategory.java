package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.CodedMasterEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sys_document_categories", schema = "polar_sys")
public class SysDocumentCategory extends CodedMasterEntity {

    @Id
    @Column(name = "document_category_id", nullable = false, updatable = false)
    private UUID documentCategoryId;

    @Column(name = "description", length = 255)
    private String description;

    protected SysDocumentCategory() {
    }

    public SysDocumentCategory(String code, String name, String description, int sortOrder, UUID actorId) {
        this.documentCategoryId = UUID.randomUUID();
        initializeCoded(code, name, sortOrder, actorId);
        this.description = description;
    }

    public void update(String code, String name, String description, int sortOrder, boolean active, UUID actorId) {
        updateCoded(code, name, sortOrder, active, actorId);
        this.description = description;
    }

    public UUID getDocumentCategoryId() {
        return documentCategoryId;
    }

    public String getDescription() {
        return description;
    }
}
