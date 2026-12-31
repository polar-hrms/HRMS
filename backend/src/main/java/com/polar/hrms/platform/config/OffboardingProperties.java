package com.polar.hrms.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * GAP-M2-04 / owner decision 10: tenant offboarding archives closed tenants
 * after the grace period, but permanent purge stays disabled by default.
 */
@ConfigurationProperties(prefix = "app.offboarding")
public class OffboardingProperties {

    private boolean purgeEnabled = false;

    public boolean isPurgeEnabled() {
        return purgeEnabled;
    }

    public void setPurgeEnabled(boolean purgeEnabled) {
        this.purgeEnabled = purgeEnabled;
    }
}
