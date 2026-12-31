package com.polar.hrms.scheduler.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * One scheduled-job execution for one tenant. A row starts RUNNING and may
 * transition exactly once to a terminal status; the database trigger rejects
 * any other update and rejects DELETE.
 */
@Entity
@Table(name = "sys_job_runs", schema = "polar_sys")
public class JobRun {

    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_SKIPPED = "SKIPPED";

    public static final String AUTO_ABSENT_MARKER = "AUTO_ABSENT_MARKER";
    public static final String LEAVE_ACCRUAL = "LEAVE_ACCRUAL";
    public static final String AUDIT_RETENTION = "AUDIT_RETENTION";
    public static final String DATA_RETENTION = "DATA_RETENTION";
    public static final String BREACH_DEADLINE_REMINDER = "BREACH_DEADLINE_REMINDER";
    public static final String LEAVE_CARRY_FORWARD = "LEAVE_CARRY_FORWARD";
    public static final String OVERTIME_CALCULATION = "OVERTIME_CALCULATION";
    public static final String MISSING_PUNCH_DETECTION = "MISSING_PUNCH_DETECTION";
    public static final String NOTIFICATION_RETRY = "NOTIFICATION_RETRY";
    public static final String DOCUMENT_EXPIRY_ALERTS = "DOCUMENT_EXPIRY_ALERTS";
    public static final String LEAVE_ESCALATION_SCAN = "LEAVE_ESCALATION_SCAN";
    public static final String REPORT_SCHEDULE_RUN = "REPORT_SCHEDULE_RUN";
    public static final String OFFBOARDING_GRACE_EXPIRY = "OFFBOARDING_GRACE_EXPIRY";
    public static final String SUBSCRIPTION_TRIAL_REMINDER = "SUBSCRIPTION_TRIAL_REMINDER";
    public static final String BILLING_RECONCILE = "BILLING_RECONCILE";

    /** Actor recorded for job runs started without a human caller. */
    public static final UUID SYSTEM_ACTOR =
            UUID.fromString("00000000-0000-0000-0000-000000000000");

    @Id
    @Column(name = "job_run_id", nullable = false, updatable = false)
    private UUID jobRunId;

    @Column(name = "tenant_id", updatable = false)
    private UUID tenantId;

    @Column(name = "job_name", nullable = false, length = 80, updatable = false)
    private String jobName;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "processed_count", nullable = false)
    private int processedCount;

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @Column(name = "remarks")
    private String remarks;

    protected JobRun() {
    }

    public JobRun(UUID tenantId, String jobName, UUID createdBy) {
        this.jobRunId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.jobName = jobName;
        this.startedAt = Instant.now();
        this.status = STATUS_RUNNING;
        this.processedCount = 0;
        this.createdBy = createdBy;
        this.createdAt = this.startedAt;
        this.rowVersion = 1;
    }

    public void complete(String terminalStatus, int processed, String error) {
        this.status = terminalStatus;
        this.processedCount = processed;
        this.errorMessage = error == null || error.isBlank()
                ? null
                : error.substring(0, Math.min(error.length(), 4000));
        this.finishedAt = Instant.now();
        this.rowVersion = this.rowVersion + 1;
    }

    public UUID getJobRunId() {
        return jobRunId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getJobName() {
        return jobName;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public String getStatus() {
        return status;
    }

    public int getProcessedCount() {
        return processedCount;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public long getRowVersion() {
        return rowVersion;
    }

    public String getRemarks() {
        return remarks;
    }
}
