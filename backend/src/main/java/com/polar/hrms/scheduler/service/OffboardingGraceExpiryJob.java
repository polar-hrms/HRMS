package com.polar.hrms.scheduler.service;

import com.polar.hrms.platform.service.PlatformOffboardingService;
import com.polar.hrms.scheduler.entity.JobRun;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * D11 / PADM-001: suspends tenants whose offboarding grace period has ended.
 * Tenants keep access during the grace period so they can export their data.
 */
@Component
public class OffboardingGraceExpiryJob implements TenantJob {

    private final PlatformOffboardingService offboardingService;

    public OffboardingGraceExpiryJob(PlatformOffboardingService offboardingService) {
        this.offboardingService = offboardingService;
    }

    @Override
    public String name() {
        return JobRun.OFFBOARDING_GRACE_EXPIRY;
    }

    @Override
    public int execute(UUID tenantId) {
        return offboardingService.expireGraceIfDue(tenantId);
    }
}
