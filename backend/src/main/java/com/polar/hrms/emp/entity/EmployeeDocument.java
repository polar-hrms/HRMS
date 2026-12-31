package com.polar.hrms.emp.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "emp_employee_documents", schema = "polar_emp")
public class EmployeeDocument extends BaseTenantEntity {

    @Id
    @Column(name = "employee_document_id", nullable = false, updatable = false)
    private UUID employeeDocumentId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "document_type", nullable = false, length = 50)
    private String documentType;

    @Column(name = "document_category_id")
    private UUID documentCategoryId;

    @Column(name = "document_name", nullable = false, length = 200)
    private String documentName;

    @Column(name = "document_url", nullable = false, length = 500)
    private String documentUrl;

    @Column(name = "issued_date")
    private LocalDate issuedDate;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    protected EmployeeDocument() {
    }

    public EmployeeDocument(
            UUID tenantId,
            UUID employeeId,
            String documentType,
            UUID documentCategoryId,
            String documentName,
            String documentUrl,
            LocalDate issuedDate,
            LocalDate expiryDate,
            UUID actorId) {
        this.employeeDocumentId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeId = employeeId;
        this.documentType = documentType;
        this.documentCategoryId = documentCategoryId;
        this.documentName = documentName;
        this.documentUrl = documentUrl;
        this.issuedDate = issuedDate;
        this.expiryDate = expiryDate;
    }

    public void update(
            String documentType,
            UUID documentCategoryId,
            String documentName,
            String documentUrl,
            LocalDate issuedDate,
            LocalDate expiryDate,
            UUID actorId) {
        this.documentType = documentType;
        this.documentCategoryId = documentCategoryId;
        this.documentName = documentName;
        this.documentUrl = documentUrl;
        this.issuedDate = issuedDate;
        this.expiryDate = expiryDate;
        touch(actorId);
    }

    public UUID getEmployeeDocumentId() {
        return employeeDocumentId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public String getDocumentType() {
        return documentType;
    }

    public UUID getDocumentCategoryId() {
        return documentCategoryId;
    }

    public String getDocumentName() {
        return documentName;
    }

    public String getDocumentUrl() {
        return documentUrl;
    }

    public LocalDate getIssuedDate() {
        return issuedDate;
    }

    public LocalDate getExpiryDate() {
        return expiryDate;
    }
}
