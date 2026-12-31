package com.polar.hrms.scheduler.service;

import com.polar.hrms.privacy.service.DataRetentionService;
import com.polar.hrms.scheduler.entity.JobRun;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * GAP-M10-04: per-category retention purge job. Dry-run is the default;
 * destructive deletion/anonymisation happens only when
 * {@code app.privacy.retention.dry-run=false}.
 */
@Component
public class DataRetentionJob implements TenantJob {

    private static final Logger log = LoggerFactory.getLogger(DataRetentionJob.class);

    private final DataRetentionService retentionService;

    public DataRetentionJob(DataRetentionService retentionService) {
        this.retentionService = retentionService;
    }

    @Override
    public String name() {
        return JobRun.DATA_RETENTION;
    }

    @Override
    public int execute(UUID tenantId) {
        int processed = retentionService.runForTenant(tenantId);
        log.info("Data retention processed {} row(s) for tenant {}", processed, tenantId);
        return processed;
    }
}
