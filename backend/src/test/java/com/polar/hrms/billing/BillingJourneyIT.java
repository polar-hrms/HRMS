package com.polar.hrms.billing;

import com.polar.hrms.audit.Phase9ITSupport;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end billing journey on a disposable Postgres: trial, purchase,
 * failed payment, upgrade, renewal, downgrade, offline TDS, refund,
 * cancellation, month close, trial balance to the paise and tenant isolation.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class BillingJourneyIT extends Phase9ITSupport {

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

    private String ownerToken;

    @BeforeEach
    void setupDemoSettings() {
        ownerToken = platformAdminToken();
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("billing.gst_rate_percent", 18);
        values.put("billing.sac_code", "998314");
        values.put("billing.supplier_legal_name", "POLAR Demo (Unregistered Concept)");
        values.put("billing.supplier_address", "Demo Address, Hyderabad, Telangana 500001");
        values.put("billing.supplier_state", "Telangana");
        values.put("billing.supplier_gstin", "36AAAAA0000A1Z5");
        values.put("billing.supplier_cin", "U00000TG0000PTC000000");
        values.put("billing.invoice_prefix", "INV");
        values.put("billing.credit_note_prefix", "CRN");
        values.put("billing.settings_confirmed", false);
        values.put("billing.mode", "DEMO");
        values.put("billing.live_enabled", false);
        values.put("billing.price_notice_days", 30);
        ResponseEntity<JsonNode> response = platformExchange(HttpMethod.PUT,
                "/api/v1/platform/settings", Map.of("values", values), ownerToken);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void fullBillingJourneyBalancesAndKeepsTenantsIsolated() {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));

        // 1. Trial then paid purchase.
        Session tenant = registerAndLogin("journey-main");
        ResponseEntity<JsonNode> trial = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(trial.getBody().get("status").asString()).isEqualTo("TRIAL");
        saveProfile(tenant);

        JsonNode purchase = createOrder(tenant, "STARTER", "MONTHLY");
        ResponseEntity<JsonNode> paidPurchase = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + purchase.get("orderId").asString()
                        + "/simulate", null, tenant.token());
        assertThat(paidPurchase.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(paidPurchase.getBody().get("invoice").get("documentTitle").asString())
                .isEqualTo("DEMO - NOT A TAX INVOICE");
        assertThat(paidPurchase.getBody().get("subscriptionStatus").asString())
                .isEqualTo("ACTIVE");

        // 2. Failed payment attempt on an upgrade order, then the upgrade succeeds.
        owner.update("""
                UPDATE polar_tenant.tenant_subscriptions
                SET current_period_start = ?, current_period_end = ?
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, java.sql.Date.valueOf(today.minusDays(10)),
                java.sql.Date.valueOf(today.plusDays(20)), tenant.tenantId());
        ResponseEntity<JsonNode> upgradeQuote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", "PROFESSIONAL", "billingCycle", "MONTHLY"),
                tenant.token());
        assertThat(upgradeQuote.getBody().get("orderKind").asString()).isEqualTo("UPGRADE");
        assertThat(upgradeQuote.getBody().get("totalPaise").asLong()).isPositive();
        JsonNode upgradeOrder = createOrder(tenant, "PROFESSIONAL", "MONTHLY");

        String webhookBody = "{\"id\":\"evt_journey_fail_1\",\"event\":\"payment.failed\","
                + "\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_journey_fail\","
                + "\"order_id\":\"" + upgradeOrder.get("gatewayOrderId").asString()
                + "\",\"amount\":" + upgradeOrder.get("totalPaise").asLong() + "}}}}";
        ResponseEntity<JsonNode> webhook = postWebhook(webhookBody, sign(webhookBody));
        assertThat(webhook.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_payment_attempts
                WHERE tenant_id = ? AND reason = 'PAYMENT_FAILED_WEBHOOK'
                """, Long.class, tenant.tenantId())).isEqualTo(1);

        ResponseEntity<JsonNode> paidUpgrade = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + upgradeOrder.get("orderId").asString()
                        + "/simulate", null, tenant.token());
        assertThat(paidUpgrade.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(exchange(HttpMethod.GET, "/api/v1/tenant/subscription/status", null,
                tenant.token()).getBody().get("planCode").asString())
                .isEqualTo("PROFESSIONAL");

        // 3. Paid renewal for the current plan.
        expireSubscription(owner, tenant, today);
        JsonNode renewal = createOrder(tenant, "PROFESSIONAL", "MONTHLY");
        ResponseEntity<JsonNode> paidRenewal = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + renewal.get("orderId").asString()
                        + "/simulate", null, tenant.token());
        assertThat(paidRenewal.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(paidRenewal.getBody().get("subscriptionStatus").asString())
                .isEqualTo("ACTIVE");

        // 4. Downgrade is scheduled, then paid at period end with offline TDS.
        ResponseEntity<JsonNode> schedule = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), tenant.token());
        assertThat(schedule.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(schedule.getBody().get("orderStatus").asString()).isEqualTo("SCHEDULED");
        expireSubscription(owner, tenant, today);

        ResponseEntity<JsonNode> downgradeQuote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), tenant.token());
        assertThat(downgradeQuote.getBody().get("orderKind").asString()).isEqualTo("RENEWAL");
        long downgradeTotal = downgradeQuote.getBody().get("totalPaise").asLong();
        long tds = 10_000;
        Map<String, Object> offline = new LinkedHashMap<>();
        offline.put("tenantId", tenant.tenantId().toString());
        offline.put("planCode", "STARTER");
        offline.put("billingCycle", "MONTHLY");
        offline.put("reference", "JOURNEY-TDS-" + UUID.randomUUID().toString().substring(0, 8));
        offline.put("paidOn", today.toString());
        offline.put("amountPaise", downgradeTotal - tds);
        offline.put("tdsPaise", tds);
        ResponseEntity<JsonNode> offlinePaid = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/offline-payments", offline, ownerToken);
        assertThat(offlinePaid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(offlinePaid.getBody().get("invoice").get("totalPaise").asLong())
                .isEqualTo(downgradeTotal);
        assertThat(offlinePaid.getBody().get("payment").get("tdsPaise").asLong())
                .isEqualTo(tds);
        ResponseEntity<JsonNode> afterDowngrade = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(afterDowngrade.getBody().get("status").asString()).isEqualTo("ACTIVE");
        assertThat(afterDowngrade.getBody().get("planCode").asString()).isEqualTo("STARTER");

        // 5. Goodwill refund creates an immutable credit note.
        String paymentId = offlinePaid.getBody().get("payment").get("paymentId").asString();
        ResponseEntity<JsonNode> refund = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds",
                Map.of("paymentId", paymentId, "amountPaise", 50_000,
                        "reason", "Goodwill refund"), ownerToken);
        assertThat(refund.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(refund.getBody().get("creditNote").get("totalPaise").asLong())
                .isEqualTo(50_000);

        // 6. Cancellation at period end; no automatic refund.
        ResponseEntity<JsonNode> cancel = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/cancel",
                Map.of("reason", "Journey end"), tenant.token());
        assertThat(cancel.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(exchange(HttpMethod.GET, "/api/v1/tenant/subscription/status", null,
                tenant.token()).getBody().get("cancelAtPeriodEnd").asBoolean()).isTrue();
        expireSubscription(owner, tenant, today);
        ResponseEntity<JsonNode> afterCancel = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(afterCancel.getBody().get("status").asString()).isEqualTo("NONE");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'SUBSCRIPTION_CANCELLED'
                """, Long.class, tenant.tenantId())).isEqualTo(1);

        // 7. Revenue recognition, month close and trial balance to the paise.
        ResponseEntity<JsonNode> recognized = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/ledger/recognize?bookMode=DEMO&asOf=" + today,
                Map.of(), ownerToken);
        assertThat(recognized.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> close = new LinkedHashMap<>();
        close.put("bookMode", "DEMO");
        close.put("periodStart", today.withDayOfMonth(1).toString());
        close.put("periodEnd", today.withDayOfMonth(today.lengthOfMonth()).toString());
        ResponseEntity<JsonNode> closed = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/ledger/period-close", close, ownerToken);
        assertThat(closed.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> report = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/ledger?bookMode=DEMO", null, ownerToken);
        JsonNode trialBalance = report.getBody().get("trialBalance");
        assertThat(trialBalance.get("balanced").asBoolean()).isTrue();
        assertThat(trialBalance.get("differencePaise").asLong()).isZero();
        assertThat(trialBalance.get("totalDebitPaise").asLong())
                .isEqualTo(trialBalance.get("totalCreditPaise").asLong())
                .isPositive();
        JsonNode live = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/ledger?bookMode=LIVE", null, ownerToken).getBody();
        assertThat(live.get("trialBalance").get("totalDebitPaise").asLong()).isZero();
        assertThat(live.get("trialBalance").get("totalCreditPaise").asLong()).isZero();

        // 8. Tenant isolation: a second tenant sees no bookings or invoices of the first.
        Session other = registerAndLogin("journey-other");
        saveProfile(other);
        ResponseEntity<JsonNode> otherLedger = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/ledger", null, other.token());
        assertThat(otherLedger.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(otherLedger.getBody().get("trialBalance").get("totalDebitPaise").asLong())
                .isZero();
        ResponseEntity<JsonNode> otherInvoices = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/invoices", null, other.token());
        assertThat(otherInvoices.getBody().size()).isZero();
        ResponseEntity<JsonNode> otherPayments = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/payments", null, other.token());
        assertThat(otherPayments.getBody().size()).isZero();
    }

    private void expireSubscription(JdbcTemplate owner, Session tenant, LocalDate today) {
        owner.update("""
                UPDATE polar_tenant.tenant_subscriptions
                SET current_period_start = ?, current_period_end = ?,
                    past_due_recorded = FALSE, updated_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, java.sql.Date.valueOf(today.minusMonths(1)),
                java.sql.Date.valueOf(today.minusDays(1)), tenant.tenantId());
    }

    private void saveProfile(Session tenant) {
        Map<String, Object> body = new HashMap<>();
        body.put("legalName", "Tenant Legal " + tenant.slug());
        body.put("address", "42 Tenant Road, Hyderabad");
        body.put("state", "Telangana");
        ResponseEntity<JsonNode> response = exchange(HttpMethod.PUT,
                "/api/v1/tenant/billing/profile", body, tenant.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private JsonNode createOrder(Session tenant, String planCode, String cycle) {
        ResponseEntity<JsonNode> response = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", planCode, "billingCycle", cycle), tenant.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody();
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
