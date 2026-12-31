package com.polar.hrms.dashboard.service;

import com.polar.hrms.dashboard.dto.PlatformDashboardResponse;
import com.polar.hrms.dashboard.dto.RecentTenant;
import com.polar.hrms.dashboard.dto.TenantTotals;
import com.polar.hrms.tenant.entity.Tenant;
import com.polar.hrms.tenant.repository.TenantRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Platform administrator dashboard. The tenant registry is platform-owned and
 * not RLS-protected, so this uses the platform connection path directly, as the
 * Phase 3 tenant administration endpoints do. It never reads tenant business
 * data (D-24, D-52).
 */
@Service
public class PlatformDashboardService {

    private static final int RECENT_TENANT_LIMIT = 5;

    private final TenantRepository tenantRepository;

    public PlatformDashboardService(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    public PlatformDashboardResponse getDashboard() {
        Map<Short, Long> counts = new HashMap<>();
        for (Object[] row : tenantRepository.countByStatus()) {
            counts.put(((Number) row[0]).shortValue(), ((Number) row[1]).longValue());
        }
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        long active = counts.getOrDefault(Tenant.STATUS_ACTIVE, 0L);
        long suspended = counts.getOrDefault(Tenant.STATUS_SUSPENDED, 0L);
        // DB-001: "everything else is inactive" is the documented status
        // mapping, so the fourth bucket is the remainder. Reading the stored
        // INACTIVE constant would make a future status value disappear from
        // every bucket while still counting in the total.
        long inactive = Math.max(0L, total - active - suspended);
        TenantTotals totals = new TenantTotals(total, active, suspended, inactive);

        List<RecentTenant> recent = tenantRepository
                .findRecent(PageRequest.of(0, RECENT_TENANT_LIMIT)).stream()
                .map(this::toRecentTenant)
                .toList();
        // DASH-009: suspended tenants are the population that needs an
        // operator action, so the dashboard lists them instead of only
        // counting them.
        List<RecentTenant> suspendedTenants = tenantRepository
                .findByStatusNewestFirst(
                        Tenant.STATUS_SUSPENDED, PageRequest.of(0, RECENT_TENANT_LIMIT))
                .stream()
                .map(this::toRecentTenant)
                .toList();

        return new PlatformDashboardResponse(totals, recent, suspendedTenants);
    }

    private RecentTenant toRecentTenant(Tenant tenant) {
        return new RecentTenant(
                tenant.getTenantId(),
                tenant.getSlug(),
                tenant.getDisplayName(),
                tenant.getStatus(),
                tenant.getCreatedAt());
    }
}
