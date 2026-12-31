package com.polar.hrms.lev.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Phase 7 leave limits. Defaults keep the application runnable without new
 * required environment variables while still allowing per-environment
 * overrides.
 */
@Component
@ConfigurationProperties(prefix = "app.leave")
public class LeaveProperties {

    private int maxRequestDays = 30;
    private int maxLookbackDays = 90;
    private boolean allowSelfApproval = false;

    public int getMaxRequestDays() {
        return maxRequestDays;
    }

    public void setMaxRequestDays(int maxRequestDays) {
        this.maxRequestDays = maxRequestDays;
    }

    public int getMaxLookbackDays() {
        return maxLookbackDays;
    }

    public void setMaxLookbackDays(int maxLookbackDays) {
        this.maxLookbackDays = maxLookbackDays;
    }

    public boolean isAllowSelfApproval() {
        return allowSelfApproval;
    }

    public void setAllowSelfApproval(boolean allowSelfApproval) {
        this.allowSelfApproval = allowSelfApproval;
    }
}
