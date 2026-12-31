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

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Independent adversarial verification for G-01 to G-22: month-end and leap
 * year proration, IST boundaries, duplicate and concurrent orders, payments,
 * webhooks and refunds, partial refunds with TDS, every employee status
 * against limits, tenant isolation and ledger reconciliation to the paise.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class BillingAdversarialIT extends Phase9ITSupport {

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
    void resetSettings() {
        ownerToken = platformAdminToken();
        applySettings("");
    }

    private void applySettings(String supplierGstin) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("billing.gst_rate_percent", 18);
        values.put("billing.sac_code", "998314");
        values.put("billing.supplier_legal_name", "Polar Demo Pvt Ltd");
        values.put("billing.supplier_address", "1 Test Road, Hyderabad 500001");
        values.put("billing.supplier_state", "Telangana");
        values.put("billing.supplier_gstin", supplierGstin);
        values.put("billing.invoice_prefix", "INV");
        values.put("billing.credit_note_prefix", "CRN");
        values.put("billing.settings_confirmed", false);
        values.put("billing.mode", "DEMO");
        values.put("billing.live_enabled", false);
        ResponseEntity<JsonNode> response = platformExchange(HttpMethod.PUT,
                "/api/v1/platform/settings", Map.of("values", values), ownerToken);
        assertThat(response.getStatusCode()).as("reset billing settings")
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void monthEndProrationUsesRunningPeriodAndIstLeapYearBoundariesAreExact() {
        // IST calendar day flips at 18:30 UTC.
        assertThat(Pricing.todayIst(Instant.parse("2026-12-31T18:29:59Z")))
                .isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(Pricing.todayIst(Instant.parse("2026-12-31T18:30:00Z")))
                .isEqualTo(LocalDate.of(2027, 1, 1));
        // Indian financial year runs 1 April to 31 March.
        assertThat(Pricing.financialYear(LocalDate.of(2027, 3, 31))).isEqualTo("2026-27");
        assertThat(Pricing.financialYear(LocalDate.of(2027, 4, 1))).isEqualTo("2027-28");
        assertThat(Pricing.financialYearToken(LocalDate.of(2027, 3, 31))).isEqualTo("2627");
        assertThat(Pricing.financialYearToken(LocalDate.of(2027, 4, 1))).isEqualTo("2728");
        // Leap day handling for monthly and annual cycle ends.
        assertThat(Pricing.cycleEnd(LocalDate.of(2028, 1, 31), "MONTHLY"))
                .isEqualTo(LocalDate.of(2028, 2, 29));
        assertThat(Pricing.cycleEnd(LocalDate.of(2028, 2, 29), "ANNUAL"))
                .isEqualTo(LocalDate.of(2029, 2, 28));
        assertThat(Pricing.prorate(100, 1, 3)).isEqualTo(33);
        assertThat(Pricing.prorate(100, 2, 3)).isEqualTo(67);

        Session tenant = registerAndLogin("adv-proration");
        saveProfile(tenant, "Karnataka");
        long starter = quote(tenant, "STARTER", "MONTHLY").get("totalPaise").asLong();
        recordOffline(tenant.tenantId(), "STARTER", "MONTHLY",
                "ADV-PROR-" + suffix(), starter, 0);

        LocalDate today = LocalDate.now(Pricing.IST);
        long fullDays = 20;
        long remaining = 7;
        LocalDate start = today.minusDays(fullDays - remaining);
        LocalDate end = today.plusDays(remaining);
        assertThat(ChronoUnit.DAYS.between(start, end)).isEqualTo(fullDays);
        owner().update("""
                UPDATE polar_tenant.tenant_subscriptions
                   SET current_period_start = ?, current_period_end = ?,
                       updated_at = CURRENT_TIMESTAMP
                 WHERE tenant_id = ? AND is_deleted = FALSE
                """, java.sql.Date.valueOf(start), java.sql.Date.valueOf(end),
                tenant.tenantId());

        JsonNode quote = quote(tenant, "PROFESSIONAL", "MONTHLY");
        long expectedBase = Pricing.prorate(399_900, remaining, fullDays);
        long expectedCredit = Pricing.prorate(149_900, remaining, fullDays);
        assertThat(quote.get("orderKind").asString()).isEqualTo("UPGRADE");
        assertThat(quote.get("baseAmountPaise").asLong()).isEqualTo(expectedBase);
        assertThat(quote.get("prorationCreditPaise").asLong()).isEqualTo(expectedCredit);
        assertThat(quote.get("taxablePaise").asLong())
                .isEqualTo(expectedBase - expectedCredit);
        // The old month-length formula gave a different amount on every month.
        long staleFull = ChronoUnit.DAYS.between(today, today.plusMonths(1));
        assertThat(expectedBase).isNotEqualTo(Pricing.prorate(399_900, remaining, staleFull));
    }

    @Test
    void concurrentOrderCreateWithSameIdempotencyKeyProducesOneOrder() throws Exception {
        Session tenant = registerAndLogin("adv-order-race");
        saveProfile(tenant, "Karnataka");
        String key = "ADV-IDEM-" + UUID.randomUUID();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("planCode", "STARTER");
        body.put("billingCycle", "MONTHLY");
        body.put("idempotencyKey", key);

        List<ResponseEntity<JsonNode>> responses = runConcurrently(List.of(
                () -> exchange(HttpMethod.POST, "/api/v1/tenant/billing/orders",
                        body, tenant.token()),
                () -> exchange(HttpMethod.POST, "/api/v1/tenant/billing/orders",
                        body, tenant.token())));
        assertThat(responses).allSatisfy(r ->
                assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CREATED));
        assertThat(responses.get(0).getBody().get("orderId").asString())
                .isEqualTo(responses.get(1).getBody().get("orderId").asString());
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_billing.billing_orders WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'BILLING_ORDER_IDEMPOTENT_REPLAY'
                """, Long.class, tenant.tenantId())).isGreaterThanOrEqualTo(1);
    }

    @Test
    void concurrentSimulateAndConcurrentWebhooksActivateExactlyOnce() throws Exception {
        Session tenant = registerAndLogin("adv-payment-race");
        saveProfile(tenant, "Karnataka");
        JsonNode order = createOrder(tenant.token(), "STARTER", "MONTHLY");
        String orderId = order.get("orderId").asString();

        List<ResponseEntity<JsonNode>> simulated = runConcurrently(List.of(
                () -> exchange(HttpMethod.POST,
                        "/api/v1/tenant/billing/orders/" + orderId + "/simulate",
                        null, tenant.token()),
                () -> exchange(HttpMethod.POST,
                        "/api/v1/tenant/billing/orders/" + orderId + "/simulate",
                        null, tenant.token())));
        assertThat(simulated).allSatisfy(r ->
                assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK));
        long activated = simulated.stream()
                .filter(r -> r.getBody().get("activated").asBoolean()).count();
        assertThat(activated).isEqualTo(1);
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_billing.billing_payments WHERE order_id = ?::uuid
                """, Long.class, orderId)).isEqualTo(1);
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_billing.billing_invoices WHERE order_id = ?::uuid
                """, Long.class, orderId)).isEqualTo(1);

        // Two different webhook event ids for one order race past lookup.
        Session webhookTenant = registerAndLogin("adv-webhook-race");
        saveProfile(webhookTenant, "Karnataka");
        JsonNode webhookOrder = createOrder(webhookTenant.token(), "STARTER", "MONTHLY");
        String webhookOrderId = webhookOrder.get("orderId").asString();
        String gatewayOrderId = webhookOrder.get("gatewayOrderId").asString();
        long total = webhookOrder.get("totalPaise").asLong();
        String paymentId = "pay_race_" + suffix();
        String rawA = "{\"id\":\"evt_race_a_" + suffix() + "\",\"event\":\"payment.captured\","
                + "\"payload\":{\"payment\":{\"entity\":{\"id\":\"" + paymentId
                + "\",\"order_id\":\"" + gatewayOrderId + "\",\"amount\":" + total
                + ",\"notes\":{\"book_mode\":\"DEMO\"}}}}}";
        String rawB = rawA.replaceFirst("evt_race_a_", "evt_race_b_");
        List<ResponseEntity<JsonNode>> webhooks = runConcurrently(List.of(
                () -> postWebhook(rawA, sign(rawA)),
                () -> postWebhook(rawB, sign(rawB))));
        assertThat(webhooks).allSatisfy(r ->
                assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK));
        long processed = webhooks.stream()
                .filter(r -> "PROCESSED".equals(r.getBody().get("status").asString()))
                .count();
        assertThat(processed).isEqualTo(1);
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_billing.billing_payments WHERE order_id = ?::uuid
                """, Long.class, webhookOrderId)).isEqualTo(1);
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_billing.billing_invoices WHERE order_id = ?::uuid
                """, Long.class, webhookOrderId)).isEqualTo(1);
    }

    @Test
    void concurrentRefundApiAndRefundWebhookProduceOneCreditNote() throws Exception {
        Session tenant = registerAndLogin("adv-refund-race");
        saveProfile(tenant, "Karnataka");
        ResponseEntity<JsonNode> paid = recordOfflineResponse(tenant.tenantId(), "STARTER",
                "MONTHLY", "ADV-RACE-" + suffix(), 149_900, 0);
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String paymentId = paid.getBody().get("payment").get("paymentId").asString();
        String idemKey = "ADV-REFUND-" + UUID.randomUUID();
        Map<String, Object> refund = Map.of("paymentId", paymentId, "amountPaise", 20_000,
                "reason", "Concurrent refund", "idempotencyKey", idemKey);

        List<ResponseEntity<JsonNode>> refunds = runConcurrently(List.of(
                () -> platformExchange(HttpMethod.POST, "/api/v1/platform/billing/refunds",
                        refund, ownerToken),
                () -> platformExchange(HttpMethod.POST, "/api/v1/platform/billing/refunds",
                        refund, ownerToken)));
        assertThat(refunds).allSatisfy(r ->
                assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK));
        assertThat(refunds.get(0).getBody().get("creditNote").get("creditNoteId").asString())
                .isEqualTo(refunds.get(1).getBody().get("creditNote").get("creditNoteId").asString());
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_billing.billing_credit_notes
                WHERE payment_id = ?::uuid
                """, Long.class, paymentId)).isEqualTo(1);
        assertThat(owner().queryForObject("""
                SELECT refunded_paise FROM polar_billing.billing_payments
                WHERE payment_id = ?::uuid
                """, Long.class, paymentId)).isEqualTo(20_000);

        // Two different refund webhook event ids for the same gateway refund.
        Session second = registerAndLogin("adv-refund-hook");
        saveProfile(second, "Karnataka");
        ResponseEntity<JsonNode> secondPaid = recordOfflineResponse(second.tenantId(),
                "STARTER", "MONTHLY", "ADV-HOOK-" + suffix(), 149_900, 0);
        assertThat(secondPaid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String secondPaymentId = secondPaid.getBody().get("payment").get("paymentId").asString();
        String gatewayPaymentId = "pay_gw_" + suffix();
        owner().update("""
                UPDATE polar_billing.billing_payments
                SET gateway = 'RAZORPAY', gateway_payment_id = ?
                WHERE payment_id = ?::uuid
                """, gatewayPaymentId, secondPaymentId);
        String refundId = "rfnd_race_" + suffix();
        String payloadA = "{\"id\":\"evt_refund_a_" + suffix()
                + "\",\"event\":\"refund.processed\",\"payload\":{\"refund\":{\"entity\":"
                + "{\"id\":\"" + refundId + "\",\"payment_id\":\"" + gatewayPaymentId
                + "\",\"amount\":30000,\"status\":\"processed\"}}}}";
        String payloadB = payloadA.replaceFirst("evt_refund_a_", "evt_refund_b_");
        List<ResponseEntity<JsonNode>> hooks = runConcurrently(List.of(
                () -> postWebhook(payloadA, sign(payloadA)),
                () -> postWebhook(payloadB, sign(payloadB))));
        assertThat(hooks).allSatisfy(r ->
                assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK));
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_billing.billing_credit_notes
                WHERE gateway_refund_id = ? AND tenant_id = ?
                """, Long.class, refundId, second.tenantId())).isEqualTo(1);
        assertThat(owner().queryForObject("""
                SELECT refunded_paise FROM polar_billing.billing_payments
                WHERE payment_id = ?::uuid
                """, Long.class, secondPaymentId)).isEqualTo(30_000);
    }

    @Test
    void partialRefundsWithTdsRecognizeRevenueAndReconcileToThePaise() {
        applySettings("36AAAAA0000A1Z5");
        Session tenant = registerAndLogin("adv-tds");
        saveProfile(tenant, "Telangana");
        JsonNode quote = quote(tenant, "STARTER", "MONTHLY");
        assertThat(quote.get("totalPaise").asLong()).isEqualTo(176_882);
        ResponseEntity<JsonNode> paid = recordOfflineResponse(tenant.tenantId(), "STARTER",
                "MONTHLY", "ADV-TDS-" + suffix(), 166_882, 10_000);
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String paymentId = paid.getBody().get("payment").get("paymentId").asString();
        String invoiceId = owner().queryForObject("""
                SELECT invoice_id::text FROM polar_billing.billing_invoices
                WHERE payment_id = ?::uuid
                """, String.class, paymentId);
        LocalDate periodStart = LocalDate.parse(quote.get("periodStart").asString());
        LocalDate periodEnd = LocalDate.parse(quote.get("periodEnd").asString());
        long totalDays = ChronoUnit.DAYS.between(periodStart, periodEnd);
        long taxable = 149_900;

        // AR ageing counts TDS as paid: the gross invoice is settled.
        JsonNode ledger = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/ledger?bookMode=DEMO", null, ownerToken).getBody();
        JsonNode ageing = ledger.get("arAgeing").get(0);
        assertThat(ageing.get("totalOutstandingPaise").asLong()).isZero();

        // Partial revenue recognition uses the real day count, not days + 1.
        long expectedFirstDay = BigDecimal.valueOf(taxable)
                .multiply(BigDecimal.ONE)
                .divide(BigDecimal.valueOf(totalDays), 0, RoundingMode.HALF_UP)
                .longValueExact();
        ResponseEntity<JsonNode> first = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/ledger/recognize?bookMode=DEMO&asOf="
                        + periodStart, Map.of(), ownerToken);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(recognizedForInvoice(invoiceId)).isEqualTo(expectedFirstDay);
        ResponseEntity<JsonNode> full = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/ledger/recognize?bookMode=DEMO&asOf="
                        + periodEnd, Map.of(), ownerToken);
        assertThat(full.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(recognizedForInvoice(invoiceId)).isEqualTo(taxable);

        // Two partial refunds up to the net received amount.
        ResponseEntity<JsonNode> firstRefund = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds",
                Map.of("paymentId", paymentId, "amountPaise", 50_000,
                        "reason", "Partial refund one"), ownerToken);
        assertThat(firstRefund.getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> secondRefund = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds",
                Map.of("paymentId", paymentId, "amountPaise", 116_882,
                        "reason", "Partial refund two"), ownerToken);
        assertThat(secondRefund.getStatusCode()).isEqualTo(HttpStatus.OK);

        Map<String, Object> notes = owner().queryForMap("""
                SELECT count(*) AS notes, COALESCE(SUM(total_paise), 0) AS total,
                       COALESCE(SUM(taxable_reversal_paise), 0) AS taxable,
                       COALESCE(SUM(cgst_paise + sgst_paise + igst_paise), 0) AS tax
                FROM polar_billing.billing_credit_notes WHERE payment_id = ?::uuid
                """, paymentId);
        assertThat(((Number) notes.get("notes")).longValue()).isEqualTo(2);
        assertThat(((Number) notes.get("total")).longValue()).isEqualTo(166_882);
        assertThat(((Number) notes.get("taxable")).longValue()
                + ((Number) notes.get("tax")).longValue()).isEqualTo(166_882);
        assertThat(((Number) notes.get("taxable")).longValue()).isLessThanOrEqualTo(taxable);
        assertThat(owner().queryForObject("""
                SELECT refunded_paise FROM polar_billing.billing_payments
                WHERE payment_id = ?::uuid
                """, Long.class, paymentId)).isEqualTo(166_882);
        assertThat(owner().queryForObject("""
                SELECT payment_status FROM polar_billing.billing_payments
                WHERE payment_id = ?::uuid
                """, String.class, paymentId)).isEqualTo("REFUNDED");

        // Journals balance to the paise and AR ageing does not go negative.
        JsonNode afterLedger = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/ledger?bookMode=DEMO", null, ownerToken).getBody();
        JsonNode trial = afterLedger.get("trialBalance");
        assertThat(trial.get("balanced").asBoolean()).isTrue();
        assertThat(trial.get("differencePaise").asLong()).isZero();
        assertThat(trial.get("totalDebitPaise").asLong())
                .isEqualTo(trial.get("totalCreditPaise").asLong());
        assertThat(afterLedger.get("arAgeing").get(0).get("totalOutstandingPaise").asLong())
                .isZero();

        // A fully settled invoice cannot be written off.
        ResponseEntity<JsonNode> writeOff = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/write-offs",
                Map.of("tenantId", tenant.tenantId().toString(), "invoiceId", invoiceId,
                        "amountPaise", 100, "reason", "Should fail"), ownerToken);
        assertThat(writeOff.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(writeOff.getBody().get("code").asString())
                .isEqualTo("WRITE_OFF_EXCEEDS_BALANCE");
    }

    @Test
    void webhookWithoutNotesCannotCrossBookAfterModeChange() {
        Session tenant = registerAndLogin("adv-book");
        saveProfile(tenant, "Karnataka");
        JsonNode order = createOrder(tenant.token(), "STARTER", "MONTHLY");
        String orderId = order.get("orderId").asString();
        String gatewayOrderId = order.get("gatewayOrderId").asString();
        long total = order.get("totalPaise").asLong();

        // Switch the store to LIVE with live payments still disabled. The order
        // was created in DEMO and its webhook carries no notes at all.
        ResponseEntity<JsonNode> switched = platformExchange(HttpMethod.PUT,
                "/api/v1/platform/settings",
                Map.of("values", Map.of("billing.mode", "LIVE",
                        "billing.live_enabled", false)), ownerToken);
        assertThat(switched.getStatusCode()).isEqualTo(HttpStatus.OK);

        String raw = "{\"id\":\"evt_nobook_" + suffix()
                + "\",\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":"
                + "{\"id\":\"pay_nobook_" + suffix() + "\",\"order_id\":\"" + gatewayOrderId
                + "\",\"amount\":" + total + "}}}}";
        ResponseEntity<JsonNode> rejected = postWebhook(raw, sign(raw));
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(rejected.getBody().get("code").asString())
                .isEqualTo("WEBHOOK_MODE_REJECTED");
        assertThat(owner().queryForObject("""
                SELECT order_status FROM polar_billing.billing_orders WHERE order_id = ?::uuid
                """, String.class, orderId)).isEqualTo("PENDING");
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_billing.billing_payments WHERE order_id = ?::uuid
                """, Long.class, orderId)).isZero();
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE action = 'BILLING_WEBHOOK_MODE_REJECTED'
                """, Long.class)).isGreaterThanOrEqualTo(1);
        assertThat(owner().queryForObject("""
                SELECT count(*) FROM polar_sys.billing_alerts
                WHERE alert_type = 'WEBHOOK_MODE_MISMATCH' AND alert_status = 'OPEN'
                """, Long.class)).isGreaterThanOrEqualTo(1);
    }

    @Test
    void everyEmployeeStatusIsCountedOrExcludedAtThePlanLimit() {
        Session tenant = registerAndLogin("adv-seats");
        String planCode = "SEAT2A_" + suffix();
        createPlan(planCode, Map.of("MAX_EMPLOYEES", 3L, "MAX_BRANCHES", 10L));
        String endDate = LocalDate.now(Pricing.IST).plusDays(30).toString();
        ResponseEntity<JsonNode> granted = platformExchange(HttpMethod.POST,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription/change",
                Map.of("planCode", planCode, "reason", "Seat status test",
                        "endDate", endDate), ownerToken);
        assertThat(granted.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Registration creates one administrator employee, so the limit of 3
        // permits two more active seats.
        assertThat(usage(tenant)).isEqualTo(1);
        String e1 = createEmployee(tenant, "adv-e1-" + suffix());
        String e2 = createEmployee(tenant, "adv-e2-" + suffix());
        assertThat(usage(tenant)).isEqualTo(3);
        assertThat(createEmployeeResponse(tenant, "adv-e3-" + suffix()).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);

        // ON_NOTICE still consumes a seat.
        assertThat(changeStatus(tenant, e1, "ON_NOTICE").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(usage(tenant)).isEqualTo(3);
        ResponseEntity<JsonNode> blockedByOnNotice =
                createEmployeeResponse(tenant, "adv-e3-" + suffix());
        assertThat(blockedByOnNotice.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(blockedByOnNotice.getBody().get("code").asString())
                .isEqualTo("PLAN_LIMIT_REACHED");

        // INACTIVE frees a seat.
        assertThat(changeStatus(tenant, e2, "INACTIVE").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(usage(tenant)).isEqualTo(2);
        String e3 = createEmployee(tenant, "adv-e3-" + suffix());
        assertThat(usage(tenant)).isEqualTo(3);
        assertThat(createEmployeeResponse(tenant, "adv-e4-" + suffix()).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);

        // TERMINATED frees a seat.
        assertThat(changeStatus(tenant, e1, "TERMINATED").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(usage(tenant)).isEqualTo(2);
        String e4 = createEmployee(tenant, "adv-e4-" + suffix());
        assertThat(usage(tenant)).isEqualTo(3);

        // Deleted employees are excluded and reactivation is blocked at limit.
        assertThat(changeStatus(tenant, e3, "INACTIVE").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(usage(tenant)).isEqualTo(2);
        assertThat(exchange(HttpMethod.DELETE, "/api/v1/employees/" + e2, null,
                tenant.token()).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(usage(tenant)).isEqualTo(2);
        String e5 = createEmployee(tenant, "adv-e5-" + suffix());
        assertThat(usage(tenant)).isEqualTo(3);
        ResponseEntity<JsonNode> reactivate = changeStatus(tenant, e3, "ACTIVE");
        assertThat(reactivate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(reactivate.getBody().get("code").asString())
                .isEqualTo("PLAN_LIMIT_REACHED");

        // Reactivating an INACTIVE seat works below the limit.
        assertThat(changeStatus(tenant, e5, "INACTIVE").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(usage(tenant)).isEqualTo(2);
        assertThat(changeStatus(tenant, e3, "ACTIVE").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(usage(tenant)).isEqualTo(3);
        assertThat(e4).isNotBlank();
        assertThat(e5).isNotBlank();
        assertThat(changeStatus(tenant, e5, "ACTIVE").getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void tenantCannotReadOrActOnAnotherTenantsBillingRecords() {
        Session a = registerAndLogin("adv-iso-a");
        saveProfile(a, "Karnataka");
        ResponseEntity<JsonNode> paid = recordOfflineResponse(a.tenantId(), "STARTER",
                "MONTHLY", "ADV-ISO-" + suffix(), 149_900, 0);
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String paymentId = paid.getBody().get("payment").get("paymentId").asString();
        String invoiceId = owner().queryForObject("""
                SELECT invoice_id::text FROM polar_billing.billing_invoices
                WHERE payment_id = ?::uuid
                """, String.class, paymentId);
        JsonNode order = createOrder(a.token(), "STARTER", "MONTHLY");
        String orderId = order.get("orderId").asString();

        Session b = registerAndLogin("adv-iso-b");
        saveProfile(b, "Karnataka");
        assertThat(exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/invoices/" + invoiceId, null, b.token())
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        HttpHeaders pdfHeaders = new HttpHeaders();
        pdfHeaders.setBearerAuth(b.token());
        ResponseEntity<byte[]> pdf = restTemplate.exchange(
                "/api/v1/tenant/billing/invoices/" + invoiceId + "/pdf",
                HttpMethod.GET, new HttpEntity<>(pdfHeaders), byte[].class);
        assertThat(pdf.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange(HttpMethod.GET, "/api/v1/tenant/billing/invoices", null,
                b.token()).getBody().size()).isZero();
        assertThat(exchange(HttpMethod.GET, "/api/v1/tenant/billing/payments", null,
                b.token()).getBody().size()).isZero();
        assertThat(exchange(HttpMethod.GET, "/api/v1/tenant/billing/credit-notes", null,
                b.token()).getBody().size()).isZero();
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + orderId + "/simulate", null, b.token())
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private String suffix() {
        return UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    private void saveProfile(Session tenant, String state) {
        Map<String, Object> body = new HashMap<>();
        body.put("legalName", "Tenant Legal " + tenant.slug());
        body.put("address", "42 Tenant Road, Bengaluru");
        body.put("state", state);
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

    private JsonNode createOrder(String token, String planCode, String cycle) {
        ResponseEntity<JsonNode> response = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", planCode, "billingCycle", cycle), token);
        assertThat(response.getStatusCode()).as("create billing order")
                .isEqualTo(HttpStatus.CREATED);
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
        body.put("paidOn", LocalDate.now(Pricing.IST).toString());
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
        body.put("firstName", "Adversarial");
        body.put("lastName", "Seat");
        body.put("officialEmail", email + "@example.com");
        body.put("dateOfJoining", LocalDate.now(Pricing.IST).minusDays(30).toString());
        body.put("contactNumber", "+91 90000 00000");
        return exchange(HttpMethod.POST, "/api/v1/employees", body, tenant.token());
    }

    private String createEmployee(Session tenant, String email) {
        ResponseEntity<JsonNode> response = createEmployeeResponse(tenant, email);
        assertThat(response.getStatusCode()).as("create employee " + email)
                .isEqualTo(HttpStatus.CREATED);
        return response.getBody().get("employeeId").asString();
    }

    private ResponseEntity<JsonNode> changeStatus(Session tenant, String employeeId,
                                                  String status) {
        return exchange(HttpMethod.PATCH, "/api/v1/employees/" + employeeId + "/status",
                Map.of("employmentStatus", status), tenant.token());
    }

    private long usage(Session tenant) {
        ResponseEntity<JsonNode> response = exchange(HttpMethod.GET,
                "/api/v1/tenant/usage", null, tenant.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        for (JsonNode item : response.getBody()) {
            if ("MAX_EMPLOYEES".equals(item.get("featureCode").asString())) {
                return item.get("currentValue").asLong();
            }
        }
        throw new AssertionError("MAX_EMPLOYEES usage is missing");
    }

    private void createPlan(String code, Map<String, Long> limits) {
        ResponseEntity<JsonNode> created = platformExchange(HttpMethod.POST,
                "/api/v1/platform/subscription-plans",
                Map.of("code", code, "name", "Plan " + code, "monthlyPrice", 1,
                        "annualPrice", 10, "currencyCode", "INR", "trialDays", 14,
                        "publicPlan", true, "sortOrder", 951, "active", true,
                        "featureLimits", limits), ownerToken);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    private long recognizedForInvoice(String invoiceId) {
        return owner().queryForObject("""
                SELECT COALESCE(SUM(l.debit_paise), 0)
                FROM polar_gl.gl_journal_lines l
                JOIN polar_gl.gl_journals j ON j.journal_id = l.journal_id
                JOIN polar_gl.gl_accounts a ON a.account_id = l.account_id
                WHERE j.source_type = 'REVENUE_RECOGNITION' AND j.source_id = ?::uuid
                  AND a.account_code = '2100'
                """, Long.class, invoiceId);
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

    private JdbcTemplate owner() {
        return ownerJdbcTemplate(POSTGRES);
    }

    private <T> List<T> runConcurrently(List<Callable<T>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    if (!go.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Start gate timed out");
                    }
                    return task.call();
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
