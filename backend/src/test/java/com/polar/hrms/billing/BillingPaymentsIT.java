package com.polar.hrms.billing;

import com.polar.hrms.audit.Phase9ITSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
 * Stage 3 payments coverage: idempotent orders, order expiry job, outbox
 * retries/dead-letter/replay, webhook mode/size/invalid-burst guards, refund
 * API idempotency and dashboard refund webhook sync.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class BillingPaymentsIT extends Phase9ITSupport {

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

    @Autowired
    private BillingEventService eventService;

    private String ownerToken;

    @BeforeEach
    void resetSettings() {
        ownerToken = platformAdminToken();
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
        ResponseEntity<JsonNode> response = platformExchange(HttpMethod.PUT,
                "/api/v1/platform/settings", Map.of("values", values), ownerToken);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void orderIdempotencyReplayAndExpiryJob() {
        Session tenant = registerAndLogin("pay-idem");
        saveProfile(tenant);
        String key = "IDEM-" + UUID.randomUUID();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("planCode", "STARTER");
        body.put("billingCycle", "MONTHLY");
        body.put("idempotencyKey", key);
        ResponseEntity<JsonNode> first = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders", body, tenant.token());
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> replay = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders", body, tenant.token());
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(replay.getBody().get("orderId").asString())
                .isEqualTo(first.getBody().get("orderId").asString());
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_orders WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'BILLING_ORDER_IDEMPOTENT_REPLAY'
                """, Long.class, tenant.tenantId())).isEqualTo(1);

        // Expired PENDING orders are closed by the 15-minute billing job.
        UUID orderId = UUID.fromString(first.getBody().get("orderId").asString());
        owner.update("""
                UPDATE polar_billing.billing_orders
                SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1 day'
                WHERE order_id = ?
                """, orderId);
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(owner.queryForObject("""
                SELECT order_status FROM polar_billing.billing_orders WHERE order_id = ?
                """, String.class, orderId)).isEqualTo("EXPIRED");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'BILLING_ORDER_EXPIRED'
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_sys.billing_events
                WHERE event_type = 'ORDER_EXPIRED' AND aggregate_id = ?
                """, Long.class, orderId)).isEqualTo(1);
    }

    @Test
    void eventQueueRetriesThenDeadLettersAndReplays() {
        Session tenant = registerAndLogin("pay-events");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        String failKey = "TEST-FAIL-" + UUID.randomUUID();
        UUID failId = eventService.enqueue("PAYMENT_CAPTURED", failKey, tenant.tenantId(), null,
                Map.of("simulateFailure", true), "DEMO");
        assertThat(failId).isNotNull();
        owner.update("""
                UPDATE polar_sys.billing_events SET max_attempts = 2 WHERE event_id = ?
                """, failId);
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(owner.queryForObject("""
                SELECT event_status FROM polar_sys.billing_events WHERE event_id = ?
                """, String.class, failId)).isEqualTo("FAILED");
        assertThat(owner.queryForObject("""
                SELECT attempts FROM polar_sys.billing_events WHERE event_id = ?
                """, Integer.class, failId)).isEqualTo(1);
        owner.update("""
                UPDATE polar_sys.billing_events SET next_attempt_at = CURRENT_TIMESTAMP
                WHERE event_id = ?
                """, failId);
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(owner.queryForObject("""
                SELECT event_status FROM polar_sys.billing_events WHERE event_id = ?
                """, String.class, failId)).isEqualTo("DEAD");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_sys.billing_alerts
                WHERE alert_type = 'EVENT_DEAD' AND tenant_id = ? AND alert_status = 'OPEN'
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE action IN ('BILLING_EVENT_DEAD', 'BILLING_EVENT_RECORDED')
                """, Long.class)).isGreaterThanOrEqualTo(2);

        ResponseEntity<JsonNode> replay = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/events/" + failId + "/replay", Map.of(), ownerToken);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replay.getBody().get("status").asString()).isEqualTo("PENDING");
        assertThat(replay.getBody().get("attempts").asInt()).isZero();
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE action = 'BILLING_EVENT_REPLAYED'
                """, Long.class)).isGreaterThanOrEqualTo(1);

        // A healthy event is delivered and marked DONE.
        UUID okId = eventService.enqueue("PAYMENT_CAPTURED", "TEST-OK-" + UUID.randomUUID(),
                tenant.tenantId(), null, Map.of(), "DEMO");
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(owner.queryForObject("""
                SELECT event_status FROM polar_sys.billing_events WHERE event_id = ?
                """, String.class, okId)).isEqualTo("DONE");

        ResponseEntity<JsonNode> events = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/events?tenantId=" + tenant.tenantId(), null, ownerToken);
        assertThat(events.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(events.getBody().size()).isGreaterThanOrEqualTo(2);
        ResponseEntity<JsonNode> alerts = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/alerts", null, ownerToken);
        assertThat(alerts.getStatusCode()).isEqualTo(HttpStatus.OK);
        String alertId = alerts.getBody().get(0).get("alertId").asString();
        ResponseEntity<JsonNode> ack = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/alerts/" + alertId + "/ack", Map.of(), ownerToken);
        assertThat(ack.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ack.getBody().get("status").asString()).isEqualTo("ACKNOWLEDGED");
    }

    @Test
    void webhookRejectsOversizeWrongModeAndRaisesInvalidBurstAlert() {
        // Oversize body is rejected before HMAC processing.
        String big = "{\"id\":\"evt_big\",\"x\":\"" + "a".repeat(300 * 1024) + "\"}";
        ResponseEntity<String> tooLarge = postWebhookString(big, "0000000000000000");
        assertThat(tooLarge.getStatusCode().value()).isEqualTo(413);
        assertThat(ownerJdbcTemplate(POSTGRES).queryForObject("""
                SELECT count(*) FROM polar_sys.billing_alerts WHERE alert_type = 'WEBHOOK_TOO_LARGE'
                """, Long.class)).isEqualTo(1);

        // Signed webhook for another book is rejected.
        String wrongMode = "{\"id\":\"evt_mode_" + UUID.randomUUID().toString().substring(0, 8)
                + "\",\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":"
                + "{\"id\":\"pay_mode\",\"order_id\":\"order_mode\",\"amount\":100,"
                + "\"notes\":{\"book_mode\":\"LIVE\"}}}}}";
        ResponseEntity<JsonNode> modeRejected = postWebhook(wrongMode, sign(wrongMode));
        assertThat(modeRejected.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(modeRejected.getBody().get("code").asString())
                .isEqualTo("WEBHOOK_MODE_REJECTED");
        assertThat(ownerJdbcTemplate(POSTGRES).queryForObject("""
                SELECT count(*) FROM polar_sys.billing_alerts
                WHERE alert_type = 'WEBHOOK_MODE_MISMATCH' AND alert_status = 'OPEN'
                """, Long.class)).isEqualTo(1);
        assertThat(ownerJdbcTemplate(POSTGRES).queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE action = 'BILLING_WEBHOOK_MODE_REJECTED'
                """, Long.class)).isEqualTo(1);

        // Repeated invalid signatures raise one burst alert.
        for (int i = 0; i < 5; i++) {
            ResponseEntity<JsonNode> invalid = postWebhook(wrongMode, "0000000000000000");
            assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        }
        assertThat(ownerJdbcTemplate(POSTGRES).queryForObject("""
                SELECT count(*) FROM polar_sys.billing_alerts
                WHERE alert_type = 'INVALID_WEBHOOK_SIGNATURE_BURST' AND alert_status = 'OPEN'
                """, Long.class)).isEqualTo(1);

        // Platform payment attempts without a tenant filter must not fail on
        // an untyped null parameter.
        ResponseEntity<JsonNode> attempts = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/payment-attempts", null, ownerToken);
        assertThat(attempts.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(attempts.getBody()).isNotNull();
    }

    @Test
    void refundApiIsIdempotentAndDashboardRefundWebhookCreatesCreditNote() {
        Session tenant = registerAndLogin("pay-refund");
        saveProfile(tenant);
        ResponseEntity<JsonNode> quote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), tenant.token());
        long total = quote.getBody().get("totalPaise").asLong();
        assertThat(total).isEqualTo(149_900);
        Map<String, Object> offline = new LinkedHashMap<>();
        offline.put("tenantId", tenant.tenantId().toString());
        offline.put("planCode", "STARTER");
        offline.put("billingCycle", "MONTHLY");
        offline.put("reference", "REF-WEBHOOK-" + UUID.randomUUID().toString().substring(0, 8));
        offline.put("paidOn", LocalDate.now(ZoneId.of("Asia/Kolkata")).toString());
        offline.put("amountPaise", total);
        offline.put("tdsPaise", 0);
        ResponseEntity<JsonNode> paid = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/offline-payments", offline, ownerToken);
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String paymentId = paid.getBody().get("payment").get("paymentId").asString();
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        String gatewayPaymentId = "pay_gw_" + UUID.randomUUID().toString().substring(0, 8);
        owner.update("""
                UPDATE polar_billing.billing_payments
                SET gateway = 'RAZORPAY', gateway_payment_id = ?
                WHERE payment_id = ?::uuid
                """, gatewayPaymentId, paymentId);

        // API refund with idempotency key returns the same credit note once.
        String idemKey = "REF-IDEM-" + UUID.randomUUID();
        ResponseEntity<JsonNode> first = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds",
                Map.of("paymentId", paymentId, "amountPaise", 20_000,
                        "reason", "Goodwill", "idempotencyKey", idemKey), ownerToken);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        String creditId = first.getBody().get("creditNote").get("creditNoteId").asString();
        ResponseEntity<JsonNode> replay = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds",
                Map.of("paymentId", paymentId, "amountPaise", 20_000,
                        "reason", "Goodwill", "idempotencyKey", idemKey), ownerToken);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replay.getBody().get("creditNote").get("creditNoteId").asString())
                .isEqualTo(creditId);
        assertThat(owner.queryForObject("""
                SELECT refunded_paise FROM polar_billing.billing_payments WHERE payment_id = ?::uuid
                """, Long.class, paymentId)).isEqualTo(20_000);

        // Dashboard refund webhook syncs a new credit note and is idempotent by refund id.
        String refundId = "rfnd_" + UUID.randomUUID().toString().substring(0, 8);
        String refundPayload = "{\"id\":\"evt_refund_" + refundId + "\",\"event\":\"refund.processed\","
                + "\"payload\":{\"refund\":{\"entity\":{\"id\":\"" + refundId + "\",\"payment_id\":\""
                + gatewayPaymentId + "\",\"amount\":30000,\"status\":\"processed\"}}}}";
        ResponseEntity<JsonNode> synced = postWebhook(refundPayload, sign(refundPayload));
        assertThat(synced.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(synced.getBody().get("status").asString()).isEqualTo("PROCESSED");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_credit_notes
                WHERE gateway_refund_id = ? AND tenant_id = ?
                """, Long.class, refundId, tenant.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT refunded_paise FROM polar_billing.billing_payments WHERE payment_id = ?::uuid
                """, Long.class, paymentId)).isEqualTo(50_000);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journals
                WHERE source_type = 'CREDIT_NOTE' AND tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(2);

        String refundPayload2 = refundPayload.replace("evt_refund_" + refundId,
                "evt_refund_again_" + refundId);
        ResponseEntity<JsonNode> syncedAgain = postWebhook(refundPayload2, sign(refundPayload2));
        assertThat(syncedAgain.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_credit_notes
                WHERE gateway_refund_id = ? AND tenant_id = ?
                """, Long.class, refundId, tenant.tenantId())).isEqualTo(1);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private void saveProfile(Session tenant) {
        Map<String, Object> body = new HashMap<>();
        body.put("legalName", "Tenant Legal " + tenant.slug());
        body.put("address", "42 Tenant Road, Bengaluru");
        body.put("state", "Karnataka");
        ResponseEntity<JsonNode> response = exchange(HttpMethod.PUT,
                "/api/v1/tenant/billing/profile", body, tenant.token());
        assertThat(response.getStatusCode()).as("save billing profile").isEqualTo(HttpStatus.OK);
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

    private ResponseEntity<String> postWebhookString(String rawBody, String signature) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Razorpay-Signature", signature);
        return restTemplate.exchange("/api/v1/billing/webhooks/razorpay", HttpMethod.POST,
                new HttpEntity<>(rawBody, headers), String.class);
    }
}
