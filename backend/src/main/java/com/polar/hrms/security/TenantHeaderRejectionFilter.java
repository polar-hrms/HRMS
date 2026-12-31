package com.polar.hrms.security;

import com.polar.hrms.observability.CorrelationIdFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Production refuses tenant-selection headers outright. Tenant identity must
 * come from the JWT tenant_id claim.
 */
public class TenantHeaderRejectionFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (request.getHeader("X-Tenant-ID") != null
                || request.getHeader("X-Test-Tenant-Id") != null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.setContentType("application/json");
            response.getWriter().write(
                    "{\"code\":\"TENANT_HEADER_NOT_ALLOWED\","
                            + "\"message\":\"Tenant selection headers are not accepted in production\","
                            + "\"correlationId\":\"" + CorrelationIdFilter.currentRequestId() + "\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }
}
