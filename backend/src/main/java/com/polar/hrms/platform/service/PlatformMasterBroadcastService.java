package com.polar.hrms.platform.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.entity.Tenant;
import com.polar.hrms.tenant.repository.TenantRepository;
import com.polar.hrms.tenant.service.TenantMasterSeedService;
import com.polar.hrms.tenant.service.TenantMasterSeedService.MasterKind;
import com.polar.hrms.tenant.service.TenantMasterSeedService.SeedResult;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Explicit, additive platform broadcast for the Pattern A masters.
 *
 * <p>The broadcast only inserts rows a tenant does not have. It never updates,
 * deactivates or deletes tenant-owned rows, so a tenant that renamed
 * PERMANENT keeps its rename. Tenants are processed page by page, one tenant
 * transaction at a time.</p>
 */
@Service
public class PlatformMasterBroadcastService {

    private static final int TENANT_PAGE_SIZE = 100;

    /** One global master kind and whether tenant broadcast can copy it. */
    public record BroadcastCapability(
            String master,
            String label,
            boolean supported,
            String reason) {
    }

    private static final List<BroadcastCapability> CAPABILITIES = List.of(
            new BroadcastCapability("EMPLOYMENT_TYPES", "Employment types", true, null),
            new BroadcastCapability("LEAVE_TYPES", "Leave categories", true, null),
            new BroadcastCapability("COUNTRIES", "Countries", false,
                    "Tenants reference the platform country list live; there is no per-tenant copy to seed."),
            new BroadcastCapability("STATES", "States", false,
                    "Tenants reference the platform state list live; there is no per-tenant copy to seed."),
            new BroadcastCapability("CITIES", "Cities", false,
                    "Tenants reference the platform city list live; there is no per-tenant copy to seed."),
            new BroadcastCapability("GENDERS", "Genders", false,
                    "Tenant employee rows reference platform genders live; there is no per-tenant copy to seed."),
            new BroadcastCapability("MARITAL_STATUSES", "Marital statuses", false,
                    "Tenant employee rows reference platform marital statuses live; there is no per-tenant copy to seed."),
            new BroadcastCapability("DOCUMENT_CATEGORIES", "Document categories", false,
                    "Tenant documents reference platform document categories live; there is no per-tenant copy to seed."),
            new BroadcastCapability("PUNCH_TYPES", "Punch types", false,
                    "Tenant attendance rows reference platform punch types live; there is no per-tenant copy to seed."),
            new BroadcastCapability("ATTENDANCE_STATUSES", "Attendance statuses", false,
                    "Attendance status is derived by the attendance engine; no per-tenant copy exists to seed."));

    private final TenantRepository tenantRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final TenantMasterSeedService masterSeedService;
    private final AuditService auditService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    public PlatformMasterBroadcastService(
            TenantRepository tenantRepository,
            TenantAwareTransactionCallback transactionCallback,
            TenantMasterSeedService masterSeedService,
            AuditService auditService,
            org.springframework.jdbc.core.JdbcTemplate jdbcTemplate) {
        this.tenantRepository = tenantRepository;
        this.transactionCallback = transactionCallback;
        this.masterSeedService = masterSeedService;
        this.auditService = auditService;
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<BroadcastCapability> capabilities() {
        return CAPABILITIES;
    }

    public Map<String, Object> broadcast(String master, UUID platformAdminUserId) {
        return broadcast(master, platformAdminUserId, false);
    }

    /**
     * PADM-020: the dry-run reports how many tenants would be scanned and how
     * many platform master rows exist, without changing tenant data.
     */
    public Map<String, Object> broadcast(
            String master, UUID platformAdminUserId, boolean dryRun) {
        MasterKind kind = parseMaster(master);
        int tenantsScanned = 0;
        int tenantsUpdated = 0;
        int rowsInserted = 0;
        List<Map<String, Object>> failures = new ArrayList<>();
        int platformMasterRows = platformMasterRowCount(kind);

        int pageNumber = 0;
        Page<Tenant> page;
        do {
            page = tenantRepository.findAll(PageRequest.of(
                    pageNumber++, TENANT_PAGE_SIZE, Sort.by(Sort.Direction.ASC, "tenantId")));
            for (Tenant tenant : page.getContent()) {
                if (tenant.isDeleted()) {
                    continue;
                }
                tenantsScanned++;
                if (dryRun) {
                    continue;
                }
                try {
                    SeedResult result = transactionCallback.executeInTenant(tenant.getTenantId(), () -> {
                        SeedResult seeded = masterSeedService.seedMissing(
                                tenant.getTenantId(), platformAdminUserId, java.util.EnumSet.of(kind));
                        int inserted = seeded.employmentTypesInserted()
                                + seeded.leaveTypesInserted();
                        if (inserted > 0) {
                            auditService.recordPlatformTenantEvent(
                                    tenant.getTenantId(), platformAdminUserId,
                                    "TENANT_MASTERS_SEEDED", "TENANT", tenant.getTenantId(),
                                    Map.of(
                                            "master", kind.name(),
                                            "employmentTypes", seeded.employmentTypesInserted(),
                                            "leaveTypes", seeded.leaveTypesInserted(),
                                            "leavePolicies", seeded.leavePoliciesInserted()));
                        }
                        return seeded;
                    });
                    int inserted = result.employmentTypesInserted() + result.leaveTypesInserted();
                    if (inserted > 0) {
                        tenantsUpdated++;
                        rowsInserted += inserted;
                    }
                } catch (RuntimeException exception) {
                    Map<String, Object> failure = new LinkedHashMap<>();
                    failure.put("tenantId", tenant.getTenantId().toString());
                    failure.put("error", exception.getMessage() == null
                            ? exception.getClass().getSimpleName()
                            : exception.getMessage());
                    failures.add(failure);
                }
            }
        } while (page.hasNext());

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("master", kind.name());
        summary.put("tenantsScanned", tenantsScanned);
        summary.put("tenantsUpdated", tenantsUpdated);
        summary.put("rowsInserted", rowsInserted);
        summary.put("failures", failures);
        summary.put("dryRun", dryRun);
        summary.put("platformMasterRows", platformMasterRows);
        summary.put("potentialRows", dryRun ? platformMasterRows * tenantsScanned : rowsInserted);
        if (!dryRun) {
            auditService.record("PLATFORM_MASTER_BROADCAST", "PLATFORM_MASTER", null,
                    Map.of(
                            "master", kind.name(),
                            "tenantsScanned", tenantsScanned,
                            "tenantsUpdated", tenantsUpdated,
                            "rowsInserted", rowsInserted,
                            "failureCount", failures.size()));
        }
        return summary;
    }

    private int platformMasterRowCount(MasterKind kind) {
        if (kind == MasterKind.LEAVE_TYPES) {
            return jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM polar_sys.sys_leave_categories "
                            + "WHERE is_deleted = FALSE AND is_active = TRUE",
                    Integer.class);
        }
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM polar_sys.sys_employment_types "
                        + "WHERE is_deleted = FALSE AND is_active = TRUE",
                Integer.class);
    }

    private MasterKind parseMaster(String master) {
        String normalized = master == null ? "" : master.trim().toUpperCase(Locale.ROOT);
        if ("LEAVE_CATEGORIES".equals(normalized)) {
            return MasterKind.LEAVE_TYPES;
        }
        for (BroadcastCapability capability : CAPABILITIES) {
            if (capability.master().equals(normalized)) {
                if (capability.supported()) {
                    return MasterKind.valueOf(capability.master());
                }
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "Broadcast is not supported for " + normalized + ": " + capability.reason());
            }
        }
        throw new BusinessException(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "Unsupported master. Query /api/v1/platform/masters/broadcast-capabilities for supported kinds");
    }
}
