package com.polar.hrms.tenant;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Development/test-only tenant header support.
 *
 * <p>Production tenant identity comes exclusively from the JWT {@code tenant_id}
 * claim. This filter is never installed in the production security chain, and a
 * separate rejection filter refuses the header outright in prod.</p>
 *
 * <p>When a JWT is present, the JWT filter has already opened the tenant
 * context, so a header can never override an authenticated tenant.</p>
 */
public class TenantContextFilter extends OncePerRequestFilter {

    public static final String TENANT_ID_ATTRIBUTE = "com.polar.hrms.tenantId";
    public static final String TEST_TENANT_HEADER = "X-Tenant-ID";
    public static final String LEGACY_TEST_TENANT_HEADER = "X-Test-Tenant-Id";

    private final boolean testHeaderEnabled;
    private final boolean prodProfile;

    public TenantContextFilter(boolean testHeaderEnabled, boolean prodProfile) {
        this.testHeaderEnabled = testHeaderEnabled;
        this.prodProfile = prodProfile;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (!testHeaderEnabled || prodProfile || TenantContext.isOpen()) {
            filterChain.doFilter(request, response);
            return;
        }

        UUID tenantId = resolveTenantId(request);
        if (tenantId == null) {
            filterChain.doFilter(request, response);
            return;
        }

        TenantContext.open(tenantId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            TenantContext.close();
        }
    }

    private UUID resolveTenantId(HttpServletRequest request) {
        Object attribute = request.getAttribute(TENANT_ID_ATTRIBUTE);
        if (attribute instanceof UUID tenantId) {
            return tenantId;
        }
        String header = request.getHeader(TEST_TENANT_HEADER);
        if (header == null || header.isBlank()) {
            header = request.getHeader(LEGACY_TEST_TENANT_HEADER);
        }
        if (header == null || header.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(header.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
