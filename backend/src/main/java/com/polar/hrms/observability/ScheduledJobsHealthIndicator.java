package com.polar.hrms.observability;

import com.polar.hrms.scheduler.config.ScheduledJobsProperties;
import com.polar.hrms.scheduler.entity.JobRun;
import com.polar.hrms.scheduler.repository.JobRunRepository;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.entity.Tenant;
import com.polar.hrms.tenant.repository.TenantRepository;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Reports DOWN when any active tenant has not had a successful run of a job
 * within roughly twice its cron window. Thresholds are deliberately coarse
 * because cron expressions are configurable; OPERATIONS.md documents the
 * approximation.
 */
@Component("scheduledJobs")
public class ScheduledJobsHealthIndicator implements HealthIndicator {

    private static final Map<String, Duration> MAX_AGE = Map.ofEntries(
            Map.entry(JobRun.AUTO_ABSENT_MARKER, Duration.ofHours(48)),
            Map.entry(JobRun.LEAVE_ACCRUAL, Duration.ofDays(62)),
            Map.entry(JobRun.AUDIT_RETENTION, Duration.ofHours(48)),
            Map.entry(JobRun.DATA_RETENTION, Duration.ofHours(48)),
            Map.entry(JobRun.BREACH_DEADLINE_REMINDER, Duration.ofHours(48)),
            Map.entry(JobRun.LEAVE_CARRY_FORWARD, Duration.ofDays(400)),
            Map.entry(JobRun.OVERTIME_CALCULATION, Duration.ofHours(48)),
            Map.entry(JobRun.MISSING_PUNCH_DETECTION, Duration.ofHours(48)),
            Map.entry(JobRun.NOTIFICATION_RETRY, Duration.ofHours(24)),
            Map.entry(JobRun.DOCUMENT_EXPIRY_ALERTS, Duration.ofHours(48)),
            Map.entry(JobRun.LEAVE_ESCALATION_SCAN, Duration.ofHours(48)),
            Map.entry(JobRun.REPORT_SCHEDULE_RUN, Duration.ofHours(48)),
            Map.entry(JobRun.SUBSCRIPTION_TRIAL_REMINDER, Duration.ofHours(48)));

    private final ScheduledJobsProperties properties;
    private final TenantRepository tenantRepository;
    private final JobRunRepository jobRunRepository;
    private final TenantAwareTransactionCallback transactionCallback;

    public ScheduledJobsHealthIndicator(
            ScheduledJobsProperties properties,
            TenantRepository tenantRepository,
            JobRunRepository jobRunRepository,
            TenantAwareTransactionCallback transactionCallback) {
        this.properties = properties;
        this.tenantRepository = tenantRepository;
        this.jobRunRepository = jobRunRepository;
        this.transactionCallback = transactionCallback;
    }

    @Override
    public Health health() {
        if (!properties.isEnabled()) {
            return Health.up()
                    .withDetail("scheduler", "disabled")
                    .build();
        }
        Instant now = Instant.now();
        Map<String, String> overdue = new LinkedHashMap<>();
        for (Tenant tenant : tenantRepository.findActiveByStatus(Tenant.STATUS_ACTIVE)) {
            for (String job : MAX_AGE.keySet()) {
                Optional<JobRun> last = lastSuccessful(tenant.getTenantId(), job);
                Instant finishedAt = last.map(JobRun::getFinishedAt).orElse(null);
                if (finishedAt == null
                        || Duration.between(finishedAt, now).compareTo(MAX_AGE.get(job)) > 0) {
                    overdue.put(
                            tenant.getTenantId() + ":" + job,
                            finishedAt == null ? "never succeeded" : finishedAt.toString());
                }
            }
        }
        Health.Builder builder = overdue.isEmpty() ? Health.up() : Health.down();
        return builder.withDetail("overdue", overdue).build();
    }

    private Optional<JobRun> lastSuccessful(UUID tenantId, String job) {
        return transactionCallback.executeInTenant(tenantId, () ->
                jobRunRepository.findTopByTenantIdAndJobNameAndStatusOrderByFinishedAtDesc(
                        tenantId, job, JobRun.STATUS_COMPLETED));
    }
}
