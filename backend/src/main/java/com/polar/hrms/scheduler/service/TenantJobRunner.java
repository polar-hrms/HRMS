package com.polar.hrms.scheduler.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.observability.HrmsMetrics;
import com.polar.hrms.scheduler.entity.JobRun;
import com.polar.hrms.scheduler.repository.JobRunRepository;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.entity.Tenant;
import com.polar.hrms.tenant.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Runs a job once per active tenant (D-56).
 *
 * <p>Each tenant gets its own transaction and its own sys_job_runs row. A
 * failure is recorded as FAILED and the loop continues with the next tenant;
 * one tenant's data problem can never roll back another tenant's work. The
 * tenant setting is transaction-local, so nothing leaks between iterations.</p>
 */
@Service
public class TenantJobRunner {

    private static final Logger log = LoggerFactory.getLogger(TenantJobRunner.class);

    private final TenantRepository tenantRepository;
    private final JobRunRepository jobRunRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final HrmsMetrics metrics;
    private final Map<String, TenantJob> jobs = new HashMap<>();

    public TenantJobRunner(
            TenantRepository tenantRepository,
            JobRunRepository jobRunRepository,
            TenantAwareTransactionCallback transactionCallback,
            HrmsMetrics metrics,
            List<TenantJob> tenantJobs) {
        this.tenantRepository = tenantRepository;
        this.jobRunRepository = jobRunRepository;
        this.transactionCallback = transactionCallback;
        this.metrics = metrics;
        for (TenantJob job : tenantJobs) {
            jobs.put(job.name(), job);
        }
    }

    public List<JobRunResult> runForAllTenants(String jobName) {
        TenantJob job = requireJob(jobName);
        List<JobRunResult> results = new ArrayList<>();
        for (Tenant tenant : tenantRepository.findActiveByStatus(Tenant.STATUS_ACTIVE)) {
            results.add(runForTenant(tenant.getTenantId(), job, null));
        }
        return results;
    }

    public JobRunResult runForTenant(UUID tenantId, String jobName) {
        return runForTenant(tenantId, requireJob(jobName), null);
    }

    /**
     * Runs a job against a RUNNING row the caller already committed, for
     * example the manual trigger that writes the row together with its audit
     * event (DB-004). A null id creates the row here, which is the scheduled
     * path.
     */
    public JobRunResult runForTenant(UUID tenantId, String jobName, UUID jobRunId) {
        return runForTenant(tenantId, requireJob(jobName), jobRunId);
    }

    private JobRunResult runForTenant(UUID tenantId, TenantJob job, UUID jobRunId) {
        UUID createdRunId;
        if (jobRunId != null) {
            createdRunId = jobRunId;
        } else {
            // WF-SCHED-002: the scheduled path skips a job that already has a
            // RUNNING row for this tenant instead of overlapping with it.
            try {
                createdRunId = transactionCallback.executeInTenant(tenantId, () -> {
                    if (jobRunRepository.findFirstByTenantIdAndJobNameAndStatus(
                            tenantId, job.name(), JobRun.STATUS_RUNNING).isPresent()) {
                        return null;
                    }
                    return jobRunRepository.saveAndFlush(
                            new JobRun(tenantId, job.name(), JobRun.SYSTEM_ACTOR))
                            .getJobRunId();
                });
            } catch (DataIntegrityViolationException race) {
                createdRunId = null;
            }
            if (createdRunId == null) {
                return new JobRunResult(tenantId, job.name(), JobRun.STATUS_SKIPPED, 0,
                        "JOB_ALREADY_RUNNING");
            }
        }
        final UUID started = createdRunId;
        try {
            int processed = transactionCallback.executeInTenant(tenantId, () -> {
                int count = job.execute(tenantId);
                JobRun managed = jobRunRepository.findById(started)
                        .orElseThrow(() -> new IllegalStateException(
                                "Job run row disappeared: " + started));
                managed.complete(JobRun.STATUS_COMPLETED, count, null);
                jobRunRepository.saveAndFlush(managed);
                return count;
            });
            metrics.jobRun(job.name(), JobRun.STATUS_COMPLETED);
            return new JobRunResult(
                    tenantId, job.name(), JobRun.STATUS_COMPLETED, processed, null);
        } catch (RuntimeException exception) {
            log.error("Scheduled job {} failed for tenant {}",
                    job.name(), tenantId, exception);
            String message = exception.getMessage() == null
                    ? exception.getClass().getSimpleName()
                    : exception.getMessage();
            try {
                transactionCallback.executeInTenant(tenantId, () -> {
                    JobRun managed = jobRunRepository.findById(started)
                            .orElse(null);
                    if (managed != null
                            && JobRun.STATUS_RUNNING.equals(managed.getStatus())) {
                        managed.complete(JobRun.STATUS_FAILED, 0, message);
                        jobRunRepository.saveAndFlush(managed);
                    }
                    return null;
                });
            } catch (RuntimeException failureRecordException) {
                log.error("Could not record FAILED job run {} for tenant {}",
                        started, tenantId, failureRecordException);
            }
            metrics.jobRun(job.name(), JobRun.STATUS_FAILED);
            return new JobRunResult(
                    tenantId, job.name(), JobRun.STATUS_FAILED, 0, message);
        }
    }

    private TenantJob requireJob(String jobName) {
        TenantJob job = jobs.get(jobName);
        if (job == null) {
            throw new IllegalArgumentException("Unknown scheduled job: " + jobName);
        }
        return job;
    }

    public record JobRunResult(
            UUID tenantId,
            String jobName,
            String status,
            int processedCount,
            String errorMessage) {
    }
}
