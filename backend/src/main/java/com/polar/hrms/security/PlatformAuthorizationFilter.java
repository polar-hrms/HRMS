package com.polar.hrms.security;

import com.polar.hrms.auth.entity.MfaCredential;
import com.polar.hrms.auth.service.MfaService;
import com.polar.hrms.exception.ErrorResponse;
import com.polar.hrms.observability.CorrelationIdFilter;
import com.polar.hrms.security.jwt.JwtService;
import com.polar.hrms.security.jwt.JwtValidationException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * PADM-024/PADM-004/PADM-005: evaluates platform URL authorization before MVC
 * body validation, so a wrong-role caller gets 403 (or 401 when anonymous)
 * regardless of body validity. Enforces mandatory MFA, the role-by-endpoint
 * matrix and step-up for destructive actions. Shared global-master reads stay
 * allowed for tenant permissions and are enforced again by method security.
 */
public class PlatformAuthorizationFilter extends OncePerRequestFilter {

    private static final String PLATFORM_PREFIX = "/api/v1/platform";
    private static final String STEP_UP_HEADER = "X-Step-Up-Token";

    private static final Set<String> SHARED_READ_PATHS = Set.of(
            "/api/v1/platform/countries",
            "/api/v1/platform/states",
            "/api/v1/platform/cities",
            "/api/v1/platform/currencies",
            "/api/v1/platform/timezones",
            "/api/v1/platform/date-formats",
            "/api/v1/platform/employment-types",
            "/api/v1/platform/document-categories",
            "/api/v1/platform/genders",
            "/api/v1/platform/marital-statuses",
            "/api/v1/platform/leave-categories",
            "/api/v1/platform/punch-types",
            "/api/v1/platform/attendance-statuses");

    private static final Logger log = LoggerFactory.getLogger(PlatformAuthorizationFilter.class);

    private final JsonMapper objectMapper;
    private final JwtService jwtService;
    private final MfaService mfaService;
    private final JdbcTemplate jdbcTemplate;
    private final boolean platformMfaRequired;

    public PlatformAuthorizationFilter(
            JsonMapper objectMapper,
            JwtService jwtService,
            MfaService mfaService,
            JdbcTemplate jdbcTemplate,
            boolean platformMfaRequired) {
        this.objectMapper = objectMapper;
        this.jwtService = jwtService;
        this.mfaService = mfaService;
        this.jdbcTemplate = jdbcTemplate;
        this.platformMfaRequired = platformMfaRequired;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI();
        boolean platformPath = path.equals(PLATFORM_PREFIX) || path.startsWith(PLATFORM_PREFIX + "/");
        if (!platformPath) {
            filterChain.doFilter(request, response);
            return;
        }
        if ("GET".equalsIgnoreCase(request.getMethod()) && SHARED_READ_PATHS.contains(path)) {
            filterChain.doFilter(request, response);
            return;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AuthenticatedUser user)) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED,
                    "UNAUTHORIZED", "Authentication is required");
            return;
        }
        if (PlatformRoles.isPendingMfaOnly(user.roles())) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN,
                    "MFA_REQUIRED", "Enroll multi-factor authentication before using the platform console");
            return;
        }
        String role = PlatformRoles.capabilityRole(user.roles());
        if (role == null) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN,
                    "FORBIDDEN", "Access is denied");
            return;
        }
        // PADM-005: live check so disabling MFA closes existing access tokens.
        // Task 1: when APP_PLATFORM_MFA_REQUIRED=false, operators without MFA
        // keep full access and step-up falls back to the account password.
        if (platformMfaRequired && !mfaService.isMfaEnabled(
                null, MfaCredential.OWNER_PLATFORM_USER, user.userId())) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN,
                    "MFA_REQUIRED", "Multi-factor authentication is required for platform operators");
            return;
        }
        if (!ipAllowed(request)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN,
                    "IP_NOT_ALLOWED", "Your network address is not allowed for the platform console");
            return;
        }
        if (!PlatformRoles.allows(role, request.getMethod(), path)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN,
                    "FORBIDDEN", "Your platform role cannot perform this action");
            return;
        }
        if (PlatformRoles.stepUpRequired(request.getMethod(), path)) {
            String stepUpToken = request.getHeader(STEP_UP_HEADER);
            if (stepUpToken == null || stepUpToken.isBlank()) {
                writeError(response, HttpServletResponse.SC_FORBIDDEN,
                        "STEP_UP_REQUIRED",
                        "Confirm your identity with a fresh authenticator code");
                return;
            }
            try {
                UUID stepUpUser = jwtService.parseStepUpToken(stepUpToken);
                if (!user.userId().equals(stepUpUser)) {
                    throw new JwtValidationException("Step-up token belongs to another user", null);
                }
            } catch (JwtValidationException ex) {
                writeError(response, HttpServletResponse.SC_FORBIDDEN,
                        "INVALID_STEP_UP_TOKEN",
                        "Step-up confirmation is invalid or expired");
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    /**
     * PADM-005: optional platform IP allowlist, off by default. Exact IPs and
     * IPv4/IPv6 CIDR prefix entries are accepted. Empty or unparseable entries
     * are ignored; if no valid entry remains, access is allowed (both to avoid
     * locking every operator out) and a warning is logged.
     */
    private boolean ipAllowed(HttpServletRequest request) {
        boolean enabled = false;
        String list = "";
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                    SELECT setting_key, setting_value::text AS v
                    FROM polar_sys.sys_app_settings
                    WHERE is_deleted = FALSE
                      AND setting_key IN ('security.ip_allowlist_enabled', 'security.ip_allowlist')
                    """);
            for (Map<String, Object> row : rows) {
                Object parsed = objectMapper.readValue(row.get("v").toString(), Object.class);
                if ("security.ip_allowlist_enabled".equals(row.get("setting_key"))) {
                    enabled = Boolean.TRUE.equals(parsed);
                } else if (parsed != null) {
                    list = parsed.toString();
                }
            }
        } catch (Exception ex) {
            log.warn("Platform IP allowlist lookup failed; allowing request to avoid lockout: {}",
                    ex.getClass().getSimpleName());
            return true;
        }
        if (!enabled) {
            return true;
        }
        List<String> entries = new ArrayList<>();
        for (String raw : list.split(",")) {
            String entry = raw.trim();
            if (!entry.isEmpty() && isValidEntry(entry)) {
                entries.add(entry);
            }
        }
        if (entries.isEmpty()) {
            log.warn("Platform IP allowlist is enabled but has no valid entries; allowing request to avoid lockout");
            return true;
        }
        String remote = request.getRemoteAddr();
        for (String entry : entries) {
            if (matches(remote, entry)) {
                return true;
            }
        }
        return false;
    }

    private boolean isValidEntry(String entry) {
        try {
            if (entry.contains("/")) {
                String[] parts = entry.split("/", -1);
                if (parts.length != 2) return false;
                InetAddress address = InetAddress.getByName(parts[0]);
                int prefix = Integer.parseInt(parts[1]);
                return prefix >= 0 && prefix <= address.getAddress().length * 8;
            }
            InetAddress.getByName(entry);
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    private boolean matches(String remote, String entry) {
        try {
            InetAddress client = InetAddress.getByName(remote);
            if (!entry.contains("/")) {
                return client.equals(InetAddress.getByName(entry));
            }
            String[] parts = entry.split("/", -1);
            InetAddress network = InetAddress.getByName(parts[0]);
            byte[] clientBytes = client.getAddress();
            byte[] networkBytes = network.getAddress();
            if (clientBytes.length != networkBytes.length) {
                return false;
            }
            int bits = Integer.parseInt(parts[1]);
            for (int i = 0; i < bits; i++) {
                int mask = 1 << (7 - (i % 8));
                if ((clientBytes[i / 8] & mask) != (networkBytes[i / 8] & mask)) {
                    return false;
                }
            }
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    private void writeError(
            HttpServletResponse response,
            int status,
            String code,
            String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(),
                ErrorResponse.of(code, message, CorrelationIdFilter.currentRequestId()));
    }
}
