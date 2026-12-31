package com.polar.hrms.privacy;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Re-verification of privacy coverage: every table created by a migration must
 * be classified as personal data or not, and every personal-data table must
 * declare its coverage decision for export, erasure, retention and tenant
 * offboarding. A coverage claim of YES/RETAINED must be backed by the table
 * name in the matching service source. A new migration table fails this test
 * until it is classified.
 */
class PersonalDataClassificationTest {

    private static final Pattern CREATE_TABLE = Pattern.compile(
            "(?i)CREATE\\s+TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?([a-z_]+\\.[a-z_]+)");

    private static final List<String> PERSONAL = List.of(
            "polar_att.att_attendance_history",
            "polar_att.att_missing_punches",
            "polar_att.att_optional_holiday_selections",
            "polar_att.att_overtime_entries",
            "polar_att.att_records",
            "polar_att.att_regularization_requests",
            "polar_audit.audit_events",
            "polar_auth.auth_email_verifications",
            "polar_auth.auth_login_attempts",
            "polar_auth.auth_mfa_credentials",
            "polar_auth.auth_mfa_recovery_codes",
            "polar_auth.auth_password_resets",
            "polar_auth.auth_refresh_tokens",
            "polar_emp.emp_employee_addresses",
            "polar_emp.emp_employee_bank_accounts",
            "polar_emp.emp_employee_change_requests",
            "polar_emp.emp_employee_contacts",
            "polar_emp.emp_employee_custom_values",
            "polar_emp.emp_employee_documents",
            "polar_emp.emp_employee_education",
            "polar_emp.emp_employee_family",
            "polar_emp.emp_employee_history",
            "polar_emp.emp_employee_letters",
            "polar_emp.emp_employee_lifecycle_events",
            "polar_emp.emp_employee_statutory_ids",
            "polar_emp.emp_employees",
            "polar_emp.emp_exit_clearance_items",
            "polar_emp.emp_exit_process",
            "polar_emp.emp_import_jobs",
            "polar_emp.emp_import_row_errors",
            "polar_emp.emp_onboarding_tasks",
            "polar_lev.lev_approval_delegations",
            "polar_lev.lev_leave_approvals",
            "polar_lev.lev_leave_balances",
            "polar_lev.lev_leave_encashment_requests",
            "polar_lev.lev_leave_ledger",
            "polar_lev.lev_leave_requests",
            "polar_notif.notif_notifications",
            "polar_notif.notif_outbox",
            "polar_notif.notif_preferences",
            "polar_org.org_organization_profiles",
            "polar_org.org_team_members",
            "polar_priv.priv_breach_incidents",
            "polar_priv.priv_consent_records",
            "polar_priv.priv_data_exports",
            "polar_priv.priv_erasure_decisions",
            "polar_priv.priv_erasure_requests",
            "polar_sys.platform_support_request_notes",
            "polar_sys.platform_support_requests",
            "polar_sys.platform_tenant_contact_log",
            "polar_shift.shift_assignments",
            "polar_shift.shift_rotation_assignments",
            "polar_shift.shift_swap_consent_history",
            "polar_shift.shift_swap_requests",
            "polar_sys.sys_files",
            "polar_sys.sys_platform_refresh_tokens",
            "polar_sys.sys_platform_users",
            "polar_sys.sys_report_schedules",
            "polar_tenant.tenant_tenants",
            "polar_tenant.tenant_users");

    private static final List<String> NON_PERSONAL = List.of(
            "polar_att.att_holidays",
            "polar_att.att_overtime_policies",
            "polar_att.att_period_locks",
            "polar_att.att_policies",
            "polar_emp.emp_letter_templates",
            "polar_emp.emp_onboarding_template_items",
            "polar_emp.emp_tenant_data_keys",
            "polar_iam.iam_permissions",
            "polar_iam.iam_role_permissions",
            "polar_iam.iam_roles",
            "polar_iam.iam_user_role_assignments",
            "polar_lev.lev_leave_approval_stages",
            "polar_lev.lev_leave_approval_workflows",
            "polar_lev.lev_leave_encashment_policies",
            "polar_lev.lev_leave_policies",
            "polar_lev.lev_leave_types",
            "polar_lev.lev_maternity_paternity_policies",
            "polar_org.org_branches",
            "polar_org.org_cost_centers",
            "polar_org.org_custom_field_definitions",
            "polar_org.org_departments",
            "polar_org.org_designations",
            "polar_org.org_divisions",
            "polar_org.org_employee_categories",
            "polar_billing.billing_autopay_debits",
            "polar_billing.billing_mandates",
            "polar_billing.billing_credit_notes",
            "polar_billing.billing_invoices",
            "polar_billing.billing_orders",
            "polar_billing.billing_payments",
            "polar_billing.billing_invoice_pdfs",
            "polar_billing.billing_payment_attempts",
            "polar_billing.billing_profiles",
            "polar_billing.billing_settlement_items",
            "polar_billing.billing_settlements",
            "polar_billing.billing_write_offs",
            "polar_gl.gl_accounts",
            "polar_gl.gl_journal_lines",
            "polar_gl.gl_journals",
            "polar_gl.gl_period_closes",
            "polar_sys.billing_alerts",
            "polar_sys.billing_document_sequences",
            "polar_sys.billing_events",
            "polar_sys.billing_webhook_events",
            "polar_sys.compliance_review_signoffs",
            "polar_org.org_employment_types",
            "polar_org.org_establishment_types",
            "polar_org.org_job_grades",
            "polar_org.org_positions",
            "polar_org.org_teams",
            "polar_org.org_work_locations",
            "polar_priv.priv_breach_incident_affected_tenants",
            "polar_priv.priv_privacy_notices",
            "polar_priv.priv_retention_policies",
            "polar_shift.shift_rotation_patterns",
            "polar_shift.shift_shifts",
            "polar_shift.shift_working_days",
            "polar_sys.sys_app_settings",
            "polar_sys.sys_attendance_statuses",
            "polar_sys.sys_cities",
            "polar_sys.sys_code_sets",
            "polar_sys.sys_codes",
            "polar_sys.sys_countries",
            "polar_sys.sys_currencies",
            "polar_sys.sys_date_formats",
            "polar_sys.sys_document_categories",
            "polar_sys.sys_employment_types",
            "polar_sys.sys_features",
            "polar_sys.sys_genders",
            "polar_sys.sys_gst_states",
            "polar_sys.sys_job_runs",
            "polar_sys.sys_languages",
            "polar_sys.sys_leave_categories",
            "polar_sys.sys_marital_statuses",
            "polar_sys.sys_notification_channels",
            "polar_sys.sys_notification_templates",
            "polar_sys.sys_number_formats",
            "polar_sys.sys_plan_features",
            "polar_sys.sys_plan_price_versions",
            "polar_sys.sys_punch_types",
            "polar_sys.sys_states",
            "polar_sys.sys_subscription_plans",
            "polar_sys.sys_timezones",
            "polar_sys.sys_workflow_steps",
            "polar_sys.sys_workflow_templates",
            "polar_sys.platform_announcement_deliveries",
            "polar_sys.platform_announcements",
            "polar_sys.tenant_notification_templates",
            "polar_tenant.tenant_feature_usage",
            "polar_tenant.tenant_offboarding_requests",
            "polar_tenant.tenant_status_history",
            "polar_tenant.tenant_subscription_history",
            "polar_tenant.tenant_subscriptions",
            "polar_tenant.tenant_subscription_requests");

    /**
     * Personal-data coverage decisions: table -> export, erasure, retention,
     * offboarding. Values: YES (implemented), RETAINED (kept under a documented
     * exception), NO (not handled by that mechanism).
     */
    private static final Map<String, String> COVERAGE = coverage();

    private static Map<String, String> coverage() {
        Map<String, String> map = new LinkedHashMap<>();
        add(map, "polar_att.att_attendance_history", "NO", "NO", "NO", "NO");
        add(map, "polar_att.att_missing_punches", "NO", "NO", "NO", "NO");
        add(map, "polar_att.att_optional_holiday_selections", "YES", "YES", "YES", "NO");
        add(map, "polar_att.att_overtime_entries", "NO", "NO", "NO", "NO");
        add(map, "polar_att.att_records", "YES", "YES", "YES", "YES");
        add(map, "polar_att.att_regularization_requests", "NO", "NO", "NO", "NO");
        add(map, "polar_audit.audit_events", "YES", "RETAINED", "NO", "NO");
        add(map, "polar_auth.auth_email_verifications", "NO", "NO", "NO", "NO");
        add(map, "polar_auth.auth_login_attempts", "NO", "NO", "NO", "NO");
        add(map, "polar_auth.auth_mfa_credentials", "NO", "NO", "NO", "NO");
        add(map, "polar_auth.auth_mfa_recovery_codes", "NO", "NO", "NO", "NO");
        add(map, "polar_auth.auth_password_resets", "NO", "NO", "NO", "NO");
        add(map, "polar_auth.auth_refresh_tokens", "YES", "YES", "NO", "NO");
        add(map, "polar_emp.emp_employee_addresses", "YES", "YES", "NO", "NO");
        add(map, "polar_emp.emp_employee_bank_accounts", "YES", "RETAINED", "NO", "NO");
        add(map, "polar_emp.emp_employee_change_requests", "YES", "YES", "NO", "NO");
        add(map, "polar_emp.emp_employee_contacts", "YES", "YES", "NO", "NO");
        add(map, "polar_emp.emp_employee_custom_values", "YES", "YES", "NO", "NO");
        add(map, "polar_emp.emp_employee_documents", "YES", "YES", "YES", "YES");
        add(map, "polar_emp.emp_employee_education", "YES", "YES", "NO", "NO");
        add(map, "polar_emp.emp_employee_family", "YES", "YES", "NO", "NO");
        add(map, "polar_emp.emp_employee_history", "NO", "NO", "NO", "NO");
        add(map, "polar_emp.emp_employee_letters", "YES", "YES", "NO", "NO");
        add(map, "polar_emp.emp_employee_lifecycle_events", "NO", "NO", "NO", "NO");
        add(map, "polar_emp.emp_employee_statutory_ids", "YES", "RETAINED", "NO", "NO");
        add(map, "polar_emp.emp_employees", "YES", "YES", "YES", "YES");
        add(map, "polar_emp.emp_exit_clearance_items", "NO", "NO", "NO", "NO");
        add(map, "polar_emp.emp_exit_process", "NO", "NO", "NO", "NO");
        add(map, "polar_emp.emp_import_jobs", "NO", "NO", "NO", "NO");
        add(map, "polar_emp.emp_import_row_errors", "NO", "NO", "NO", "NO");
        add(map, "polar_emp.emp_onboarding_tasks", "YES", "YES", "NO", "NO");
        add(map, "polar_lev.lev_approval_delegations", "NO", "NO", "NO", "NO");
        add(map, "polar_lev.lev_leave_approvals", "NO", "NO", "NO", "NO");
        add(map, "polar_lev.lev_leave_balances", "NO", "NO", "NO", "NO");
        add(map, "polar_lev.lev_leave_encashment_requests", "NO", "NO", "NO", "NO");
        add(map, "polar_lev.lev_leave_ledger", "YES", "YES", "NO", "NO");
        add(map, "polar_lev.lev_leave_requests", "YES", "YES", "YES", "YES");
        add(map, "polar_notif.notif_notifications", "NO", "NO", "YES", "NO");
        add(map, "polar_notif.notif_outbox", "NO", "NO", "NO", "NO");
        add(map, "polar_notif.notif_preferences", "YES", "YES", "NO", "NO");
        add(map, "polar_org.org_organization_profiles", "NO", "NO", "NO", "YES");
        add(map, "polar_org.org_team_members", "NO", "NO", "NO", "NO");
        add(map, "polar_priv.priv_breach_incidents", "NO", "NO", "NO", "NO");
        add(map, "polar_priv.priv_consent_records", "YES", "RETAINED", "NO", "NO");
        add(map, "polar_priv.priv_data_exports", "NO", "YES", "YES", "NO");
        add(map, "polar_priv.priv_erasure_decisions", "NO", "NO", "NO", "NO");
        add(map, "polar_priv.priv_erasure_requests", "NO", "NO", "NO", "NO");
        add(map, "polar_sys.platform_support_request_notes", "NO", "NO", "NO", "NO");
        add(map, "polar_sys.platform_support_requests", "NO", "NO", "NO", "NO");
        add(map, "polar_sys.platform_tenant_contact_log", "NO", "NO", "NO", "NO");
        add(map, "polar_shift.shift_assignments", "YES", "YES", "NO", "NO");
        add(map, "polar_shift.shift_rotation_assignments", "NO", "NO", "NO", "NO");
        add(map, "polar_shift.shift_swap_consent_history", "NO", "NO", "NO", "NO");
        add(map, "polar_shift.shift_swap_requests", "NO", "NO", "NO", "NO");
        add(map, "polar_sys.sys_files", "YES", "YES", "YES", "YES");
        add(map, "polar_sys.sys_platform_refresh_tokens", "NO", "NO", "NO", "NO");
        add(map, "polar_sys.sys_platform_users", "NO", "NO", "NO", "NO");
        add(map, "polar_sys.sys_report_schedules", "YES", "YES", "NO", "YES");
        add(map, "polar_tenant.tenant_tenants", "NO", "NO", "NO", "NO");
        add(map, "polar_tenant.tenant_users", "NO", "NO", "NO", "NO");
        return map;
    }

    private static void add(Map<String, String> map, String table,
                            String export, String erasure, String retention,
                            String offboarding) {
        map.put(table, String.join("|", export, erasure, retention, offboarding));
    }

    @Test
    void everyMigrationTableIsClassifiedAsPersonalOrNot() throws IOException {
        Set<String> tables = migrationTables();
        Set<String> classified = new LinkedHashSet<>(PERSONAL);
        classified.addAll(NON_PERSONAL);

        List<String> unclassified = tables.stream()
                .filter(table -> !classified.contains(table))
                .sorted()
                .toList();
        assertThat(unclassified)
                .as("new tables must be classified as personal data or not in "
                        + "PersonalDataClassificationTest")
                .isEmpty();

        List<String> stale = classified.stream()
                .filter(table -> !tables.contains(table))
                .sorted()
                .toList();
        assertThat(stale).as("classified tables absent from migrations").isEmpty();

        assertThat(PERSONAL).doesNotContainAnyElementsOf(NON_PERSONAL);
    }

    @Test
    void everyPersonalDataTableHasExplicitCoverageBackedByCode() throws IOException {
        Set<String> missing = new LinkedHashSet<>(PERSONAL);
        missing.removeAll(COVERAGE.keySet());
        assertThat(missing).as("personal tables without a coverage decision").isEmpty();
        assertThat(COVERAGE.keySet())
                .as("coverage decisions must refer to personal tables")
                .containsExactlyInAnyOrderElementsOf(PERSONAL);

        Path root = repoRoot();
        String exportSource = read(root.resolve(
                "backend/src/main/java/com/polar/hrms/privacy/service/PersonalDataExportService.java"));
        String erasureSource = read(root.resolve(
                "backend/src/main/java/com/polar/hrms/privacy/service/PersonalDataErasureService.java"));
        String retentionSource = read(root.resolve(
                "backend/src/main/java/com/polar/hrms/privacy/service/DataRetentionService.java"));
        String offboardingSource = read(root.resolve(
                "backend/src/main/java/com/polar/hrms/platform/service/PlatformOffboardingService.java"));

        List<String> failures = new ArrayList<>();
        for (Map.Entry<String, String> entry : COVERAGE.entrySet()) {
            String table = entry.getKey();
            String[] flags = entry.getValue().split("\\|");
            check(failures, table, "export", flags[0], exportSource);
            check(failures, table, "erasure", flags[1], erasureSource);
            check(failures, table, "retention", flags[2], retentionSource);
            check(failures, table, "offboarding", flags[3], offboardingSource);
        }
        assertThat(failures).as("coverage claim not found in service source").isEmpty();
    }

    private static void check(List<String> failures, String table, String channel,
                              String flag, String source) {
        boolean expected = "YES".equals(flag) || "RETAINED".equals(flag);
        if (!Set.of("YES", "NO", "RETAINED").contains(flag)) {
            failures.add(table + " " + channel + " has invalid flag " + flag);
            return;
        }
        boolean referenced = source.contains(table);
        if (expected && !referenced) {
            failures.add(table + " claims " + channel + "=" + flag
                    + " but the table is not referenced by that service");
        }
    }

    private static Set<String> migrationTables() throws IOException {
        Path dir = repoRoot().resolve("backend/src/main/resources/db/migration");
        Set<String> tables = new java.util.TreeSet<>();
        try (var paths = Files.list(dir)) {
            for (Path path : paths.toList()) {
                if (!path.getFileName().toString().endsWith(".sql")) {
                    continue;
                }
                Matcher matcher = CREATE_TABLE.matcher(
                        Files.readString(path, StandardCharsets.UTF_8));
                while (matcher.find()) {
                    tables.add(matcher.group(1).toLowerCase());
                }
            }
        }
        return tables;
    }

    private static Path repoRoot() {
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            if (Files.isDirectory(current.resolve("backend/src/main/resources/db/migration"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Cannot locate repository root");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
