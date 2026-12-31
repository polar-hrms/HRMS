package com.polar.hrms.scheduler.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Data-retention job settings (GAP-M10-04, owner decision 4). Dry-run is on
 * by default: the job counts candidates and audits the run without deleting or
 * anonymising rows until an operator explicitly sets dry-run=false.
 */
@ConfigurationProperties(prefix = "app.privacy.retention")
public class DataRetentionProperties {

    private boolean dryRun = true;
    private int batchSize = 500;

    public boolean isDryRun() {
        return dryRun;
    }

    public void setDryRun(boolean dryRun) {
        this.dryRun = dryRun;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }
}
