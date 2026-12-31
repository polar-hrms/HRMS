package com.polar.hrms.emp.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "emp_import_jobs", schema = "polar_emp")
public class EmployeeImportJob extends BaseTenantEntity {

    public static final String MODE_VALIDATE_ONLY = "VALIDATE_ONLY";
    public static final String MODE_COMMIT = "COMMIT";
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_FAILED = "FAILED";

    @Id
    @Column(name = "import_job_id", nullable = false, updatable = false)
    private UUID importJobId;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "file_format", nullable = false, length = 10)
    private String fileFormat;

    @Column(name = "mode", nullable = false, length = 20)
    private String mode;

    @Column(name = "job_status", nullable = false, length = 20)
    private String jobStatus;

    @Column(name = "total_rows", nullable = false)
    private int totalRows;

    @Column(name = "valid_rows", nullable = false)
    private int validRows;

    @Column(name = "invalid_rows", nullable = false)
    private int invalidRows;

    @Column(name = "imported_rows", nullable = false)
    private int importedRows;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected EmployeeImportJob() {
    }

    public EmployeeImportJob(
            UUID tenantId,
            String fileName,
            String fileFormat,
            String mode,
            int totalRows,
            UUID actorId) {
        this.importJobId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.fileName = fileName;
        this.fileFormat = fileFormat;
        this.mode = mode;
        this.jobStatus = STATUS_PENDING;
        this.totalRows = totalRows;
        this.startedAt = Instant.now();
    }

    public void markRunning(UUID actorId) {
        this.jobStatus = STATUS_RUNNING;
        this.startedAt = Instant.now();
        touch(actorId);
    }

    public void complete(int validRows, int invalidRows, int importedRows, UUID actorId) {
        this.jobStatus = STATUS_COMPLETED;
        this.validRows = validRows;
        this.invalidRows = invalidRows;
        this.importedRows = importedRows;
        this.completedAt = Instant.now();
        touch(actorId);
    }

    public void fail(String message, int validRows, int invalidRows, int importedRows, UUID actorId) {
        this.jobStatus = STATUS_FAILED;
        this.errorMessage = message == null || message.length() <= 500 ? message : message.substring(0, 500);
        this.validRows = validRows;
        this.invalidRows = invalidRows;
        this.importedRows = importedRows;
        this.completedAt = Instant.now();
        touch(actorId);
    }

    public UUID getImportJobId() {
        return importJobId;
    }

    public String getFileName() {
        return fileName;
    }

    public String getFileFormat() {
        return fileFormat;
    }

    public String getMode() {
        return mode;
    }

    public String getJobStatus() {
        return jobStatus;
    }

    public int getTotalRows() {
        return totalRows;
    }

    public int getValidRows() {
        return validRows;
    }

    public int getInvalidRows() {
        return invalidRows;
    }

    public int getImportedRows() {
        return importedRows;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
