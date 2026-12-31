package com.polar.hrms.security;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * PADM-004: named platform operator roles and the single server-side
 * role-by-endpoint matrix from the audit report §5.3.
 */
public final class PlatformRoles {

    public static final String OWNER = "OWNER";
    public static final String BILLING = "BILLING";
    public static final String COMPLIANCE = "COMPLIANCE";
    public static final String SUPPORT = "SUPPORT";
    public static final String AUDITOR = "AUDITOR";

    public static final List<String> ALL = List.of(OWNER, BILLING, COMPLIANCE, SUPPORT, AUDITOR);

    public static final String ROLE_PREFIX = "PLATFORM_";
    public static final String ROLE_OWNER = "PLATFORM_OWNER";
    public static final String ROLE_BILLING = "PLATFORM_BILLING";
    public static final String ROLE_COMPLIANCE = "PLATFORM_COMPLIANCE";
    public static final String ROLE_SUPPORT = "PLATFORM_SUPPORT";
    public static final String ROLE_AUDITOR = "PLATFORM_AUDITOR";
    public static final String ROLE_ADMIN = "PLATFORM_ADMIN";
    public static final String ROLE_MFA_PENDING = "PLATFORM_MFA_PENDING";

    public static final String HAS_ANY_PLATFORM_ROLE =
            "hasAnyRole('PLATFORM_ADMIN','PLATFORM_OWNER','PLATFORM_BILLING',"
                    + "'PLATFORM_COMPLIANCE','PLATFORM_SUPPORT','PLATFORM_AUDITOR')";

    public static final String HAS_ANY_PLATFORM_ROLE_OR_PENDING =
            "hasAnyRole('PLATFORM_ADMIN','PLATFORM_OWNER','PLATFORM_BILLING',"
                    + "'PLATFORM_COMPLIANCE','PLATFORM_SUPPORT','PLATFORM_AUDITOR',"
                    + "'PLATFORM_MFA_PENDING')";

    private PlatformRoles() {
    }

    public static List<String> grantedRoles(String role) {
        return switch (role) {
            case OWNER -> List.of(ROLE_ADMIN, ROLE_OWNER);
            case BILLING -> List.of(ROLE_BILLING);
            case COMPLIANCE -> List.of(ROLE_COMPLIANCE);
            case SUPPORT -> List.of(ROLE_SUPPORT);
            case AUDITOR -> List.of(ROLE_AUDITOR);
            default -> throw new IllegalArgumentException("Unknown platform role");
        };
    }

    public static boolean isValid(String role) {
        return role != null && ALL.contains(role);
    }

    public static String capabilityRole(Collection<String> granted) {
        if (granted == null) {
            return null;
        }
        if (granted.contains(ROLE_ADMIN) || granted.contains(ROLE_OWNER)) {
            return OWNER;
        }
        if (granted.contains(ROLE_BILLING)) {
            return BILLING;
        }
        if (granted.contains(ROLE_COMPLIANCE)) {
            return COMPLIANCE;
        }
        if (granted.contains(ROLE_SUPPORT)) {
            return SUPPORT;
        }
        if (granted.contains(ROLE_AUDITOR)) {
            return AUDITOR;
        }
        return null;
    }

    public static boolean isPendingMfaOnly(Collection<String> granted) {
        return granted != null
                && granted.contains(ROLE_MFA_PENDING)
                && capabilityRole(granted) == null;
    }

    /**
     * Server-side role-by-endpoint matrix (report §5.3). Returns true only when
     * the capability role may call this platform path and method.
     */
    public static boolean allows(String role, String method, String path) {
        if (role == null) {
            return false;
        }
        boolean read = "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method);
        if (path.startsWith("/api/v1/platform/operator-users")
                || path.startsWith("/api/v1/platform/settings")) {
            return OWNER.equals(role);
        }
        if (path.startsWith("/api/v1/platform/operations")
                || path.startsWith("/api/v1/platform/health")) {
            return read
                    ? Set.of(OWNER, SUPPORT, AUDITOR).contains(role)
                    : OWNER.equals(role);
        }
        if (path.startsWith("/api/v1/platform/announcements")
                || path.startsWith("/api/v1/platform/contact-log")
                || path.startsWith("/api/v1/platform/support-requests")) {
            return Set.of(OWNER, SUPPORT).contains(role);
        }
        if (path.startsWith("/api/v1/platform/audit")) {
            return Set.of(OWNER, COMPLIANCE, AUDITOR).contains(role);
        }
        if (path.startsWith("/api/v1/platform/dashboard/billing")) {
            return Set.of(OWNER, BILLING, SUPPORT, AUDITOR).contains(role);
        }
        if (path.startsWith("/api/v1/platform/billing")) {
            return read
                    ? Set.of(OWNER, BILLING, AUDITOR).contains(role)
                    : Set.of(OWNER, BILLING).contains(role);
        }
        if (path.startsWith("/api/v1/platform/compliance/reviews")) {
            return read
                    ? Set.of(OWNER, COMPLIANCE, AUDITOR).contains(role)
                    : OWNER.equals(role);
        }
        if (path.startsWith("/api/v1/platform/privacy/breach-incidents")) {
            return read
                    ? Set.of(OWNER, COMPLIANCE, AUDITOR).contains(role)
                    : Set.of(OWNER, COMPLIANCE).contains(role);
        }
        if (path.startsWith("/api/v1/platform/privacy")) {
            return Set.of(OWNER, COMPLIANCE).contains(role);
        }
        if (path.startsWith("/api/v1/platform/tenants/")
                && (path.endsWith("/subscription")
                || path.endsWith("/subscription/change")
                || path.endsWith("/subscription/history")
                || path.endsWith("/usage"))) {
            return read ? true : Set.of(OWNER, BILLING).contains(role);
        }
        if (path.startsWith("/api/v1/platform/tenants")) {
            return read || OWNER.equals(role);
        }
        if (path.startsWith("/api/v1/platform/masters")) {
            return read || OWNER.equals(role);
        }
        if (path.startsWith("/api/v1/platform/workflow-templates")
                || path.startsWith("/api/v1/platform/notification-templates")) {
            return read || OWNER.equals(role);
        }
        if (path.startsWith("/api/v1/platform/subscription-plans")
                || path.startsWith("/api/v1/platform/features")) {
            return read || Set.of(OWNER, BILLING).contains(role);
        }
        if (path.startsWith("/api/v1/platform/subscription-requests")) {
            return read || Set.of(OWNER, BILLING).contains(role);
        }
        // View dashboard/tenants/metadata is allowed for every operator role;
        // any other platform write is Owner-only.
        return read || OWNER.equals(role);
    }

    /** Destructive platform actions that require a fresh second factor. */
    public static boolean stepUpRequired(String method, String path) {
        if (path != null && path.contains("?")) {
            path = path.substring(0, path.indexOf('?'));
        }
        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)
                || "OPTIONS".equalsIgnoreCase(method)) {
            return false;
        }
        if (path.startsWith("/api/v1/platform/operator-users")
                || path.startsWith("/api/v1/platform/settings")
                || path.startsWith("/api/v1/platform/announcements")
                || path.startsWith("/api/v1/platform/support-requests")
                || path.startsWith("/api/v1/platform/subscription-requests")) {
            return true;
        }
        if (path.startsWith("/api/v1/platform/masters/")) {
            return true;
        }
        if (path.equals("/api/v1/platform/billing/refunds")
                || path.equals("/api/v1/platform/billing/offline-payments")
                || path.equals("/api/v1/platform/billing/settlements")
                || path.equals("/api/v1/platform/billing/write-offs")
                || path.equals("/api/v1/platform/billing/ledger/period-close")
                || path.equals("/api/v1/platform/billing/ledger/backfill")
                || path.equals("/api/v1/platform/billing/ledger/recognize")
                || path.equals("/api/v1/platform/billing/events/process")
                || path.startsWith("/api/v1/platform/billing/events/")
                || path.startsWith("/api/v1/platform/billing/alerts/")
                || path.startsWith("/api/v1/platform/billing/invoices/")
                || path.startsWith("/api/v1/platform/billing/tenants/")
                || path.equals("/api/v1/platform/compliance/reviews")) {
            return true;
        }
        if (path.matches("^/api/v1/platform/tenants/[^/]+/(status|offboard|"
                + "offboarding/archive|offboarding/purge)$")) {
            return true;
        }
        return path.matches("^/api/v1/platform/tenants/[^/]+/subscription(/change)?$");
    }
}
