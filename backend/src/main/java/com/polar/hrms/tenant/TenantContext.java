package com.polar.hrms.tenant;

import java.util.Optional;
import java.util.UUID;

/**
 * Request-scoped tenant identity.
 *
 * <p>The tenant id must originate from authenticated server-side identity (or
 * the explicit provisioning path in {@code TenantService}). It is never read
 * from a request body or query parameter.</p>
 */
public final class TenantContext {

    private static final ThreadLocal<UUID> CURRENT_TENANT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void open(UUID tenantId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenantId must not be null");
        }
        if (CURRENT_TENANT.get() != null) {
            throw new IllegalStateException("Tenant context is already open");
        }
        CURRENT_TENANT.set(tenantId);
    }

    public static void close() {
        CURRENT_TENANT.remove();
    }

    public static Optional<UUID> getTenantId() {
        return Optional.ofNullable(CURRENT_TENANT.get());
    }

    public static UUID requireTenantId() {
        UUID tenantId = CURRENT_TENANT.get();
        if (tenantId == null) {
            throw new IllegalStateException("No tenant context is open");
        }
        return tenantId;
    }

    public static boolean isOpen() {
        return CURRENT_TENANT.get() != null;
    }
}
