package com.polar.hrms.billing;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Razorpay test-mode coverage with a local stub gateway: rzp_test_ keys enable
 * Checkout without billing.settings_confirmed or CA/supplier details, orders
 * and documents are marked TEST, TEST serials stay out of the real invoice
 * sequence, MRR and the GST register, and checkout verification and
 * reconciliation activate a plan without any webhook.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class BillingTestModeIT extends Phase9ITSupport {

    private static final String TEST_KEY_ID = "rzp_test_stubkey";
    private static final String TEST_KEY_SECRET = "rzp_test_stub_secret_0123456789";
    private static final String WEBHOOK_SECRET = "test_razorpay_webhook_secret";

    private static final AtomicInteger ORDER_COUNTER = new AtomicInteger();
    private static final Map<String, Long> ORDER_AMOUNTS = new ConcurrentHashMap<>();
    private static final Map<String, Map<String, Object>> PAYMENTS = new ConcurrentHashMap<>();
    private static final HttpServer STUB = startStub();
    private static final int STUB_PORT = STUB.getAddress().getPort();

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
        registry.add("app.billing.razorpay-key-id", () -> TEST_KEY_ID);
        registry.add("app.billing.razorpay-key-secret", () -> TEST_KEY_SECRET);
        registry.add("app.billing.razorpay-webhook-secret", () -> WEBHOOK_SECRET);
        registry.add("app.billing.razorpay-api-base",
                () -> "http://127.0.0.1:" + STUB_PORT + "/v1");
    }

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    private String ownerToken;

    @BeforeEach
    void resetBillingSettings() {
        ownerToken = platformAdminToken();
        PAYMENTS.clear();
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("billing.gst_rate_percent", 18);
        values.put("billing.sac_code", "");
        values.put("billing.supplier_legal_name", "");
        values.put("billing.supplier_address", "");
        values.put("billing.supplier_state", "");
        values.put("billing.supplier_gstin", "");
        values.put("billing.invoice_prefix", "INV");
        values.put("billing.settings_confirmed", false);
        ResponseEntity<JsonNode> response = platformExchange(HttpMethod.PUT,
                "/api/v1/platform/settings", Map.of("values", values), ownerToken);
        assertThat(response.getStatusCode()).as("reset billing settings")
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void testKeysEnableCheckoutWithoutConfirmedSettingsAndMarkTestDocuments() {
        Session tenant = registerAndLogin("bill-testmode");
        saveProfile(tenant.token(), tenant.slug());

        ResponseEntity<JsonNode> config = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/config", null, tenant.token());
        assertThat(config.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(config.getBody().get("gatewayMode").asString()).isEqualTo("RAZORPAY");
        assertThat(config.getBody().get("testMode").asBoolean()).isTrue();
        assertThat(config.getBody().get("razorpayConfigured").asBoolean()).isTrue();
        assertThat(config.getBody().get("settingsConfirmed").asBoolean()).isFalse();
        assertThat(config.getBody().get("livePaymentsEnabled").asBoolean()).isFalse();

        ResponseEntity<JsonNode> quote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), tenant.token());
        assertThat(quote.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(quote.getBody().get("gatewayMode").asString()).isEqualTo("RAZORPAY");
        assertThat(quote.getBody().get("testMode").asBoolean()).isTrue();
        assertThat(quote.getBody().get("taxApplied").asBoolean()).isFalse();
        assertThat(quote.getBody().get("totalPaise").asLong()).isEqualTo(149_900);

        JsonNode order = createOrder(tenant.token(), "STARTER", "MONTHLY");
        assertThat(order.get("gateway").asString()).isEqualTo("RAZORPAY");
        assertThat(order.get("testMode").asBoolean()).isTrue();
        assertThat(order.get("razorpayKeyId").asString()).isEqualTo(TEST_KEY_ID);
        String orderId = order.get("orderId").asString();
        String gatewayOrderId = order.get("gatewayOrderId").asString();
        long total = order.get("totalPaise").asLong();
        assertThat(gatewayOrderId).startsWith("order_stub_");

        // Checkout verification activates the plan without any webhook.
        Long testInvoiceBefore = new JdbcTemplateHolder(ownerJdbcTemplate(POSTGRES))
                .query("SELECT next_serial FROM polar_sys.billing_document_sequences"
                        + " WHERE doc_type = 'DEMO_INVOICE'", Long.class);
        String paymentId = "pay_test_verify";
        PAYMENTS.put(paymentId, paymentMap(paymentId, gatewayOrderId, total, "captured"));
        String signature = BillingService.hmacHex(
                gatewayOrderId + "|" + paymentId, TEST_KEY_SECRET);
        ResponseEntity<JsonNode> verified = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + orderId + "/verify",
                Map.of("razorpayPaymentId", paymentId,
                        "razorpaySignature", signature,
                        "razorpayOrderId", gatewayOrderId),
                tenant.token());
        assertThat(verified.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(verified.getBody().get("activated").asBoolean()).isTrue();
        assertThat(verified.getBody().get("subscriptionStatus").asString())
                .isEqualTo("ACTIVE");
        JsonNode invoice = verified.getBody().get("invoice");
        String invoiceNumber = invoice.get("invoiceNumber").asString();
        assertThat(invoice.get("testMode").asBoolean()).isTrue();
        assertThat(invoiceNumber).startsWith("INV").hasSizeLessThanOrEqualTo(16);
        assertThat(invoice.get("documentTitle").asString())
                .isEqualTo("DEMO - NOT A TAX INVOICE");
        UUID paymentUuid = UUID.fromString(verified.getBody().get("payment")
                .get("paymentId").asString());

        // DEMO documents use the separate DEMO sequence only; the LIVE INVOICE
        // sequence is untouched.
        JdbcTemplateHolder jdbc = new JdbcTemplateHolder(ownerJdbcTemplate(POSTGRES));
        assertThat(jdbc.query("SELECT next_serial FROM polar_sys.billing_document_sequences"
                + " WHERE doc_type = 'DEMO_INVOICE'", Long.class))
                .isEqualTo(testInvoiceBefore == null ? 2L : testInvoiceBefore + 1);
        assertThat(jdbc.query("SELECT next_serial FROM polar_sys.billing_document_sequences"
                + " WHERE doc_type = 'INVOICE'", Long.class)).isNull();
        assertThat(jdbc.query("SELECT next_serial FROM polar_sys.billing_document_sequences"
                + " WHERE doc_type = 'TEST_INVOICE'", Long.class)).isNull();
        assertThat(jdbc.query("SELECT test_mode FROM polar_tenant.tenant_subscriptions"
                + " WHERE tenant_id = ? AND is_deleted = FALSE", Boolean.class, tenant.tenantId()))
                .isTrue();

        // Test subscription is out of MRR and the GST register.
        ResponseEntity<JsonNode> summary = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/summary", null, ownerToken);
        assertThat(summary.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(summary.getBody().get("mrr").decimalValue())
                .isEqualByComparingTo("0");
        assertThat(summary.getBody().get("activeCount").asLong()).isZero();
        HttpHeaders csvHeaders = new HttpHeaders();
        csvHeaders.setBearerAuth(ownerToken);
        ResponseEntity<String> register = restTemplate.exchange(
                "/api/v1/platform/billing/gst-register",
                HttpMethod.GET, new HttpEntity<>(csvHeaders), String.class);
        assertThat(register.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(register.getBody())
                .contains("documentType,documentNumber")
                .doesNotContain(invoiceNumber)
                .doesNotContain("TEST");

        // A refund on a test payment produces a marked TEST credit note that is
        // also kept out of the GST register.
        Long testCreditBefore = jdbc.query("SELECT next_serial FROM"
                + " polar_sys.billing_document_sequences WHERE doc_type = 'DEMO_CREDIT_NOTE'",
                Long.class);
        ResponseEntity<JsonNode> refund = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds",
                Map.of("paymentId", paymentUuid.toString(),
                        "amountPaise", 50_000, "reason", "Test refund"),
                ownerToken);
        assertThat(refund.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(refund.getBody().get("creditNote").get("testMode").asBoolean()).isTrue();
        assertThat(refund.getBody().get("creditNote").get("documentTitle").asString())
                .isEqualTo("DEMO - NOT A TAX INVOICE");
        assertThat(refund.getBody().get("creditNote").get("creditNoteNumber").asString())
                .startsWith("CRN").hasSizeLessThanOrEqualTo(16);
        ResponseEntity<String> registerAfterRefund = restTemplate.exchange(
                "/api/v1/platform/billing/gst-register",
                HttpMethod.GET, new HttpEntity<>(csvHeaders), String.class);
        assertThat(registerAfterRefund.getBody()).doesNotContain("CREDIT_NOTE");
        assertThat(jdbc.query("SELECT next_serial FROM polar_sys.billing_document_sequences"
                + " WHERE doc_type = 'DEMO_CREDIT_NOTE'", Long.class))
                .isEqualTo(testCreditBefore == null ? 2L : testCreditBefore + 1);
        assertThat(jdbc.query("SELECT next_serial FROM polar_sys.billing_document_sequences"
                + " WHERE doc_type = 'CREDIT_NOTE'", Long.class)).isNull();
    }

    @Test
    void reconcileActivatesCapturedTestOrderWithoutWebhook() {
        Session tenant = registerAndLogin("bill-reconcile");
        saveProfile(tenant.token(), tenant.slug());
        JsonNode order = createOrder(tenant.token(), "STARTER", "MONTHLY");
        String orderId = order.get("orderId").asString();
        String gatewayOrderId = order.get("gatewayOrderId").asString();
        long total = order.get("totalPaise").asLong();
        String paymentId = "pay_test_reconcile";
        PAYMENTS.put(paymentId, paymentMap(paymentId, gatewayOrderId, total, "captured"));

        ResponseEntity<JsonNode> reconcile = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/reconcile", Map.of("orderId", orderId), ownerToken);
        assertThat(reconcile.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reconcile.getBody().get("razorpayConfigured").asBoolean()).isTrue();
        assertThat(reconcile.getBody().get("checked").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(reconcile.getBody().get("activated").asInt()).isGreaterThanOrEqualTo(1);

        ResponseEntity<JsonNode> status = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(status.getBody().get("status").asString()).isEqualTo("ACTIVE");
        ResponseEntity<JsonNode> invoices = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/invoices", null, tenant.token());
        assertThat(invoices.getBody().size()).isEqualTo(1);
        assertThat(invoices.getBody().get(0).get("testMode").asBoolean()).isTrue();
        assertThat(invoices.getBody().get(0).get("invoiceNumber").asString())
                .startsWith("INV");
    }

    @Test
    void reconcileRejectsCapturedPaymentWithWrongAmount() {
        Session tenant = registerAndLogin("bill-reconcile-amount");
        saveProfile(tenant.token(), tenant.slug());
        JsonNode order = createOrder(tenant.token(), "STARTER", "MONTHLY");
        String orderId = order.get("orderId").asString();
        String gatewayOrderId = order.get("gatewayOrderId").asString();
        long total = order.get("totalPaise").asLong();
        String paymentId = "pay_test_wrong_amount";
        PAYMENTS.put(paymentId, paymentMap(paymentId, gatewayOrderId, total - 100, "captured"));

        ResponseEntity<JsonNode> reconcile = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/reconcile", Map.of("orderId", orderId), ownerToken);
        assertThat(reconcile.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reconcile.getBody().get("checked").asInt()).isEqualTo(1);
        assertThat(reconcile.getBody().get("activated").asInt()).isZero();
        assertThat(orderStatus(orderId)).isEqualTo("PENDING");
        ResponseEntity<JsonNode> invoices = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/invoices", null, tenant.token());
        assertThat(invoices.getBody().size()).isZero();
    }

    @Test
    void scheduledReconcileJobActivatesCapturedTestOrderWithoutWebhook() {
        Session tenant = registerAndLogin("bill-job-reconcile");
        saveProfile(tenant.token(), tenant.slug());
        JsonNode order = createOrder(tenant.token(), "STARTER", "MONTHLY");
        String gatewayOrderId = order.get("gatewayOrderId").asString();
        long total = order.get("totalPaise").asLong();
        String paymentId = "pay_job_reconcile";
        PAYMENTS.put(paymentId, paymentMap(paymentId, gatewayOrderId, total, "captured"));

        JsonNode job = triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(job.get("status").asString()).isEqualTo("COMPLETED");
        ResponseEntity<JsonNode> status = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(status.getBody().get("status").asString()).isEqualTo("ACTIVE");
        ResponseEntity<JsonNode> invoices = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/invoices", null, tenant.token());
        assertThat(invoices.getBody().size()).isEqualTo(1);
        assertThat(invoices.getBody().get(0).get("invoiceNumber").asString())
                .startsWith("INV");
    }

    @Test
    void webhookProcessesOrderPaidPaymentFailedAndIgnoresOtherEvents() {
        Session tenant = registerAndLogin("bill-webhook");
        saveProfile(tenant.token(), tenant.slug());
        JsonNode order = createOrder(tenant.token(), "STARTER", "MONTHLY");
        String orderId = order.get("orderId").asString();
        String gatewayOrderId = order.get("gatewayOrderId").asString();
        long total = order.get("totalPaise").asLong();

        // Unsupported event: acknowledged and ignored, no login required.
        String unsupported = "{\"id\":\"evt_unsupported_1\",\"event\":\"payment.authorized\","
                + "\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_other_1\","
                + "\"order_id\":\"" + gatewayOrderId + "\",\"amount\":" + total + "}}}}";
        ResponseEntity<JsonNode> ignored = postWebhook(unsupported, sign(unsupported));
        assertThat(ignored.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ignored.getBody().get("status").asString()).isEqualTo("IGNORED");
        assertThat(orderStatus(orderId)).isEqualTo("PENDING");

        // Forged signature is rejected over the raw body before JSON parsing.
        String orderPaid = "{\"id\":\"evt_order_paid_1\",\"event\":\"order.paid\","
                + "\"payload\":{\"order\":{\"entity\":{\"id\":\"" + gatewayOrderId
                + "\",\"amount\":" + total + ",\"status\":\"paid\"}}}}";
        ResponseEntity<JsonNode> forged = postWebhook(orderPaid, "0000000000000000");
        assertThat(forged.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(forged.getBody().get("code").asString()).isEqualTo("INVALID_SIGNATURE");
        assertThat(orderStatus(orderId)).isEqualTo("PENDING");

        // order.paid activates the plan and issues a TEST invoice without any
        // verification call or payment.captured event.
        ResponseEntity<JsonNode> processed = postWebhook(orderPaid, sign(orderPaid));
        assertThat(processed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(processed.getBody().get("status").asString()).isEqualTo("PROCESSED");
        assertThat(orderStatus(orderId)).isEqualTo("PAID");
        ResponseEntity<JsonNode> status = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(status.getBody().get("status").asString()).isEqualTo("ACTIVE");
        ResponseEntity<JsonNode> invoices = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/invoices", null, tenant.token());
        assertThat(invoices.getBody().size()).isEqualTo(1);
        assertThat(invoices.getBody().get(0).get("testMode").asBoolean()).isTrue();
        assertThat(invoices.getBody().get(0).get("invoiceNumber").asString())
                .startsWith("INV");

        // Duplicate event id is ignored.
        ResponseEntity<JsonNode> duplicate = postWebhook(orderPaid, sign(orderPaid));
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(duplicate.getBody().get("status").asString()).isEqualTo("DUPLICATE");

        // Out-of-order payment.captured after order.paid is ignored too.
        String lateCaptured = "{\"id\":\"evt_late_capture_1\",\"event\":\"payment.captured\","
                + "\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_late_1\","
                + "\"order_id\":\"" + gatewayOrderId + "\",\"amount\":" + total + "}}}}";
        ResponseEntity<JsonNode> late = postWebhook(lateCaptured, sign(lateCaptured));
        assertThat(late.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(late.getBody().get("status").asString()).isEqualTo("IGNORED");

        // Out-of-order payment.failed after payment does not undo the order or
        // issue a failure audit.
        String lateFailed = "{\"id\":\"evt_late_failed_1\",\"event\":\"payment.failed\","
                + "\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_fail_1\","
                + "\"order_id\":\"" + gatewayOrderId + "\",\"amount\":" + total + "}}}}";
        ResponseEntity<JsonNode> staleFailed = postWebhook(lateFailed, sign(lateFailed));
        assertThat(staleFailed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(staleFailed.getBody().get("status").asString()).isEqualTo("IGNORED");
        assertThat(orderStatus(orderId)).isEqualTo("PAID");
        assertThat(exchange(HttpMethod.GET, "/api/v1/tenant/billing/invoices", null,
                tenant.token()).getBody().size()).isEqualTo(1);
    }

    private String orderStatus(String orderId) {
        return new JdbcTemplateHolder(ownerJdbcTemplate(POSTGRES)).query(
                "SELECT order_status FROM polar_billing.billing_orders WHERE order_id = ?::uuid",
                String.class, orderId);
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

    private void saveProfile(String token, String slug) {
        Map<String, Object> body = new HashMap<>();
        body.put("legalName", "Tenant Legal " + slug);
        body.put("address", "42 Tenant Road, Bengaluru");
        body.put("state", "Karnataka");
        ResponseEntity<JsonNode> response = exchange(HttpMethod.PUT,
                "/api/v1/tenant/billing/profile", body, token);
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

    private static Map<String, Object> paymentMap(String paymentId, String gatewayOrderId,
                                                  long amount, String status) {
        Map<String, Object> payment = new LinkedHashMap<>();
        payment.put("id", paymentId);
        payment.put("order_id", gatewayOrderId);
        payment.put("amount", amount);
        payment.put("status", status);
        return payment;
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
                if ("POST".equals(exchange.getRequestMethod()) && path.endsWith("/refund")) {
                    respond(exchange, 200, "{\"id\":\"rfnd_stub\"}");
                    return;
                }
                if ("GET".equals(exchange.getRequestMethod()) && path.endsWith("/refunds")) {
                    respond(exchange, 200, "{\"items\":[]}");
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
            server.setExecutor(Executors.newCachedThreadPool(runnable -> {
                Thread thread = new Thread(runnable, "razorpay-stub");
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

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private record JdbcTemplateHolder(org.springframework.jdbc.core.JdbcTemplate jdbc) {
        <T> T query(String sql, Class<T> type) {
            var rows = jdbc.queryForList(sql, type);
            return rows.isEmpty() ? null : rows.get(0);
        }

        <T> T query(String sql, Class<T> type, Object... args) {
            var rows = jdbc.queryForList(sql, type, args);
            return rows.isEmpty() ? null : rows.get(0);
        }
    }
}
