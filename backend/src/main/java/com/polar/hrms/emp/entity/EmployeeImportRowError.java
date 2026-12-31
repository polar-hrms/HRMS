package com.polar.hrms.emp.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "emp_import_row_errors", schema = "polar_emp")
public class EmployeeImportRowError extends BaseTenantEntity {

    @Id
    @Column(name = "import_row_error_id", nullable = false, updatable = false)
    private UUID importRowErrorId;

    @Column(name = "import_job_id", nullable = false, updatable = false)
    private UUID importJobId;

    @Column(name = "row_number", nullable = false)
    private int rowNumber;

    @Column(name = "column_name", length = 80)
    private String columnName;

    @Column(name = "message", nullable = false, length = 500)
    private String message;

    protected EmployeeImportRowError() {
    }

    public EmployeeImportRowError(
            UUID tenantId,
            UUID importJobId,
            int rowNumber,
            String columnName,
            String message,
            UUID actorId) {
        this.importRowErrorId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.importJobId = importJobId;
        this.rowNumber = rowNumber;
        this.columnName = columnName;
        this.message = message == null || message.length() <= 500 ? message : message.substring(0, 500);
    }

    public UUID getImportRowErrorId() {
        return importRowErrorId;
    }

    public UUID getImportJobId() {
        return importJobId;
    }

    public int getRowNumber() {
        return rowNumber;
    }

    public String getColumnName() {
        return columnName;
    }

    public String getMessage() {
        return message;
    }
}
