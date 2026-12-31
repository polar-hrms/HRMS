package com.polar.hrms.security.jwt;

import tools.jackson.databind.json.JsonMapper;
import com.polar.hrms.exception.ErrorResponse;
import com.polar.hrms.observability.CorrelationIdFilter;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantContext;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Validates bearer access tokens and establishes the authenticated identity and
 * tenant context for the request. Invalid or missing tokens are left
 * unauthenticated; the security chain then rejects protected endpoints with
 * 401.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final TenantSessionValidator tenantSessionValidator;
    private final JsonMapper objectMapper;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            TenantSessionValidator tenantSessionValidator,
            JsonMapper objectMapper) {
        this.jwtService = jwtService;
        this.tenantSessionValidator = tenantSessionValidator;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = header.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            filterChain.doFilter(request, response);
            return;
        }

        AuthenticatedUser user;
        try {
            Claims claims = jwtService.parseAndValidate(token);
            if (!tenantSessionIsActive(claims)) {
                rejectRevokedToken(response);
                return;
            }
            user = toAuthenticatedUser(claims);
        } catch (JwtValidationException | IllegalArgumentException ex) {
            // Do not log the token. The request continues unauthenticated.
            filterChain.doFilter(request, response);
            return;
        }

        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(user, null, toAuthorities(user));
        SecurityContextHolder.getContext().setAuthentication(authentication);

        boolean openedTenantContext = false;
        if (user.tenantId() != null && !TenantContext.isOpen()) {
            TenantContext.open(user.tenantId());
            openedTenantContext = true;
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            if (openedTenantContext) {
                TenantContext.close();
            }
        }
    }

    private boolean tenantSessionIsActive(Claims claims) {
        Object rawTenantId = claims.get("tenant_id");
        if (rawTenantId == null) {
            return true;
        }
        UUID tenantId = UUID.fromString(rawTenantId.toString());
        Object rawEpoch = claims.get("session_epoch");
        if (!(rawEpoch instanceof Number epoch)) {
            return false;
        }
        return tenantSessionValidator.isSessionActive(tenantId, epoch.longValue());
    }

    private void rejectRevokedToken(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(java.nio.charset.StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(),
                ErrorResponse.of(
                        "TOKEN_REVOKED",
                        "Access token is no longer valid",
                        CorrelationIdFilter.currentRequestId()));
    }

    private AuthenticatedUser toAuthenticatedUser(Claims claims) {
        UUID userId = UUID.fromString(claims.getSubject());
        UUID tenantId = claims.get("tenant_id") == null
                ? null
                : UUID.fromString(claims.get("tenant_id", String.class));
        String email = claims.get("email", String.class);
        if (email == null) {
            throw new IllegalArgumentException("Access token is missing the email claim");
        }
        return new AuthenticatedUser(
                userId,
                tenantId,
                email,
                stringList(claims.get("roles")),
                stringList(claims.get("permissions")));
    }

    private List<String> stringList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        List<String> result = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item != null) {
                result.add(item.toString());
            }
        }
        return List.copyOf(result);
    }

    private List<SimpleGrantedAuthority> toAuthorities(AuthenticatedUser user) {
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        for (String role : user.roles()) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
        }
        for (String permission : user.permissions()) {
            authorities.add(new SimpleGrantedAuthority(permission));
        }
        return authorities;
    }
}
