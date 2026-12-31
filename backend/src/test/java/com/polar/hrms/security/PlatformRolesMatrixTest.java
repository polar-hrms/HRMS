package com.polar.hrms.security;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PADM-004: unit coverage of every role-by-capability cell in report §5.3,
 * including reserved endpoints that are wired in later phases.
 */
class PlatformRolesMatrixTest {

    private record Capability(String method, String path, Set<String> allowed) {
    }

    private static final List<Capability> CAPABILITIES = List.of(
            new Capability("GET", "/api/v1/platform/tenants?size=1",
                    Set.of("OWNER", "BILLING", "COMPLIANCE", "SUPPORT", "AUDITOR")),
            new Capability("PATCH", "/api/v1/platform/tenants/11111111-1111-1111-1111-111111111111/status",
                    Set.of("OWNER")),
            new Capability("POST", "/api/v1/platform/tenants/11111111-1111-1111-1111-111111111111/subscription/change",
                    Set.of("OWNER", "BILLING")),
            new Capability("GET", "/api/v1/platform/dashboard/billing",
                    Set.of("OWNER", "BILLING", "SUPPORT", "AUDITOR")),
            new Capability("PUT", "/api/v1/platform/settings",
                    Set.of("OWNER")),
            new Capability("POST", "/api/v1/platform/masters/EMPLOYMENT_TYPES/broadcast",
                    Set.of("OWNER")),
            new Capability("POST", "/api/v1/platform/workflow-templates",
                    Set.of("OWNER")),
            new Capability("POST", "/api/v1/platform/notification-templates",
                    Set.of("OWNER")),
            new Capability("POST", "/api/v1/platform/privacy/breach-incidents",
                    Set.of("OWNER", "COMPLIANCE")),
            new Capability("PUT", "/api/v1/platform/privacy/retention",
                    Set.of("OWNER", "COMPLIANCE")),
            new Capability("POST", "/api/v1/platform/privacy/notices",
                    Set.of("OWNER", "COMPLIANCE")),
            new Capability("GET", "/api/v1/platform/audit/events",
                    Set.of("OWNER", "COMPLIANCE", "AUDITOR")),
            new Capability("GET", "/api/v1/platform/health",
                    Set.of("OWNER", "SUPPORT", "AUDITOR")),
            new Capability("GET", "/api/v1/platform/operator-users",
                    Set.of("OWNER")),
            new Capability("GET", "/api/v1/platform/support-requests",
                    Set.of("OWNER", "SUPPORT")),
            new Capability("POST", "/api/v1/platform/announcements",
                    Set.of("OWNER", "SUPPORT")),
            new Capability("GET", "/api/v1/platform/contact-log",
                    Set.of("OWNER", "SUPPORT")),
            new Capability("POST", "/api/v1/platform/support-requests",
                    Set.of("OWNER", "SUPPORT")),
            new Capability("GET", "/api/v1/platform/settings",
                    Set.of("OWNER")),
            new Capability("GET", "/api/v1/platform/health",
                    Set.of("OWNER", "SUPPORT", "AUDITOR")),
            new Capability("GET", "/api/v1/platform/operations",
                    Set.of("OWNER", "SUPPORT", "AUDITOR")),
            new Capability("GET", "/api/v1/platform/dashboard/billing",
                    Set.of("OWNER", "BILLING", "SUPPORT", "AUDITOR")),
            new Capability("GET", "/api/v1/platform/tenants/11111111-1111-1111-1111-111111111111",
                    Set.of("OWNER", "BILLING", "COMPLIANCE", "SUPPORT", "AUDITOR")),
            new Capability("GET", "/api/v1/platform/tenants/11111111-1111-1111-1111-111111111111/usage",
                    Set.of("OWNER", "BILLING", "COMPLIANCE", "SUPPORT", "AUDITOR")),
            new Capability("GET", "/api/v1/platform/tenants/11111111-1111-1111-1111-111111111111/subscription/history",
                    Set.of("OWNER", "BILLING", "COMPLIANCE", "SUPPORT", "AUDITOR")),
            new Capability("POST", "/api/v1/platform/subscription-plans",
                    Set.of("OWNER", "BILLING")),
            new Capability("POST", "/api/v1/platform/features",
                    Set.of("OWNER", "BILLING")),
            new Capability("GET", "/api/v1/platform/privacy/notices",
                    Set.of("OWNER", "COMPLIANCE")),
            new Capability("GET", "/api/v1/platform/privacy/retention",
                    Set.of("OWNER", "COMPLIANCE")),
            new Capability("GET", "/api/v1/platform/privacy/breach-incidents",
                    Set.of("OWNER", "COMPLIANCE", "AUDITOR")),
            new Capability("GET", "/api/v1/platform/audit/events/export",
                    Set.of("OWNER", "COMPLIANCE", "AUDITOR")),
            new Capability("GET", "/api/v1/platform/billing/payments",
                    Set.of("OWNER", "BILLING", "AUDITOR")),
            new Capability("POST", "/api/v1/platform/billing/offline-payments",
                    Set.of("OWNER", "BILLING")),
            new Capability("POST", "/api/v1/platform/billing/refunds",
                    Set.of("OWNER", "BILLING")),
            new Capability("GET", "/api/v1/platform/billing/gst-register",
                    Set.of("OWNER", "BILLING", "AUDITOR")),
            new Capability("GET", "/api/v1/platform/compliance/reviews/status",
                    Set.of("OWNER", "COMPLIANCE", "AUDITOR")),
            new Capability("POST", "/api/v1/platform/compliance/reviews",
                    Set.of("OWNER")));

    @Test
    void everyRoleByCapabilityCellMatchesTheReportMatrix() {
        int cells = 0;
        for (Capability capability : CAPABILITIES) {
            for (String role : PlatformRoles.ALL) {
                cells++;
                assertThat(PlatformRoles.allows(role, capability.method(), capability.path()))
                        .as("%s %s for %s", capability.method(), capability.path(), role)
                        .isEqualTo(capability.allowed().contains(role));
            }
        }
        assertThat(cells).isEqualTo(CAPABILITIES.size() * 5);
    }

    @Test
    void destructiveActionsRequireStepUpAndReadsDoNot() {
        assertThat(PlatformRoles.stepUpRequired(
                "PATCH", "/api/v1/platform/tenants/x/status")).isTrue();
        assertThat(PlatformRoles.stepUpRequired(
                "POST", "/api/v1/platform/tenants/x/offboard")).isTrue();
        assertThat(PlatformRoles.stepUpRequired(
                "POST", "/api/v1/platform/tenants/x/offboarding/archive")).isTrue();
        assertThat(PlatformRoles.stepUpRequired(
                "POST", "/api/v1/platform/tenants/x/offboarding/purge")).isTrue();
        assertThat(PlatformRoles.stepUpRequired(
                "POST", "/api/v1/platform/tenants/x/subscription")).isTrue();
        assertThat(PlatformRoles.stepUpRequired(
                "POST", "/api/v1/platform/tenants/x/subscription/change")).isTrue();
        assertThat(PlatformRoles.stepUpRequired(
                "POST", "/api/v1/platform/masters/GENDERS/deactivate")).isTrue();
        assertThat(PlatformRoles.stepUpRequired(
                "POST", "/api/v1/platform/operator-users")).isTrue();
        assertThat(PlatformRoles.stepUpRequired(
                "GET", "/api/v1/platform/tenants")).isFalse();
        assertThat(PlatformRoles.stepUpRequired(
                "GET", "/api/v1/platform/tenants/x/export")).isFalse();
        assertThat(PlatformRoles.stepUpRequired(
                "POST", "/api/v1/platform/billing/refunds")).isTrue();
        assertThat(PlatformRoles.stepUpRequired(
                "POST", "/api/v1/platform/compliance/reviews")).isTrue();
        assertThat(PlatformRoles.stepUpRequired(
                "GET", "/api/v1/platform/billing/payments")).isFalse();
    }

    @Test
    void grantedRolesMapCapabilityRoleAndOwnerHasAdminRole() {
        Map<String, String> expected = Map.of(
                "OWNER", "OWNER",
                "BILLING", "BILLING",
                "COMPLIANCE", "COMPLIANCE",
                "SUPPORT", "SUPPORT",
                "AUDITOR", "AUDITOR");
        expected.forEach((role, capability) -> {
            List<String> granted = PlatformRoles.grantedRoles(role);
            assertThat(PlatformRoles.capabilityRole(granted)).isEqualTo(capability);
            assertThat(PlatformRoles.isPendingMfaOnly(granted)).isFalse();
        });
        assertThat(PlatformRoles.grantedRoles("OWNER"))
                .contains("PLATFORM_ADMIN", "PLATFORM_OWNER");
        assertThat(PlatformRoles.isPendingMfaOnly(
                List.of(PlatformRoles.ROLE_MFA_PENDING))).isTrue();
        assertThat(PlatformRoles.capabilityRole(
                List.of(PlatformRoles.ROLE_MFA_PENDING))).isNull();
    }
}
