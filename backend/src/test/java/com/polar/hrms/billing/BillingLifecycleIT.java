package com.polar.hrms.billing;

import com.polar.hrms.audit.Phase9ITSupport;
import com.polar.hrms.scheduler.service.SubscriptionTrialReminderJob;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Stage 5 lifecycle coverage (G-10, G-12, G-13, G-14): failed-payment notice and
 * dunning, cancellation at period end, offboarding billing close, versioned
 * price changes with notice, and cycle change at period end.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class BillingLifecycleIT extends Phase9ITSupport {

    private static final String WEBHOOK_SECRET = "test_razorpay_webhook_secret";

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
        registry.add("app.billing.razorpay-webhook-secret", () -> WEBHOOK_SECRET);
        registry.add("app.billing.simulation-enabled", () -> "true");
        registry.add("app.billing.simulated-secret",
                () -> "test-simulated-secret-0123456789");
    }

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @org.springframework.beans.factory.annotation.Autowired
    private SubscriptionTrialReminderJob reminderJob;

    @org.springframework.beans.factory.annotation.Autowired
    private TenantAwareTransactionCallback tenantTx;

    private String ownerToken;

    @BeforeEach
    void resetSettings() {
        ownerToken = platformAdminToken();
        putSettings(30);
    }

    private void putSettings(int priceNoticeDays) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("billing.gst_rate_percent", 18);
        values.put("billing.sac_code", "998314");
        values.put("billing.supplier_state", "Karnataka");
        values.put("billing.supplier_gstin", "");
        values.put("billing.invoice_prefix", "INV");
        values.put("billing.credit_note_prefix", "CRN");
        values.put("billing.settings_confirmed", false);
        values.put("billing.mode", "DEMO");
        values.put("billing.live_enabled", false);
        values.put("billing.price_notice_days", priceNoticeDays);
        ResponseEntity<JsonNode> response = platformExchange(HttpMethod.PUT,
                "/api/v1/platform/settings", Map.of("values", values), ownerToken);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void failedPaymentNotifiesTenantAndDunningJobSendsStages() {
        Session tenant = registerAndLogin("life-failed");
        saveProfile(tenant);
        ResponseEntity<JsonNode> order = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), tenant.token());
        assertThat(order.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String gatewayOrderId = order.getBody().get("gatewayOrderId").asString();
        long total = order.getBody().get("totalPaise").asLong();

        String failed = "{\"id\":\"evt_life_fail_1\",\"event\":\"payment.failed\","
                + "\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_life_fail\","
                + "\"order_id\":\"" + gatewayOrderId + "\",\"amount\":" + total + "}}}}";
        ResponseEntity<JsonNode> webhook = postWebhook(failed, sign(failed));
        assertThat(webhook.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(webhook.getBody().get("status").asString()).isEqualTo("IGNORED");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_payment_attempts
                WHERE tenant_id = ? AND reason = 'PAYMENT_FAILED_WEBHOOK'
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = 'BILLING_PAYMENT_FAILED'
                """, Long.class, tenant.tenantId())).isGreaterThanOrEqualTo(1);
        ResponseEntity<JsonNode> attempts = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/payment-attempts", null, tenant.token());
        assertThat(attempts.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(attempts.getBody().size()).isEqualTo(1);

        // Activate the tenant, then move it into PAST_DUE and run the dunning job.
        activateOffline(tenant, "STARTER", "MONTHLY");
        owner.update("""
                UPDATE polar_tenant.tenant_subscriptions
                SET current_period_start = ?, current_period_end = ?,
                    past_due_recorded = FALSE, dunning_stage = 0
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, java.sql.Date.valueOf(today().minusDays(31)),
                java.sql.Date.valueOf(today()), tenant.tenantId());
        ResponseEntity<JsonNode> status = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(status.getBody().get("status").asString()).isEqualTo("PAST_DUE");

        runReminderJob(tenant);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'BILLING_DUNNING_SENT'
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = 'BILLING_DUNNING_DAY_1'
                """, Long.class, tenant.tenantId())).isGreaterThanOrEqualTo(1);
        runReminderJob(tenant);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'BILLING_DUNNING_SENT'
                """, Long.class, tenant.tenantId())).isEqualTo(1);

        owner.update("""
                UPDATE polar_tenant.tenant_subscriptions SET current_period_end = ?
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, java.sql.Date.valueOf(today().minusDays(3)), tenant.tenantId());
        runReminderJob(tenant);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = 'BILLING_DUNNING_DAY_3'
                """, Long.class, tenant.tenantId())).isGreaterThanOrEqualTo(1);

        owner.update("""
                UPDATE polar_tenant.tenant_subscriptions SET current_period_end = ?
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, java.sql.Date.valueOf(today().minusDays(7)), tenant.tenantId());
        runReminderJob(tenant);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = 'BILLING_DUNNING_DAY_7'
                """, Long.class, tenant.tenantId())).isGreaterThanOrEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT dunning_stage FROM polar_tenant.tenant_subscriptions
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, Integer.class, tenant.tenantId())).isEqualTo(3);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'BILLING_DUNNING_SENT'
                """, Long.class, tenant.tenantId())).isEqualTo(3);
    }

    @Test
    void tenantCancellationAtPeriodEndAndOffboardingClosesBilling() {
        Session tenant = registerAndLogin("life-cancel");
        saveProfile(tenant);
        activateOffline(tenant, "STARTER", "MONTHLY");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        long paymentsBefore = owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_payments WHERE tenant_id = ?
                """, Long.class, tenant.tenantId());

        ResponseEntity<JsonNode> cancel = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/cancel", Map.of("reason", "No longer needed"),
                tenant.token());
        assertThat(cancel.getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> status = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(status.getBody().get("cancelAtPeriodEnd").asBoolean()).isTrue();
        assertThat(status.getBody().get("cancellationReason").asString())
                .isEqualTo("No longer needed");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'SUBSCRIPTION_CANCELLATION_SCHEDULED'
                """, Long.class, tenant.tenantId())).isEqualTo(1);

        // At period end the subscription becomes CANCELLED; no automatic refund.
        owner.update("""
                UPDATE polar_tenant.tenant_subscriptions
                SET current_period_start = ?, current_period_end = ?
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, java.sql.Date.valueOf(today().minusDays(31)),
                java.sql.Date.valueOf(today().minusDays(1)), tenant.tenantId());
        ResponseEntity<JsonNode> afterEnd = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        // No live subscription remains after the period-end cancellation.
        assertThat(afterEnd.getBody().get("status").asString()).isEqualTo("NONE");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'SUBSCRIPTION_CANCELLED'
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_credit_notes WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isZero();
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_payments WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(paymentsBefore);

        // Offboarding closes billing with the recorded reason when grace ends.
        Session second = registerAndLogin("life-offboard");
        saveProfile(second);
        activateOffline(second, "STARTER", "MONTHLY");
        ResponseEntity<JsonNode> offboard = platformExchange(HttpMethod.POST,
                "/api/v1/platform/tenants/" + second.tenantId() + "/offboard",
                Map.of("reason", "Contract ended", "graceDays", 1), ownerToken);
        assertThat(offboard.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        owner.update("""
                UPDATE polar_tenant.tenant_offboarding_requests
                SET scheduled_archive_at = CURRENT_TIMESTAMP - INTERVAL '1 day'
                WHERE tenant_id = ? AND status = 'SCHEDULED'
                """, second.tenantId());
        triggerJob(second, "OFFBOARDING_GRACE_EXPIRY");
        assertThat(owner.queryForObject("""
                SELECT subscription_status FROM polar_tenant.tenant_subscriptions
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, String.class, second.tenantId())).isEqualTo("CANCELLED");
        assertThat(owner.queryForObject("""
                SELECT cancellation_reason FROM polar_tenant.tenant_subscriptions
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, String.class, second.tenantId())).contains("Offboarding");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'SUBSCRIPTION_CANCELLED'
                """, Long.class, second.tenantId())).isEqualTo(1);
    }

    @Test
    void priceChangeIsVersionedWithNoticeAndOldPriceUntilEffective() {
        Session tenant = registerAndLogin("life-price");
        saveProfile(tenant);
        activateOffline(tenant, "STARTER", "MONTHLY");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Map<String, Object> plan = owner.queryForMap("""
                SELECT plan_id, code, name, description, trial_days, sort_order
                FROM polar_sys.sys_subscription_plans WHERE code = 'STARTER'
                """);
        UUID planId = (UUID) plan.get("plan_id");
        long oldMonthlyPaise = owner.queryForObject("""
                SELECT subscription_price_paise FROM polar_tenant.tenant_subscriptions
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, Long.class, tenant.tenantId());

        putSettings(60);
        Map<String, Object> body = planRequest(plan, 1999, 19990);
        ResponseEntity<JsonNode> updated = platformExchange(HttpMethod.PUT,
                "/api/v1/platform/subscription-plans/" + planId, body, ownerToken);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);

        LocalDate effective = today().plusDays(60);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_sys.sys_plan_price_versions WHERE plan_id = ?
                """, Long.class, planId)).isEqualTo(2);
        assertThat(owner.queryForObject("""
                SELECT monthly_price FROM polar_sys.sys_plan_price_versions
                WHERE plan_id = ? AND effective_from = ?
                """, java.math.BigDecimal.class, planId, java.sql.Date.valueOf(effective)))
                .isEqualByComparingTo("1999.00");
        assertThat(owner.queryForObject("""
                SELECT notice_days FROM polar_sys.sys_plan_price_versions
                WHERE plan_id = ? AND effective_from = ?
                """, Integer.class, planId, java.sql.Date.valueOf(effective))).isEqualTo(60);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = 'BILLING_PRICE_CHANGE_NOTICE'
                """, Long.class, tenant.tenantId())).isGreaterThanOrEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE action = 'BILLING_PRICE_CHANGED'
                """, Long.class)).isGreaterThanOrEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'BILLING_PRICE_CHANGE_NOTICE'
                """, Long.class, tenant.tenantId())).isGreaterThanOrEqualTo(1);

        // The current period keeps the old price: renewal quote uses old price.
        ResponseEntity<JsonNode> oldQuote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), tenant.token());
        assertThat(oldQuote.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(oldQuote.getBody().get("orderKind").asString()).isEqualTo("RENEWAL");
        assertThat(oldQuote.getBody().get("baseAmountPaise").asLong())
                .isEqualTo(oldMonthlyPaise);
        assertThat(owner.queryForObject("""
                SELECT subscription_price_paise FROM polar_tenant.tenant_subscriptions
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, Long.class, tenant.tenantId())).isEqualTo(oldMonthlyPaise);

        // With zero notice the new price is effective today for future quotes.
        putSettings(0);
        Map<String, Object> body2 = planRequest(plan, 2099, 20990);
        ResponseEntity<JsonNode> updated2 = platformExchange(HttpMethod.PUT,
                "/api/v1/platform/subscription-plans/" + planId, body2, ownerToken);
        assertThat(updated2.getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> newQuote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), tenant.token());
        assertThat(newQuote.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(newQuote.getBody().get("baseAmountPaise").asLong()).isEqualTo(209_900);
    }

    @Test
    void cycleChangeIsScheduledAtPeriodEndAndRenewalChargesAnnual() {
        Session tenant = registerAndLogin("life-cycle");
        saveProfile(tenant);
        activateOffline(tenant, "STARTER", "MONTHLY");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);

        ResponseEntity<JsonNode> quote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", "STARTER", "billingCycle", "ANNUAL"), tenant.token());
        assertThat(quote.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(quote.getBody().get("orderKind").asString()).isEqualTo("CYCLE_CHANGE");
        assertThat(quote.getBody().get("downgradeScheduled").asBoolean()).isTrue();
        assertThat(quote.getBody().get("totalPaise").asLong()).isZero();
        LocalDate periodEnd = LocalDate.parse(quote.getBody().get("effectiveDate").asString());

        ResponseEntity<JsonNode> schedule = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", "STARTER", "billingCycle", "ANNUAL",
                        "idempotencyKey", "CYCLE-" + UUID.randomUUID()),
                tenant.token());
        assertThat(schedule.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(schedule.getBody().get("orderStatus").asString()).isEqualTo("SCHEDULED");
        assertThat(owner.queryForObject("""
                SELECT scheduled_billing_cycle FROM polar_tenant.tenant_subscriptions
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, String.class, tenant.tenantId())).isEqualTo("ANNUAL");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'BILLING_PLAN_CYCLE_CHANGE_SCHEDULED'
                """, Long.class, tenant.tenantId())).isEqualTo(1);

        // At period end the tenant pays for the annual cycle; no free ACTIVE days.
        owner.update("""
                UPDATE polar_tenant.tenant_subscriptions
                SET current_period_start = ?, current_period_end = ?,
                    past_due_recorded = FALSE
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, java.sql.Date.valueOf(today().minusDays(31)),
                java.sql.Date.valueOf(today().minusDays(1)), tenant.tenantId());
        ResponseEntity<JsonNode> status = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(status.getBody().get("status").asString()).isEqualTo("PAST_DUE");

        ResponseEntity<JsonNode> renewalQuote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", "STARTER", "billingCycle", "ANNUAL"), tenant.token());
        assertThat(renewalQuote.getBody().get("orderKind").asString()).isEqualTo("RENEWAL");
        assertThat(renewalQuote.getBody().get("effectiveDate") == null
                || renewalQuote.getBody().get("effectiveDate").isNull()).isTrue();
        assertThat(renewalQuote.getBody().get("periodStart").asString())
                .isEqualTo(today().toString());
        long annualTotal = renewalQuote.getBody().get("totalPaise").asLong();
        assertThat(annualTotal).isGreaterThan(0);

        ResponseEntity<JsonNode> order = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", "STARTER", "billingCycle", "ANNUAL"), tenant.token());
        assertThat(order.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String orderId = order.getBody().get("orderId").asString();
        ResponseEntity<JsonNode> paid = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + orderId + "/simulate", null, tenant.token());
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> active = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(active.getBody().get("status").asString()).isEqualTo("ACTIVE");
        assertThat(owner.queryForObject("""
                SELECT billing_cycle FROM polar_tenant.tenant_subscriptions
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, String.class, tenant.tenantId())).isEqualTo("ANNUAL");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_invoices WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(2);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private Map<String, Object> planRequest(Map<String, Object> plan, double monthly, double annual) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", plan.get("code"));
        body.put("name", plan.get("name"));
        body.put("description", plan.get("description"));
        body.put("monthlyPrice", monthly);
        body.put("annualPrice", annual);
        body.put("currencyCode", "INR");
        body.put("trialDays", plan.get("trial_days"));
        body.put("publicPlan", true);
        body.put("sortOrder", plan.get("sort_order"));
        body.put("active", true);
        return body;
    }

    private void saveProfile(Session tenant) {
        ResponseEntity<JsonNode> response = exchange(HttpMethod.PUT,
                "/api/v1/tenant/billing/profile",
                Map.of("legalName", "Tenant " + tenant.slug(),
                        "address", "1 Test Road, Bengaluru", "state", "Karnataka",
                        "gstin", ""), tenant.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private void activateOffline(Session tenant, String planCode, String cycle) {
        ResponseEntity<JsonNode> quote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", planCode, "billingCycle", cycle), tenant.token());
        assertThat(quote.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> offline = new LinkedHashMap<>();
        offline.put("tenantId", tenant.tenantId().toString());
        offline.put("planCode", planCode);
        offline.put("billingCycle", cycle);
        offline.put("reference", "REF-LIFE-" + UUID.randomUUID().toString().substring(0, 8));
        offline.put("paidOn", today().toString());
        offline.put("amountPaise", quote.getBody().get("totalPaise").asLong());
        offline.put("tdsPaise", 0);
        ResponseEntity<JsonNode> paid = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/offline-payments", offline, ownerToken);
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    private void runReminderJob(Session tenant) {
        tenantTx.executeInTenant(tenant.tenantId(), () -> reminderJob.execute(tenant.tenantId()));
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Kolkata"));
    }

    private String sign(String rawBody) {
        return BillingService.hmacHex(rawBody.getBytes(StandardCharsets.UTF_8), WEBHOOK_SECRET);
    }

    private ResponseEntity<JsonNode> postWebhook(String rawBody, String signature) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Razorpay-Signature", signature);
        return restTemplate.exchange("/api/v1/billing/webhooks/razorpay", HttpMethod.POST,
                new HttpEntity<>(rawBody, headers), JsonNode.class);
    }
}
