package com.polar.hrms.billing;

import com.polar.hrms.audit.Phase9ITSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Stage 1 revenue leak regressions:
 * G-02 proration/zero-value upgrade, G-03 unpaid downgrade period,
 * G-07 manual/comp assignment without reason, G-08 paid-seat limits,
 * G-09 offline proration and duplicate bank reference.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class BillingRevenueLeakIT extends Phase9ITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String ownerToken;

    @BeforeEach
    void configureTaxFreeDemo() {
        ownerToken = platformAdminToken();
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("billing.gst_rate_percent", 18);
        values.put("billing.sac_code", "998314");
        values.put("billing.supplier_state", "Karnataka");
        values.put("billing.supplier_gstin", "");
        values.put("billing.invoice_prefix", "INV");
        values.put("billing.settings_confirmed", false);
        values.put("billing.mode", "DEMO");
        values.put("billing.live_enabled", false);
        ResponseEntity<JsonNode> response = platformExchange(HttpMethod.PUT,
                "/api/v1/platform/settings", Map.of("values", values), ownerToken);
        assertThat(response.getStatusCode()).as("reset billing settings")
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void g02AnnualToHigherMonthlyIsScheduledNotZeroAndAnnualUpgradeTotalsPositive() {
        Session tenant = registerAndLogin("g02-upgrade");
        saveProfile(tenant);
        JsonNode annualQuote = quote(tenant, "STARTER", "ANNUAL");
        long annualTotal = annualQuote.get("totalPaise").asLong();
        assertThat(annualTotal).isEqualTo(1_499_000);
        recordOffline(tenant.tenantId(), "STARTER", "ANNUAL", "G02-ANNUAL-" + suffix(), annualTotal, 0);

        // Different billing cycle: applies at period end with no charge now.
        ResponseEntity<JsonNode> scheduled = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", "PROFESSIONAL", "billingCycle", "MONTHLY"),
                tenant.token());
        assertThat(scheduled.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(scheduled.getBody().get("orderKind").asString()).isEqualTo("CYCLE_CHANGE");
        assertThat(scheduled.getBody().get("downgradeScheduled").asBoolean()).isTrue();
        assertThat(scheduled.getBody().get("orderStatus").asString()).isEqualTo("SCHEDULED");
        assertThat(scheduled.getBody().get("totalPaise").asLong()).isZero();
        assertThat(countInvoices(tenant.tenantId())).isEqualTo(1);

        // Same cycle annual upgrade: immediate and never zero for a paid plan.
        JsonNode upgradeQuote = quote(tenant, "PROFESSIONAL", "ANNUAL");
        assertThat(upgradeQuote.get("orderKind").asString()).isEqualTo("UPGRADE");
        long base = upgradeQuote.get("baseAmountPaise").asLong();
        long credit = upgradeQuote.get("prorationCreditPaise").asLong();
        assertThat(base).isGreaterThan(0);
        assertThat(credit).isGreaterThan(0).isLessThan(base);
        assertThat(upgradeQuote.get("taxablePaise").asLong()).isEqualTo(base - credit);
        assertThat(upgradeQuote.get("totalPaise").asLong()).isPositive();
    }

    @Test
    void g03ScheduledDowngradeNeverCreatesFreeActivePeriodAndOverLimitIsBlocked() {
        Session tenant = registerAndLogin("g03-downgrade");
        saveProfile(tenant);
        ResponseEntity<JsonNode> branch = exchange(HttpMethod.POST, "/api/v1/org/branches",
                Map.of("branchCode", "BR" + suffix().substring(0, 4),
                        "branchName", "Main Branch"), tenant.token());
        assertThat(branch.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        JsonNode proQuote = quote(tenant, "PROFESSIONAL", "MONTHLY");
        recordOffline(tenant.tenantId(), "PROFESSIONAL", "MONTHLY", "G03-PRO-" + suffix(),
                proQuote.get("totalPaise").asLong(), 0);

        String lowCode = "LOWB_" + suffix();
        createPlan(lowCode, Map.of("MAX_EMPLOYEES", 50L, "MAX_BRANCHES", 0L));
        ResponseEntity<JsonNode> blockedQuote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", lowCode, "billingCycle", "MONTHLY"), tenant.token());
        assertThat(blockedQuote.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(blockedQuote.getBody().get("code").asString())
                .isEqualTo("PLAN_DOWNGRADE_BLOCKED");

        ResponseEntity<JsonNode> schedule = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), tenant.token());
        assertThat(schedule.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(schedule.getBody().get("orderStatus").asString()).isEqualTo("SCHEDULED");

        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        owner().update("""
                UPDATE polar_tenant.tenant_subscriptions
                   SET current_period_start = ?, current_period_end = ?,
                       past_due_recorded = FALSE, updated_at = CURRENT_TIMESTAMP
                 WHERE tenant_id = ? AND is_deleted = FALSE
                """, java.sql.Date.valueOf(today.minusMonths(1)),
                java.sql.Date.valueOf(today.minusDays(1)), tenant.tenantId());
        ResponseEntity<JsonNode> afterEnd = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(afterEnd.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(afterEnd.getBody().get("status").asString()).isEqualTo("PAST_DUE");
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_billing.billing_payments WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_billing.billing_invoices WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(1);

        // Only a paid renewal for the target plan starts the new period.
        JsonNode renewQuote = quote(tenant, "STARTER", "MONTHLY");
        assertThat(renewQuote.get("orderKind").asString()).isEqualTo("RENEWAL");
        recordOffline(tenant.tenantId(), "STARTER", "MONTHLY", "G03-RENEW-" + suffix(),
                renewQuote.get("totalPaise").asLong(), 0);
        ResponseEntity<JsonNode> status = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(status.getBody().get("status").asString()).isEqualTo("ACTIVE");
        assertThat(status.getBody().get("planCode").asString()).isEqualTo("STARTER");
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_billing.billing_payments WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(2);
    }

    @Test
    void g07ManualCompRequiresReasonAndWritesZeroValueOrderAndMemoJournal() {
        Session tenant = registerAndLogin("g07-comp");
        String endDate = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(30).toString();

        ResponseEntity<JsonNode> noReason = platformExchange(HttpMethod.POST,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription/change",
                Map.of("planCode", "STARTER", "endDate", endDate), ownerToken);
        assertThat(noReason.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(noReason.getBody().get("code").asString()).isEqualTo("COMP_REASON_REQUIRED");

        ResponseEntity<JsonNode> granted = platformExchange(HttpMethod.POST,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription/change",
                Map.of("planCode", "STARTER", "reason", "Board approved pilot",
                        "endDate", endDate), ownerToken);
        assertThat(granted.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(granted.getBody().get("planCode").asString()).isEqualTo("STARTER");
        assertThat(granted.getBody().get("status").asString()).isEqualTo("ACTIVE");
        assertThat(owner().queryForObject("""
                SELECT subscription_price_paise FROM polar_tenant.tenant_subscriptions
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, Long.class, tenant.tenantId())).isZero();

        Map<String, Object> order = owner().queryForMap("""
                SELECT order_kind, order_status, total_paise, list_price_paise,
                       comp_reason, comp_end_date
                FROM polar_billing.billing_orders
                WHERE tenant_id = ? AND order_kind = 'COMP'
                """, tenant.tenantId());
        assertThat(order.get("order_status")).isEqualTo("PAID");
        assertThat(((Number) order.get("total_paise")).longValue()).isZero();
        assertThat(((Number) order.get("list_price_paise")).longValue()).isZero();
        assertThat(order.get("comp_reason")).isEqualTo("Board approved pilot");
        assertThat(order.get("comp_end_date").toString()).isEqualTo(endDate);
        assertThat(countInvoices(tenant.tenantId())).isZero();
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journals
                WHERE tenant_id = ? AND source_type = 'COMP' AND memo LIKE '%Board approved pilot%'
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'BILLING_COMP_GRANTED'
                """, Long.class, tenant.tenantId())).isEqualTo(1);
    }

    @Test
    void g08SeatLimitCountsOnlyActiveHeadcountAndBlocksReactivation() {
        Session tenant = registerAndLogin("g08-seats");
        String planCode = "SEAT2_" + suffix();
        createPlan(planCode, Map.of("MAX_EMPLOYEES", 2L, "MAX_BRANCHES", 10L));
        String endDate = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(30).toString();
        ResponseEntity<JsonNode> granted = platformExchange(HttpMethod.POST,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription/change",
                Map.of("planCode", planCode, "reason", "Seat limit test",
                        "endDate", endDate), ownerToken);
        assertThat(granted.getStatusCode()).isEqualTo(HttpStatus.OK);

        String firstId = createEmployee(tenant,
                "g08-first-" + tenant.slug() + "@example.com", "First", "Seat");
        ResponseEntity<JsonNode> overLimit = createEmployeeResponse(tenant,
                "g08-second-" + tenant.slug() + "@example.com");
        assertThat(overLimit.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(overLimit.getBody().get("code").asString()).isEqualTo("PLAN_LIMIT_REACHED");

        assertThat(exchange(HttpMethod.PATCH, "/api/v1/employees/" + firstId + "/status",
                Map.of("employmentStatus", "TERMINATED"), tenant.token()).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        String secondId = createEmployee(tenant,
                "g08-second-" + tenant.slug() + "@example.com", "Second", "Seat");

        ResponseEntity<JsonNode> rehireTerminated = exchange(HttpMethod.POST,
                "/api/v1/employees/" + firstId + "/lifecycle-events",
                Map.of("eventType", "REHIRE",
                        "effectiveDate", LocalDate.now().toString(),
                        "newValues", Map.of()), tenant.token());
        assertThat(rehireTerminated.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(rehireTerminated.getBody().get("code").asString())
                .isEqualTo("PLAN_LIMIT_REACHED");

        assertThat(exchange(HttpMethod.PATCH, "/api/v1/employees/" + secondId + "/status",
                Map.of("employmentStatus", "INACTIVE"), tenant.token()).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        createEmployee(tenant, "g08-third-" + tenant.slug() + "@example.com", "Third", "Seat");
        ResponseEntity<JsonNode> reactivateInactive = exchange(HttpMethod.PATCH,
                "/api/v1/employees/" + secondId + "/status",
                Map.of("employmentStatus", "ACTIVE"), tenant.token());
        assertThat(reactivateInactive.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(reactivateInactive.getBody().get("code").asString())
                .isEqualTo("PLAN_LIMIT_REACHED");
    }

    @Test
    void g09OfflinePaymentProratesUpgradeAndRejectsDuplicateReference() {
        Session tenant = registerAndLogin("g09-offline");
        saveProfile(tenant);
        JsonNode starterQuote = quote(tenant, "STARTER", "MONTHLY");
        long starterTotal = starterQuote.get("totalPaise").asLong();
        String reference = "G09-REF-" + suffix();
        ResponseEntity<JsonNode> first = recordOfflineResponse(tenant.tenantId(), "STARTER",
                "MONTHLY", reference, starterTotal, 0);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> duplicate = recordOfflineResponse(tenant.tenantId(), "STARTER",
                "MONTHLY", reference, starterTotal, 0);
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asString()).isEqualTo("DUPLICATE_REFERENCE");
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_billing.billing_payments WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(1);

        JsonNode upgradeQuote = quote(tenant, "PROFESSIONAL", "MONTHLY");
        assertThat(upgradeQuote.get("orderKind").asString()).isEqualTo("UPGRADE");
        long credit = upgradeQuote.get("prorationCreditPaise").asLong();
        long total = upgradeQuote.get("totalPaise").asLong();
        assertThat(credit).isGreaterThan(0);
        assertThat(total).isPositive().isLessThan(399_900);
        ResponseEntity<JsonNode> upgrade = recordOfflineResponse(tenant.tenantId(),
                "PROFESSIONAL", "MONTHLY", "G09-REF-" + suffix(), total, 0);
        assertThat(upgrade.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode invoice = upgrade.getBody().get("invoice");
        assertThat(invoice.get("prorationCreditPaise").asLong()).isEqualTo(credit);
        assertThat(invoice.get("totalPaise").asLong()).isEqualTo(total);
        assertThat(upgrade.getBody().get("planCode").asString()).isEqualTo("PROFESSIONAL");
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private String suffix() {
        return UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    private void saveProfile(Session tenant) {
        Map<String, Object> body = new HashMap<>();
        body.put("legalName", "Tenant Legal " + tenant.slug());
        body.put("address", "42 Tenant Road, Bengaluru");
        body.put("state", "Karnataka");
        ResponseEntity<JsonNode> response = exchange(HttpMethod.PUT,
                "/api/v1/tenant/billing/profile", body, tenant.token());
        assertThat(response.getStatusCode()).as("save billing profile").isEqualTo(HttpStatus.OK);
    }

    private JsonNode quote(Session tenant, String planCode, String cycle) {
        ResponseEntity<JsonNode> response = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", planCode, "billingCycle", cycle), tenant.token());
        assertThat(response.getStatusCode()).as("quote " + planCode + " " + cycle)
                .isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private ResponseEntity<JsonNode> recordOfflineResponse(UUID tenantId, String planCode,
                                                            String cycle, String reference,
                                                            long amountPaise, long tdsPaise) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("planCode", planCode);
        body.put("billingCycle", cycle);
        body.put("reference", reference);
        body.put("paidOn", LocalDate.now(ZoneId.of("Asia/Kolkata")).toString());
        body.put("amountPaise", amountPaise);
        body.put("tdsPaise", tdsPaise);
        return platformExchange(HttpMethod.POST, "/api/v1/platform/billing/offline-payments",
                body, ownerToken);
    }

    private JsonNode recordOffline(UUID tenantId, String planCode, String cycle,
                                   String reference, long amountPaise, long tdsPaise) {
        ResponseEntity<JsonNode> response = recordOfflineResponse(tenantId, planCode, cycle,
                reference, amountPaise, tdsPaise);
        assertThat(response.getStatusCode()).as("record offline payment")
                .isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    private ResponseEntity<JsonNode> createEmployeeResponse(Session tenant, String email) {
        Map<String, Object> body = new HashMap<>();
        body.put("firstName", "Over");
        body.put("lastName", "Limit");
        body.put("officialEmail", email);
        body.put("dateOfJoining", LocalDate.now().minusDays(30).toString());
        body.put("contactNumber", "+91 90000 00000");
        return exchange(HttpMethod.POST, "/api/v1/employees", body, tenant.token());
    }

    private JdbcTemplate owner() {
        return ownerJdbcTemplate(POSTGRES);
    }

    private long countInvoices(UUID tenantId) {
        return owner().queryForObject("""
                SELECT count(*) FROM polar_billing.billing_invoices WHERE tenant_id = ?
                """, Long.class, tenantId);
    }

    private void createPlan(String code, Map<String, Long> limits) {
        ResponseEntity<JsonNode> created = platformExchange(HttpMethod.POST,
                "/api/v1/platform/subscription-plans",
                Map.of("code", code, "name", "Plan " + code, "monthlyPrice", 1,
                        "annualPrice", 10, "currencyCode", "INR", "trialDays", 14,
                        "publicPlan", true, "sortOrder", 950, "active", true,
                        "featureLimits", limits), ownerToken);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }
}
