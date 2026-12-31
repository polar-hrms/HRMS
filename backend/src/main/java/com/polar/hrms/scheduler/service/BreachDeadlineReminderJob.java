package com.polar.hrms.scheduler.service;

import com.polar.hrms.privacy.service.BreachRegisterService;
import com.polar.hrms.scheduler.entity.JobRun;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * GAP-M10-05: daily reminder for open breach incidents whose board
 * notification deadline falls within 24 hours.
 */
@Component
public class BreachDeadlineReminderJob implements TenantJob {

    private static final Logger log = LoggerFactory.getLogger(BreachDeadlineReminderJob.class);

    private final BreachRegisterService breachRegisterService;

    public BreachDeadlineReminderJob(BreachRegisterService breachRegisterService) {
        this.breachRegisterService = breachRegisterService;
    }

    @Override
    public String name() {
        return JobRun.BREACH_DEADLINE_REMINDER;
    }

    @Override
    public int execute(UUID tenantId) {
        int sent = breachRegisterService.runRemindersForTenant(tenantId);
        log.info("Breach deadline reminder sent {} notification batch(es) for tenant {}",
                sent, tenantId);
        return sent;
    }
}
