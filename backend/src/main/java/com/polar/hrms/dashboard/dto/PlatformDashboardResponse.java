package com.polar.hrms.dashboard.dto;

import java.util.List;

/**
 * Platform dashboard. It deliberately contains tenant registry counts only:
 * the platform administrator never sees tenant business data (D-24).
 */
public record PlatformDashboardResponse(
        TenantTotals tenants,
        List<RecentTenant> recentTenants,
        List<RecentTenant> suspendedTenants) {
}
