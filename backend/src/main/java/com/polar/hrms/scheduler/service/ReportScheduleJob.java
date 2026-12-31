package com.polar.hrms.scheduler.service;

import com.polar.hrms.platform.service.TenantSubscriptionService;
import com.polar.hrms.report.service.ScheduledReportService;
import com.polar.hrms.scheduler.entity.JobRun;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * GAP-M9-03: runs due scheduled reports for one tenant. Task 2: a locked
 * tenant's scheduled reports are skipped until a paid subscription is active.
 */
@Component
public class ReportScheduleJob implements TenantJob {

    private final ScheduledReportService scheduledReportService;
    private final TenantSubscriptionService subscriptionService;

    public ReportScheduleJob(
            ScheduledReportService scheduledReportService,
            TenantSubscriptionService subscriptionService) {
        this.scheduledReportService = scheduledReportService;
        this.subscriptionService = subscriptionService;
    }

    @Override
    public String name() {
        return JobRun.REPORT_SCHEDULE_RUN;
    }

    @Override
    public int execute(UUID tenantId) {
        if (subscriptionService.evaluateAccess(tenantId).locked()) {
            return 0;
        }
        return scheduledReportService.runDue(tenantId);
    }
}
