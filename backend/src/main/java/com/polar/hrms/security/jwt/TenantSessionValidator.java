package com.polar.hrms.security.jwt;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * GAP-M2-01: checks that a tenant access token still matches the tenant's
 * current session epoch and that the tenant is active. Reads the platform-owned
 * registry table directly so the check works before the request opens a tenant
 * context.
 */
@Component
public class TenantSessionValidator {

    private final JdbcTemplate jdbcTemplate;

    public TenantSessionValidator(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean isSessionActive(UUID tenantId, long sessionEpoch) {
        if (tenantId == null) {
            return true;
        }
        Long currentEpoch = jdbcTemplate.query(
                """
                        SELECT session_epoch
                        FROM polar_tenant.tenant_tenants
                        WHERE tenant_id = ?
                          AND status = 1
                          AND is_active = TRUE
                          AND is_deleted = FALSE
                        """,
                rs -> rs.next() ? Long.valueOf(rs.getLong(1)) : null,
                tenantId);
        return currentEpoch != null && currentEpoch == sessionEpoch;
    }
}
