package com.polar.hrms.scheduler.controller;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.scheduler.config.ScheduledJobsProperties;
import com.polar.hrms.scheduler.dto.JobStatusResponse;
import com.polar.hrms.scheduler.entity.JobRun;
import com.polar.hrms.scheduler.repository.JobRunRepository;
import com.polar.hrms.scheduler.service.TenantJobRunner;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Emergency/testing trigger. Runs only for the caller's tenant and is
 * audited. The scheduled dispatcher remains the normal execution path.
 */
@RestController
@RequestMapping("/api/v1/scheduler")
public class SchedulerController {

    private static final List<String> KNOWN_JOBS = List.of(
            JobRun.AUTO_ABSENT_MARKER,
            JobRun.LEAVE_ACCRUAL,
            JobRun.AUDIT_RETENTION,
            JobRun.DATA_RETENTION,
            JobRun.BREACH_DEADLINE_REMINDER,
            JobRun.LEAVE_CARRY_FORWARD,
            JobRun.OVERTIME_CALCULATION,
            JobRun.MISSING_PUNCH_DETECTION,
            JobRun.NOTIFICATION_RETRY,
            JobRun.DOCUMENT_EXPIRY_ALERTS,
            JobRun.LEAVE_ESCALATION_SCAN,
            JobRun.REPORT_SCHEDULE_RUN,
            JobRun.OFFBOARDING_GRACE_EXPIRY,
            JobRun.SUBSCRIPTION_TRIAL_REMINDER,
            JobRun.BILLING_RECONCILE);

    private static final Map<String, String> JOB_DESCRIPTIONS = Map.ofEntries(
            Map.entry(JobRun.AUTO_ABSENT_MARKER,
                    "Marks overdue unmarked working days absent."),
            Map.entry(JobRun.LEAVE_ACCRUAL,
                    "Adds the monthly leave entitlement to employee ledgers."),
            Map.entry(JobRun.AUDIT_RETENTION,
                    "Deletes audit events older than the retention window."),
            Map.entry(JobRun.DATA_RETENTION,
                    "Applies configured data-category retention (dry-run by default)."),
            Map.entry(JobRun.BREACH_DEADLINE_REMINDER,
                    "Reminds security contacts of breach notification deadlines within 24 hours."),
            Map.entry(JobRun.LEAVE_CARRY_FORWARD,
                    "Carries forward or lapses unused leave at leave-year start."),
            Map.entry(JobRun.OVERTIME_CALCULATION,
                    "Calculates overtime and comp-off credits from attendance."),
            Map.entry(JobRun.MISSING_PUNCH_DETECTION,
                    "Flags completed shifts with a missing punch."),
            Map.entry(JobRun.NOTIFICATION_RETRY,
                    "Retries failed workflow email outbox rows."),
            Map.entry(JobRun.DOCUMENT_EXPIRY_ALERTS,
                    "Sends alerts for employee documents that are expiring or expired."),
            Map.entry(JobRun.LEAVE_ESCALATION_SCAN,
                    "Escalates overdue leave approval stages and auto-approves configured stages."),
            Map.entry(JobRun.REPORT_SCHEDULE_RUN,
                    "Renders and emails due scheduled reports."),
            Map.entry(JobRun.OFFBOARDING_GRACE_EXPIRY,
                    "Suspends tenants whose offboarding grace period has ended."),
            Map.entry(JobRun.SUBSCRIPTION_TRIAL_REMINDER,
                    "Reminds tenant admins 7, 3 and 1 days before trial expiry."),
            Map.entry(JobRun.BILLING_RECONCILE,
                    "Expires stale orders, retries billing events, reconciles payments/refunds and runs auto-pay."));

    private final TenantJobRunner runner;
    private final JobRunRepository jobRunRepository;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final TenantAwareTransactionCallback transactionCallback;
    private final ScheduledJobsProperties schedulerProperties;

    public SchedulerController(
            TenantJobRunner runner,
            JobRunRepository jobRunRepository,
            AuditActor auditActor,
            AuditService auditService,
            TenantAwareTransactionCallback transactionCallback,
            ScheduledJobsProperties schedulerProperties) {
        this.runner = runner;
        this.jobRunRepository = jobRunRepository;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.transactionCallback = transactionCallback;
        this.schedulerProperties = schedulerProperties;
    }

    @GetMapping("/jobs")
    @PreAuthorize("hasAuthority('SCHEDULER_JOB_RUN')")
    public List<JobStatusResponse> jobs(@AuthenticationPrincipal AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> KNOWN_JOBS.stream()
                .map(jobName -> new JobStatusResponse(
                        jobName,
                        JOB_DESCRIPTIONS.getOrDefault(jobName, ""),
                        scheduleFor(jobName),
                        jobRunRepository.findTopByTenantIdAndJobNameOrderByStartedAtDesc(
                                        tenantId, jobName)
                                .map(JobStatusResponse::from)
                                .orElse(null)))
                .toList());
    }

    private String scheduleFor(String jobName) {
        return switch (jobName) {
            case JobRun.AUTO_ABSENT_MARKER -> schedulerProperties.getAutoAbsentCron();
            case JobRun.LEAVE_ACCRUAL -> schedulerProperties.getLeaveAccrualCron();
            case JobRun.AUDIT_RETENTION -> schedulerProperties.getRetentionCron();
            case JobRun.DATA_RETENTION -> schedulerProperties.getDataRetentionCron();
            case JobRun.BREACH_DEADLINE_REMINDER ->
                    schedulerProperties.getBreachReminderCron();
            case JobRun.LEAVE_CARRY_FORWARD -> schedulerProperties.getLeaveCarryForwardCron();
            case JobRun.OVERTIME_CALCULATION -> schedulerProperties.getOvertimeCalculationCron();
            case JobRun.MISSING_PUNCH_DETECTION ->
                    schedulerProperties.getMissingPunchDetectionCron();
            case JobRun.NOTIFICATION_RETRY -> schedulerProperties.getNotificationRetryCron();
            case JobRun.DOCUMENT_EXPIRY_ALERTS -> schedulerProperties.getDocumentExpiryCron();
            case JobRun.LEAVE_ESCALATION_SCAN -> schedulerProperties.getLeaveEscalationCron();
            case JobRun.REPORT_SCHEDULE_RUN -> schedulerProperties.getReportScheduleCron();
            case JobRun.OFFBOARDING_GRACE_EXPIRY ->
                    schedulerProperties.getOffboardingGraceExpiryCron();
            case JobRun.SUBSCRIPTION_TRIAL_REMINDER ->
                    schedulerProperties.getSubscriptionTrialReminderCron();
            default -> "";
        };
    }

    @PostMapping("/jobs/{jobName}/run")
    @PreAuthorize("hasAnyAuthority('SCHEDULER_JOB_RUN', 'AUDIT_RETENTION_RUN')")
    public TenantJobRunner.JobRunResult run(
            @PathVariable String jobName,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String normalized = normalize(jobName);
        // GAP-M10-08 (WF-SCHED-005): destructive audit retention requires the
        // dedicated permission; all other jobs keep SCHEDULER_JOB_RUN.
        String requiredPermission = JobRun.AUDIT_RETENTION.equals(normalized)
                || JobRun.DATA_RETENTION.equals(normalized)
                ? "AUDIT_RETENTION_RUN"
                : "SCHEDULER_JOB_RUN";
        if (!principal.permissions().contains(requiredPermission)) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Missing permission " + requiredPermission
                            + " to run scheduled job " + normalized);
        }
        // DB-004: the RUNNING row and its audit event commit together, so an
        // attempt abandoned before dispatch stays visible instead of appearing
        // as an audit event with no run. The runner completes this same row.
        // WF-SCHED-002: only one RUNNING row per tenant and job.
        UUID jobRunId;
        try {
            jobRunId = transactionCallback.executeInTenant(tenantId, () -> {
                if (jobRunRepository.findFirstByTenantIdAndJobNameAndStatus(
                        tenantId, normalized, JobRun.STATUS_RUNNING).isPresent()) {
                    throw jobAlreadyRunning();
                }
                JobRun run = jobRunRepository.saveAndFlush(
                        new JobRun(tenantId, normalized, JobRun.SYSTEM_ACTOR));
                auditService.record("SCHEDULER_JOB_TRIGGERED", "JOB_RUN", run.getJobRunId(),
                        Map.of("jobName", normalized, "jobRunId", run.getJobRunId().toString()));
                return run.getJobRunId();
            });
        } catch (DataIntegrityViolationException race) {
            throw jobAlreadyRunning();
        }
        return runner.runForTenant(tenantId, normalized, jobRunId);
    }

    private BusinessException jobAlreadyRunning() {
        return new BusinessException(HttpStatus.CONFLICT,
                "JOB_ALREADY_RUNNING",
                "This job already has a RUNNING run for the tenant");
    }

    private String normalize(String jobName) {
        if (jobName == null) {
            throw new IllegalArgumentException("Job name is required");
        }
        String normalized = jobName.trim().toUpperCase();
        if (!KNOWN_JOBS.contains(normalized)) {
            throw new IllegalArgumentException("Unknown scheduled job: " + jobName);
        }
        return normalized;
    }
}
