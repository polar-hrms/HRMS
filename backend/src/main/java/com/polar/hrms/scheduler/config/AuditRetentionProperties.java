package com.polar.hrms.scheduler.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Retention window for {@code polar_audit.audit_events} (GAP-012).
 *
 * <p>The default matches the DPDP-aligned 365-day policy documented in
 * {@code OPERATIONS.md}. A value of zero or less disables the purge; the job
 * then records no run rather than deleting anything. Positive values below
 * the CERT-In rolling 180-day log floor are rejected, so the purge can never
 * be configured to delete sooner than 180 days.</p>
 */
@ConfigurationProperties(prefix = "app.audit")
public class AuditRetentionProperties {

    public static final int DEFAULT_RETENTION_DAYS = 365;
    public static final int MIN_RETENTION_DAYS = 180;

    private int retentionDays = DEFAULT_RETENTION_DAYS;

    public int getRetentionDays() {
        return retentionDays;
    }

    public void setRetentionDays(int retentionDays) {
        if (retentionDays > 0 && retentionDays < MIN_RETENTION_DAYS) {
            throw new IllegalArgumentException(
                    "app.audit.retention-days must be 0 (disabled) or at least "
                            + MIN_RETENTION_DAYS + " days (CERT-In log floor)");
        }
        this.retentionDays = retentionDays;
    }
}
