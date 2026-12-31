package com.polar.hrms.billing;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.polar.hrms.audit.Phase9ITSupport;
import com.polar.hrms.scheduler.service.ScheduledJobTrigger;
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

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Recovery coverage: gateway refund timeout after success with retry (no
 * double refund), scheduled recovery of missed captures, dashboard refunds and
 * settlements, and reclaim of an outbox event left PROCESSING by a crash.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class BillingRecoveryIT extends Phase9ITSupport {

    private static final String TEST_KEY_ID = "rzp_test_stubkey";
    private static final String TEST_KEY_SECRET = "rzp_test_stub_secret_0123456789";
    private static final String WEBHOOK_SECRET = "test_razorpay_webhook_secret";

    private static final AtomicInteger ORDER_COUNTER = new AtomicInteger();
    private static final AtomicInteger REFUND_COUNTER = new AtomicInteger();
    private static final Map<String, Long> ORDER_AMOUNTS = new ConcurrentHashMap<>();
    private static final Map<String, Map<String, Object>> PAYMENTS = new ConcurrentHashMap<>();
    private static final Map<String, String> REFUNDS_BY_KEY = new ConcurrentHashMap<>();
    private static final Map<String, List<String>> REFUND_JSONS_BY_PAYMENT =
            new ConcurrentHashMap<>();
    private static final Map<String, String> LAST_REFUND_ID = new ConcurrentHashMap<>();
    private static final List<String> SETTLEMENT_JSONS = new ArrayList<>();
    private static final AtomicBoolean FAIL_NEXT_REFUND_AFTER_SUCCESS = new AtomicBoolean(false);
    private static final HttpServer STUB = startStub();
    private static final int STUB_PORT = STUB.getAddress().getPort();

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
        registry.add("app.billing.razorpay-key-id", () -> TEST_KEY_ID);
        registry.add("app.billing.razorpay-key-secret", () -> TEST_KEY_SECRET);
        registry.add("app.billing.razorpay-webhook-secret", () -> WEBHOOK_SECRET);
        registry.add("app.billing.razorpay-api-base",
                () -> "http://127.0.0.1:" + STUB_PORT + "/v1");
        registry.add("app.scheduler.enabled", () -> "true");
    }

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @Autowired
    private BillingEventService eventService;

    @Autowired
    private ScheduledJobTrigger scheduledJobTrigger;

    private String ownerToken;

    @BeforeEach
    void resetState() {
        ownerToken = platformAdminToken();
        PAYMENTS.clear();
        REFUNDS_BY_KEY.clear();
        REFUND_JSONS_BY_PAYMENT.clear();
        LAST_REFUND_ID.clear();
        synchronized (SETTLEMENT_JSONS) {
            SETTLEMENT_JSONS.clear();
        }
        FAIL_NEXT_REFUND_AFTER_SUCCESS.set(false);
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("billing.gst_rate_percent", 18);
        values.put("billing.sac_code", "");
        values.put("billing.supplier_legal_name", "");
        values.put("billing.supplier_address", "");
        values.put("billing.supplier_state", "");
        values.put("billing.supplier_gstin", "");
        values.put("billing.invoice_prefix", "INV");
        values.put("billing.settings_confirmed", false);
        values.put("billing.mode", "DEMO");
        values.put("billing.live_enabled", false);
        ResponseEntity<JsonNode> response = platformExchange(HttpMethod.PUT,
                "/api/v1/platform/settings", Map.of("values", values), ownerToken);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void refundTimeoutAfterGatewaySuccessAndRetryNeverDoubleRefunds() {
        Session tenant = registerAndLogin("recovery-refund-timeout");
        saveProfile(tenant);
        JsonNode order = createOrder(tenant.token(), "STARTER", "MONTHLY");
        String orderId = order.get("orderId").asString();
        String gatewayOrderId = order.get("gatewayOrderId").asString();
        long total = order.get("totalPaise").asLong();
        String paymentId = "pay_timeout_" + suffix();
        PAYMENTS.put(paymentId, paymentMap(paymentId, gatewayOrderId, total, "captured"));
        String signature = BillingService.hmacHex(
                gatewayOrderId + "|" + paymentId, TEST_KEY_SECRET);
        ResponseEntity<JsonNode> verified = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + orderId + "/verify",
                Map.of("razorpayPaymentId", paymentId,
                        "razorpaySignature", signature,
                        "razorpayOrderId", gatewayOrderId), tenant.token());
        assertThat(verified.getStatusCode()).isEqualTo(HttpStatus.OK);
        UUID localPaymentId = UUID.fromString(verified.getBody().get("payment")
                .get("paymentId").asString());
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);

        // Gateway processes the refund, but the response is lost (timeout).
        FAIL_NEXT_REFUND_AFTER_SUCCESS.set(true);
        Map<String, Object> firstRefund = Map.of("paymentId", localPaymentId.toString(),
                "amountPaise", 20_000, "reason", "Timeout after success",
                "idempotencyKey", "REFUND-TIMEOUT-" + suffix());
        ResponseEntity<JsonNode> failed = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds", firstRefund, ownerToken);
        assertThat(failed.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(REFUNDS_BY_KEY).hasSize(1);
        assertThat(creditNotes(owner, tenant.tenantId())).isZero();
        assertThat(refundedPaise(owner, localPaymentId)).isZero();

        // Retry with the same request: the gateway returns the original refund
        // id and the database records exactly one credit note.
        ResponseEntity<JsonNode> retried = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds", firstRefund, ownerToken);
        assertThat(retried.getStatusCode()).isEqualTo(HttpStatus.OK);
        String firstGatewayRefundId = LAST_REFUND_ID.get(paymentId);
        assertThat(REFUNDS_BY_KEY).hasSize(1);
        assertThat(creditNotes(owner, tenant.tenantId())).isEqualTo(1);
        assertThat(refundedPaise(owner, localPaymentId)).isEqualTo(20_000);
        assertThat(retried.getBody().get("creditNote").get("gatewayRefundId").asString())
                .isEqualTo(firstGatewayRefundId);

        // A second timeout after success, then a webhook records the refund,
        // then the API retry returns that same credit note without a duplicate.
        String secondKey = "REFUND-TIMEOUT-2-" + suffix();
        FAIL_NEXT_REFUND_AFTER_SUCCESS.set(true);
        ResponseEntity<JsonNode> secondFailed = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds",
                Map.of("paymentId", localPaymentId.toString(), "amountPaise", 10_000,
                        "reason", "Second timeout", "idempotencyKey", secondKey),
                ownerToken);
        assertThat(secondFailed.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(REFUNDS_BY_KEY).hasSize(2);
        String secondGatewayRefundId = LAST_REFUND_ID.get(paymentId);
        String webhookBody = "{\"id\":\"evt_refund_timeout_" + suffix()
                + "\",\"event\":\"refund.processed\",\"payload\":{\"refund\":{\"entity\":"
                + "{\"id\":\"" + secondGatewayRefundId + "\",\"payment_id\":\"" + paymentId
                + "\",\"amount\":10000,\"status\":\"processed\"}}}}";
        ResponseEntity<JsonNode> webhook = postWebhook(webhookBody, sign(webhookBody));
        assertThat(webhook.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(creditNotes(owner, tenant.tenantId())).isEqualTo(2);
        assertThat(refundedPaise(owner, localPaymentId)).isEqualTo(30_000);

        ResponseEntity<JsonNode> secondRetried = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds",
                Map.of("paymentId", localPaymentId.toString(), "amountPaise", 10_000,
                        "reason", "Second timeout", "idempotencyKey", secondKey),
                ownerToken);
        assertThat(secondRetried.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(secondRetried.getBody().get("creditNote").get("gatewayRefundId").asString())
                .isEqualTo(secondGatewayRefundId);
        assertThat(REFUNDS_BY_KEY).hasSize(2);
        assertThat(creditNotes(owner, tenant.tenantId())).isEqualTo(2);
        assertThat(refundedPaise(owner, localPaymentId)).isEqualTo(30_000);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journals
                WHERE source_type = 'CREDIT_NOTE' AND tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(2);
        ResponseEntity<JsonNode> ledger = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/ledger?bookMode=DEMO", null, ownerToken);
        assertThat(ledger.getBody().get("trialBalance").get("balanced").asBoolean()).isTrue();
        assertThat(ledger.getBody().get("trialBalance").get("differencePaise").asLong()).isZero();
    }

    @Test
    void scheduledRecoveryCoversMissedCaptureRefundSettlementAndCrashMidEvent() {
        Session tenant = registerAndLogin("recovery-scheduled");
        saveProfile(tenant);
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);

        // 1. Missed capture: the order is paid at the gateway, no webhook arrives.
        JsonNode order = createOrder(tenant.token(), "STARTER", "MONTHLY");
        String orderId = order.get("orderId").asString();
        String gatewayOrderId = order.get("gatewayOrderId").asString();
        long total = order.get("totalPaise").asLong();
        String paymentId = "pay_recovery_" + suffix();
        PAYMENTS.put(paymentId, paymentMap(paymentId, gatewayOrderId, total, "captured"));
        JsonNode job = triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(job.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(owner.queryForObject(
                "SELECT order_status FROM polar_billing.billing_orders WHERE order_id = ?::uuid",
                String.class, orderId)).isEqualTo("PAID");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_invoices WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(1);

        // 2. Missed dashboard refund: the gateway has a processed refund but
        // the webhook never arrived. The scheduled job syncs it once.
        String missedRefundId = addGatewayRefund(paymentId, 20_000, "processed");
        JsonNode secondJob = triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(secondJob.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_credit_notes
                WHERE tenant_id = ? AND gateway_refund_id = ?
                """, Long.class, tenant.tenantId(), missedRefundId)).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT refunded_paise FROM polar_billing.billing_payments
                WHERE gateway_payment_id = ?
                """, Long.class, paymentId)).isEqualTo(20_000);
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_credit_notes
                WHERE tenant_id = ? AND gateway_refund_id = ?
                """, Long.class, tenant.tenantId(), missedRefundId)).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journals
                WHERE source_type = 'CREDIT_NOTE' AND tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(1);

        // 3. Crash mid-event: a row left in PROCESSING with an expired lease is
        // reclaimed and completed exactly once; a live lease is not stolen.
        UUID crashedId = eventService.enqueue("PAYMENT_CAPTURED",
                "CRASH-EVENT-" + suffix(), tenant.tenantId(), null, Map.of(), "DEMO");
        owner.update("""
                UPDATE polar_sys.billing_events
                SET event_status = 'PROCESSING', attempts = 1,
                    next_attempt_at = CURRENT_TIMESTAMP - INTERVAL '1 minute'
                WHERE event_id = ?
                """, crashedId);
        UUID liveId = eventService.enqueue("PAYMENT_CAPTURED",
                "LIVE-EVENT-" + suffix(), tenant.tenantId(), null, Map.of(), "DEMO");
        owner.update("""
                UPDATE polar_sys.billing_events
                SET event_status = 'PROCESSING', attempts = 1,
                    next_attempt_at = CURRENT_TIMESTAMP + INTERVAL '10 minutes'
                WHERE event_id = ?
                """, liveId);
        triggerJob(tenant, "BILLING_RECONCILE");
        Map<String, Object> crashed = owner.queryForMap(
                "SELECT event_status, attempts FROM polar_sys.billing_events WHERE event_id = ?",
                crashedId);
        assertThat(crashed.get("event_status")).isEqualTo("DONE");
        assertThat(((Number) crashed.get("attempts")).intValue()).isEqualTo(2);
        Map<String, Object> live = owner.queryForMap(
                "SELECT event_status, attempts FROM polar_sys.billing_events WHERE event_id = ?",
                liveId);
        assertThat(live.get("event_status")).isEqualTo("PROCESSING");
        assertThat(((Number) live.get("attempts")).intValue()).isEqualTo(1);

        // 4. Missed settlement: the scheduled platform step imports the gateway
        // settlement once and posts one balanced journal.
        String settlementId = "set_recovery_" + suffix();
        long epoch = Instant.now().getEpochSecond();
        String settlementJson = "{\"id\":\"" + settlementId + "\",\"amount\":98000,"
                + "\"fees\":2000,\"tax\":0,\"status\":\"processed\",\"created_at\":" + epoch
                + ",\"items\":[{\"payment_id\":\"" + paymentId
                + "\",\"amount\":100000,\"fees\":2000}]}";
        synchronized (SETTLEMENT_JSONS) {
            SETTLEMENT_JSONS.add(settlementJson);
        }
        scheduledJobTrigger.billingReconcile();
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_settlements
                WHERE gateway = 'RAZORPAY' AND gateway_settlement_id = ?
                """, Long.class, settlementId)).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_settlement_items i
                JOIN polar_billing.billing_settlements s ON s.settlement_id = i.settlement_id
                WHERE s.gateway_settlement_id = ? AND i.matched = TRUE
                """, Long.class, settlementId)).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journals
                WHERE source_type = 'SETTLEMENT' AND source_key LIKE ?
                """, Long.class, "%" + settlementId + "%")).isEqualTo(1);
        scheduledJobTrigger.billingReconcile();
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_settlements
                WHERE gateway = 'RAZORPAY' AND gateway_settlement_id = ?
                """, Long.class, settlementId)).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journals
                WHERE source_type = 'SETTLEMENT' AND source_key LIKE ?
                """, Long.class, "%" + settlementId + "%")).isEqualTo(1);
        ResponseEntity<JsonNode> ledger = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/ledger?bookMode=DEMO", null, ownerToken);
        assertThat(ledger.getBody().get("trialBalance").get("balanced").asBoolean()).isTrue();
        assertThat(ledger.getBody().get("trialBalance").get("differencePaise").asLong()).isZero();
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private long creditNotes(JdbcTemplate owner, UUID tenantId) {
        return owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_credit_notes WHERE tenant_id = ?
                """, Long.class, tenantId);
    }

    private long refundedPaise(JdbcTemplate owner, UUID paymentId) {
        return owner.queryForObject("""
                SELECT refunded_paise FROM polar_billing.billing_payments WHERE payment_id = ?
                """, Long.class, paymentId);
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

    private JsonNode createOrder(String token, String planCode, String cycle) {
        ResponseEntity<JsonNode> response = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", planCode, "billingCycle", cycle), token);
        assertThat(response.getStatusCode()).as("create billing order")
                .isEqualTo(HttpStatus.CREATED);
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

    private static Map<String, Object> paymentMap(String paymentId, String gatewayOrderId,
                                                  long amount, String status) {
        Map<String, Object> payment = new LinkedHashMap<>();
        payment.put("id", paymentId);
        payment.put("order_id", gatewayOrderId);
        payment.put("amount", amount);
        payment.put("status", status);
        return payment;
    }

    private static String suffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private static String addGatewayRefund(String gatewayPaymentId, long amount, String status) {
        String refundId = "rfnd_missed_" + REFUND_COUNTER.incrementAndGet();
        String json = "{\"id\":\"" + refundId + "\",\"payment_id\":\"" + gatewayPaymentId
                + "\",\"amount\":" + amount + ",\"status\":\"" + status + "\"}";
        REFUND_JSONS_BY_PAYMENT
                .computeIfAbsent(gatewayPaymentId, key -> new ArrayList<>())
                .add(json);
        LAST_REFUND_ID.put(gatewayPaymentId, refundId);
        return refundId;
    }

    private static HttpServer startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/v1/orders/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                if ("GET".equals(exchange.getRequestMethod()) && path.endsWith("/payments")) {
                    String orderId = path.substring("/v1/orders/".length(),
                            path.length() - "/payments".length());
                    StringBuilder items = new StringBuilder();
                    for (Map<String, Object> payment : PAYMENTS.values()) {
                        if (orderId.equals(payment.get("order_id"))) {
                            if (items.length() > 0) {
                                items.append(',');
                            }
                            items.append(paymentJson(payment));
                        }
                    }
                    respond(exchange, 200, "{\"items\":[" + items + "]}");
                    return;
                }
                respond(exchange, 404, "{\"error\":\"not_found\"}");
            });
            server.createContext("/v1/orders", exchange -> {
                String body = new String(exchange.getRequestBody().readAllBytes(),
                        StandardCharsets.UTF_8);
                Matcher matcher = Pattern.compile("\"amount\":\\s*(\\d+)").matcher(body);
                long amount = matcher.find() ? Long.parseLong(matcher.group(1)) : 0L;
                String id = "order_stub_" + ORDER_COUNTER.incrementAndGet();
                ORDER_AMOUNTS.put(id, amount);
                respond(exchange, 200, "{\"id\":\"" + id + "\",\"amount\":" + amount + "}");
            });
            server.createContext("/v1/payments/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                String method = exchange.getRequestMethod();
                if ("POST".equals(method) && path.endsWith("/refund")) {
                    String paymentId = path.substring("/v1/payments/".length(),
                            path.length() - "/refund".length());
                    String body = new String(exchange.getRequestBody().readAllBytes(),
                            StandardCharsets.UTF_8);
                    Matcher matcher = Pattern.compile("\"amount\":\\s*(\\d+)").matcher(body);
                    long amount = matcher.find() ? Long.parseLong(matcher.group(1)) : 0L;
                    String key = exchange.getRequestHeaders().getFirst(
                            "X-Razorpay-Idempotency-Key");
                    if (key == null || key.isBlank()) {
                        key = paymentId + ":" + amount;
                    }
                    final String idemKey = key;
                    String refundId;
                    synchronized (REFUNDS_BY_KEY) {
                        refundId = REFUNDS_BY_KEY.get(idemKey);
                        if (refundId == null) {
                            refundId = "rfnd_stub_" + REFUND_COUNTER.incrementAndGet();
                            REFUNDS_BY_KEY.put(idemKey, refundId);
                            String json = "{\"id\":\"" + refundId + "\",\"payment_id\":\""
                                    + paymentId + "\",\"amount\":" + amount
                                    + ",\"status\":\"processed\"}";
                            REFUND_JSONS_BY_PAYMENT
                                    .computeIfAbsent(paymentId, k -> new ArrayList<>())
                                    .add(json);
                            LAST_REFUND_ID.put(paymentId, refundId);
                        }
                    }
                    if (FAIL_NEXT_REFUND_AFTER_SUCCESS.getAndSet(false)) {
                        // The refund already exists at the gateway; the caller
                        // does not receive the response and sees a failure.
                        exchange.sendResponseHeaders(503, -1);
                        exchange.close();
                        return;
                    }
                    respond(exchange, 200, "{\"id\":\"" + refundId + "\"}");
                    return;
                }
                if ("GET".equals(method) && path.endsWith("/refunds")) {
                    String paymentId = path.substring("/v1/payments/".length(),
                            path.length() - "/refunds".length());
                    List<String> refunds = REFUND_JSONS_BY_PAYMENT.getOrDefault(
                            paymentId, List.of());
                    respond(exchange, 200, "{\"items\":[" + String.join(",", refunds) + "]}");
                    return;
                }
                String paymentId = path.substring("/v1/payments/".length());
                Map<String, Object> payment = PAYMENTS.get(paymentId);
                if (payment == null) {
                    respond(exchange, 404, "{\"error\":\"not_found\"}");
                    return;
                }
                respond(exchange, 200, paymentJson(payment));
            });
            server.createContext("/v1/settlements", exchange -> {
                synchronized (SETTLEMENT_JSONS) {
                    respond(exchange, 200,
                            "{\"items\":[" + String.join(",", SETTLEMENT_JSONS) + "]}");
                }
            });
            server.setExecutor(Executors.newCachedThreadPool(runnable -> {
                Thread thread = new Thread(runnable, "razorpay-recovery-stub");
                thread.setDaemon(true);
                return thread;
            }));
            server.start();
            return server;
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to start Razorpay stub server", ex);
        }
    }

    private static String paymentJson(Map<String, Object> payment) {
        return "{\"id\":\"" + payment.get("id") + "\",\"order_id\":\""
                + payment.get("order_id") + "\",\"amount\":" + payment.get("amount")
                + ",\"status\":\"" + payment.get("status") + "\"}";
    }

    private static void respond(HttpExchange exchange, int status, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
