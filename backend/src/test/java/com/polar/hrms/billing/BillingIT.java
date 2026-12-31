package com.polar.hrms.billing;

import com.polar.hrms.audit.Phase9ITSupport;
import com.polar.hrms.support.PlatformAuthTestHelper;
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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Part A billing integration coverage on a real PostgreSQL container:
 * simulated signed payment, duplicate/forged/out-of-order webhooks, amount
 * tampering, concurrent invoice numbering, cross-tenant access, role matrix,
 * offline payment with TDS, refund step-up with credit note, GST register,
 * MRR, lock/unlock grace and retention of records.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class BillingIT extends Phase9ITSupport {

    private static final String WEBHOOK_SECRET = "test_razorpay_webhook_secret";
    private static final String SUPPLIER_GSTIN = "29ABCDE1234F1ZW";
    private static final String RECIPIENT_GSTIN = "27ABCDE1234F1Z0";

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
        registry.add("app.billing.razorpay-webhook-secret", () -> WEBHOOK_SECRET);
        registry.add("app.billing.razorpay-key-id", () -> "rzp_test_key_placeholder");
        registry.add("app.billing.razorpay-key-secret", () -> "");
        // BillingIT explicitly opts in to the simulated flow for its payment
        // tests. The default (simulation disabled) is covered by
        // BillingSimulationDisabledIT.
        registry.add("app.billing.simulation-enabled", () -> "true");
        registry.add("app.billing.simulated-secret",
                () -> "test-simulated-secret-0123456789");
    }

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    private String ownerToken;

    @BeforeEach
    void resetBillingSettings() {
        ownerToken = platformAdminToken();
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("billing.gst_rate_percent", 18);
        values.put("billing.sac_code", "998314");
        values.put("billing.supplier_legal_name", "Polar Technologies Pvt Ltd");
        values.put("billing.supplier_address", "1 Test Street, Bengaluru 560001");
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
    void taxedPaymentActivatesOnceIssuesImmutableSerialInvoiceAndPdf() {
        configureSupplier(true, false);
        Session tenant = registerAndLogin("bill-tax");
        saveProfile(tenant, "Karnataka", RECIPIENT_GSTIN);

        ResponseEntity<JsonNode> config = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/config", null, tenant.token());
        assertThat(config.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(config.getBody().get("taxEnabled").asBoolean()).isTrue();
        assertThat(config.getBody().get("livePaymentsEnabled").asBoolean()).isFalse();
        assertThat(config.getBody().get("gatewayMode").asString()).isEqualTo("SIMULATED");

        ResponseEntity<JsonNode> quote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), tenant.token());
        assertThat(quote.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(quote.getBody().get("baseAmountPaise").asLong()).isEqualTo(149_900);
        assertThat(quote.getBody().get("taxablePaise").asLong()).isEqualTo(149_900);
        assertThat(quote.getBody().get("cgstPaise").asLong()).isEqualTo(13_491);
        assertThat(quote.getBody().get("sgstPaise").asLong()).isEqualTo(13_491);
        assertThat(quote.getBody().get("totalPaise").asLong()).isEqualTo(176_882);
        assertThat(quote.getBody().get("documentTitle").asString())
                .isEqualTo("DEMO - NOT A TAX INVOICE");

        // Amount tampering is rejected: the server sets every amount.
        ResponseEntity<JsonNode> tampered = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY",
                        "amountPaise", 1), tenant.token());
        assertThat(tampered.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tampered.getBody().get("code").asString()).isEqualTo("AMOUNT_MISMATCH");

        JsonNode order = createOrder(tenant, "STARTER", "MONTHLY");
        UUID orderId = UUID.fromString(order.get("orderId").asString());
        assertThat(order.get("gateway").asString()).isEqualTo("SIMULATED");
        assertThat(order.get("totalPaise").asLong()).isEqualTo(176_882);

        // Forged signature is rejected and the order stays pending.
        ResponseEntity<JsonNode> forged = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + orderId + "/verify",
                Map.of("razorpayPaymentId", "pay_forged",
                        "razorpaySignature", "deadbeef"), tenant.token());
        assertThat(forged.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(forged.getBody().get("code").asString()).isEqualTo("INVALID_SIGNATURE");

        ResponseEntity<JsonNode> paid = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + orderId + "/simulate", null, tenant.token());
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(paid.getBody().get("activated").asBoolean()).isTrue();
        assertThat(paid.getBody().get("subscriptionStatus").asString()).isEqualTo("ACTIVE");
        assertThat(paid.getBody().get("planCode").asString()).isEqualTo("STARTER");
        JsonNode invoice = paid.getBody().get("invoice");
        String invoiceNumber = invoice.get("invoiceNumber").asString();
        assertThat(invoiceNumber).hasSizeLessThanOrEqualTo(16);
        assertThat(invoice.get("documentTitle").asString())
                .isEqualTo("DEMO - NOT A TAX INVOICE");
        assertThat(invoice.get("taxApplied").asBoolean()).isTrue();
        assertThat(invoice.get("totalPaise").asLong()).isEqualTo(176_882);
        assertThat(invoice.get("authorisedSignatory").asString()).isNotBlank();
        String invoiceId = invoice.get("invoiceId").asString();

        // A paid order activates exactly once; duplicates do not add rows.
        ResponseEntity<JsonNode> again = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + orderId + "/simulate", null, tenant.token());
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(again.getBody().get("activated").asBoolean()).isFalse();
        assertThat(again.getBody().get("invoice").get("invoiceId").asString())
                .isEqualTo(invoiceId);
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_payments WHERE order_id = ?
                """, Long.class, orderId)).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_invoices WHERE order_id = ?
                """, Long.class, orderId)).isEqualTo(1);

        // Subscription is active and unlocked.
        ResponseEntity<JsonNode> status = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(status.getBody().get("locked").asBoolean()).isFalse();
        assertThat(status.getBody().get("status").asString()).isEqualTo("ACTIVE");

        // Invoices are immutable in the database.
        assertThatThrownBy(() -> owner.update(
                "UPDATE polar_billing.billing_invoices SET total_paise = 1 WHERE invoice_id = ?",
                UUID.fromString(invoiceId)))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);

        // PDF download contains the Rule 46 particulars and signature field.
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tenant.token());
        ResponseEntity<byte[]> pdf = restTemplate.exchange(
                "/api/v1/tenant/billing/invoices/" + invoiceId + "/pdf",
                HttpMethod.GET, new HttpEntity<>(headers), byte[].class);
        assertThat(pdf.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(pdf.getHeaders().getContentType().toString()).contains("application/pdf");
        String pdfText = new String(pdf.getBody(), StandardCharsets.ISO_8859_1);
        assertThat(pdfText).startsWith("%PDF")
                .contains("DEMO - NOT A TAX INVOICE").contains(invoiceNumber)
                .contains("Authorised signature");

        // Renewal quote starts at the current period end and continues the
        // gapless serial sequence.
        ResponseEntity<JsonNode> renewalQuote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), tenant.token());
        assertThat(renewalQuote.getBody().get("orderKind").asString()).isEqualTo("RENEWAL");
        JsonNode renewalOrder = createOrder(tenant, "STARTER", "MONTHLY");
        ResponseEntity<JsonNode> renewalPaid = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + renewalOrder.get("orderId").asString()
                        + "/simulate", null, tenant.token());
        String secondNumber = renewalPaid.getBody().get("invoice").get("invoiceNumber").asString();
        long firstSerial = Long.parseLong(invoiceNumber.substring(invoiceNumber.length() - 8));
        assertThat(secondNumber).isEqualTo(invoiceNumber.substring(0, invoiceNumber.length() - 8)
                + String.format("%08d", firstSerial + 1));

        // Audit trail carries payment and invoice events.
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                 WHERE tenant_id = ? AND action IN
                   ('BILLING_PAYMENT_CAPTURED', 'BILLING_INVOICE_ISSUED')
                """, Long.class, tenant.tenantId())).isEqualTo(4);
    }

    @Test
    void interStateChargesIgstAndMissingSupplierGstinChargesNoTax() {
        configureSupplier(true, false);
        Session otherState = registerAndLogin("bill-igst");
        saveProfile(otherState, "Maharashtra", RECIPIENT_GSTIN);
        ResponseEntity<JsonNode> igstQuote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", "STARTER", "billingCycle", "ANNUAL"), otherState.token());
        assertThat(igstQuote.getStatusCode()).isEqualTo(HttpStatus.OK);
        // Annual STARTER = 14990 rupees = 1,499,000 paise; 18% IGST = 269,820.
        assertThat(igstQuote.getBody().get("baseAmountPaise").asLong()).isEqualTo(1_499_000);
        assertThat(igstQuote.getBody().get("cgstPaise").asLong()).isZero();
        assertThat(igstQuote.getBody().get("sgstPaise").asLong()).isZero();
        assertThat(igstQuote.getBody().get("igstPaise").asLong()).isEqualTo(269_820);
        assertThat(igstQuote.getBody().get("totalPaise").asLong()).isEqualTo(1_768_820);
        JsonNode order = createOrder(otherState, "STARTER", "ANNUAL");
        ResponseEntity<JsonNode> paid = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + order.get("orderId").asString() + "/simulate",
                null, otherState.token());
        assertThat(paid.getBody().get("invoice").get("igstPaise").asLong()).isEqualTo(269_820);
        assertThat(paid.getBody().get("invoice").get("documentTitle").asString())
                .isEqualTo("DEMO - NOT A TAX INVOICE");

        // No supplier GSTIN: no tax and the document is not a Tax Invoice.
        configureSupplier(false, false);
        Session noTax = registerAndLogin("bill-notax");
        saveProfile(noTax, "Karnataka", null);
        ResponseEntity<JsonNode> quote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), noTax.token());
        assertThat(quote.getBody().get("taxApplied").asBoolean()).isFalse();
        assertThat(quote.getBody().get("totalPaise").asLong()).isEqualTo(149_900);
        assertThat(quote.getBody().get("documentTitle").asString())
                .isEqualTo("DEMO - NOT A TAX INVOICE");
        JsonNode orderNoTax = createOrder(noTax, "STARTER", "MONTHLY");
        ResponseEntity<JsonNode> paidNoTax = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + orderNoTax.get("orderId").asString()
                        + "/simulate", null, noTax.token());
        JsonNode invoice = paidNoTax.getBody().get("invoice");
        assertThat(invoice.get("documentTitle").asString())
                .isEqualTo("DEMO - NOT A TAX INVOICE");
        assertThat(invoice.get("taxApplied").asBoolean()).isFalse();
        assertThat(invoice.get("cgstPaise").asLong()).isZero();
        assertThat(invoice.get("totalPaise").asLong()).isEqualTo(149_900);
    }

    @Test
    void webhookHmacDedupeOutOfOrderAndAmountTampering() {
        Session tenant = registerAndLogin("bill-hook");
        saveProfile(tenant, "Karnataka", null);
        JsonNode order = createOrder(tenant, "STARTER", "MONTHLY");
        String gatewayOrderId = order.get("gatewayOrderId").asString();
        long total = order.get("totalPaise").asLong();
        assertThat(total).isEqualTo(149_900);

        String captured = webhookPayload("evt_capture_1", "payment.captured",
                "pay_hook_1", gatewayOrderId, total);
        // Forged signature: rejected before any JSON processing.
        ResponseEntity<JsonNode> forged = postWebhook(captured, "0000000000000000");
        assertThat(forged.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(forged.getBody().get("code").asString()).isEqualTo("INVALID_SIGNATURE");

        // Valid signed webhook captures payment and activates once.
        ResponseEntity<JsonNode> processed = postWebhook(captured, sign(captured));
        assertThat(processed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(processed.getBody().get("status").asString()).isEqualTo("PROCESSED");

        // Duplicate delivery with the same event ID is ignored.
        ResponseEntity<JsonNode> duplicate = postWebhook(captured, sign(captured));
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(duplicate.getBody().get("status").asString()).isEqualTo("DUPLICATE");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_payments WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_invoices WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(1);

        // Out-of-order: an earlier failed event arriving after capture is ignored.
        String staleFailed = webhookPayload("evt_failed_0", "payment.failed",
                "pay_hook_1", gatewayOrderId, total);
        ResponseEntity<JsonNode> stale = postWebhook(staleFailed, sign(staleFailed));
        assertThat(stale.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(stale.getBody().get("status").asString()).isEqualTo("IGNORED");
        assertThat(owner.queryForObject("""
                SELECT order_status FROM polar_billing.billing_orders WHERE order_id = ?
                """, String.class, UUID.fromString(order.get("orderId").asString())))
                .isEqualTo("PAID");

        // A failed event before capture does not cancel the order; capture then
        // succeeds, and a duplicate capture event is ignored.
        JsonNode second = createOrder(tenant, "STARTER", "MONTHLY");
        String secondGatewayOrder = second.get("gatewayOrderId").asString();
        String failedFirst = webhookPayload("evt_failed_1", "payment.failed",
                "pay_hook_2", secondGatewayOrder, 149_900);
        assertThat(postWebhook(failedFirst, sign(failedFirst)).getBody().get("status").asString())
                .isEqualTo("IGNORED");
        String captureSecond = webhookPayload("evt_capture_2", "payment.captured",
                "pay_hook_2", secondGatewayOrder, 149_900);
        assertThat(postWebhook(captureSecond, sign(captureSecond))
                .getBody().get("status").asString()).isEqualTo("PROCESSED");

        // Amount tampering in a webhook fails the event and leaves the order open.
        JsonNode third = createOrder(tenant, "STARTER", "MONTHLY");
        String thirdGatewayOrder = third.get("gatewayOrderId").asString();
        String tampered = webhookPayload("evt_tampered", "payment.captured",
                "pay_hook_3", thirdGatewayOrder, 1);
        ResponseEntity<JsonNode> tamperedResponse = postWebhook(tampered, sign(tampered));
        assertThat(tamperedResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(tamperedResponse.getBody().get("status").asString()).isEqualTo("FAILED");
        assertThat(owner.queryForObject("""
                SELECT order_status FROM polar_billing.billing_orders WHERE order_id = ?
                """, String.class, UUID.fromString(third.get("orderId").asString())))
                .isEqualTo("PENDING");

        // Reconcile without reachable gateway keys reports honestly.
        ResponseEntity<JsonNode> reconciled = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/reconcile", Map.of(), ownerToken);
        assertThat(reconciled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reconciled.getBody().has("checked")).isTrue();
    }

    @Test
    void demoModeKeepsLiveOffAndRefusesLiveUntilRealFieldsAreConfirmed() {
        configureSupplier(true, true);
        Session tenant = registerAndLogin("bill-live");
        saveProfile(tenant, "Karnataka", null);
        ResponseEntity<JsonNode> config = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/config", null, tenant.token());
        assertThat(config.getBody().get("mode").asString()).isEqualTo("DEMO");
        // Approved rule: LIVE stays refused in DEMO even when settings are
        // confirmed, because dummy legal values are still present.
        assertThat(config.getBody().get("livePaymentsEnabled").asBoolean()).isFalse();
        JsonNode simulated = createOrder(tenant, "STARTER", "MONTHLY");
        assertThat(simulated.get("gateway").asString()).isEqualTo("SIMULATED");

        // Turning the owner switch and mode to LIVE with dummy legal values
        // still refuses LIVE and blocks online payment.
        Map<String, Object> liveValues = new LinkedHashMap<>();
        liveValues.put("billing.mode", "LIVE");
        liveValues.put("billing.live_enabled", true);
        liveValues.put("billing.settings_confirmed", true);
        ResponseEntity<JsonNode> switched = platformExchange(HttpMethod.PUT,
                "/api/v1/platform/settings", Map.of("values", liveValues), ownerToken);
        assertThat(switched.getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> liveConfig = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/config", null, tenant.token());
        assertThat(liveConfig.getBody().get("livePaymentsEnabled").asBoolean()).isFalse();
        ResponseEntity<JsonNode> refused = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), tenant.token());
        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(refused.getBody().get("code").asString()).isEqualTo("LIVE_MODE_NOT_READY");
    }

    @Test
    void offlinePaymentWithTdsRefundStepUpAndGstRegister() {
        configureSupplier(true, false);
        Session tenant = registerAndLogin("bill-offline");
        saveProfile(tenant, "Karnataka", RECIPIENT_GSTIN);

        ResponseEntity<JsonNode> noStepUp = exchange(HttpMethod.POST,
                "/api/v1/platform/billing/offline-payments",
                offlineBody(tenant.tenantId(), 149_900 + 26_982), ownerToken);
        assertThat(noStepUp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(noStepUp.getBody().get("code").asString()).isEqualTo("STEP_UP_REQUIRED");

        // TDS deducted: recorded amount + TDS must equal the invoice total.
        ResponseEntity<JsonNode> wrong = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/offline-payments",
                offlineBody(tenant.tenantId(), 150_000), ownerToken);
        assertThat(wrong.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(wrong.getBody().get("code").asString()).isEqualTo("AMOUNT_MISMATCH");

        ResponseEntity<JsonNode> offline = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/offline-payments",
                offlineBody(tenant.tenantId(), 166_882), ownerToken);
        assertThat(offline.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode payment = offline.getBody().get("payment");
        assertThat(payment.get("gateway").asString()).isEqualTo("OFFLINE");
        assertThat(payment.get("amountPaise").asLong()).isEqualTo(166_882);
        assertThat(payment.get("tdsPaise").asLong()).isEqualTo(10_000);
        assertThat(payment.get("grossPaise").asLong()).isEqualTo(176_882);
        assertThat(payment.get("paymentReference").asString()).isEqualTo("NEFT-REF-001");
        String paymentId = payment.get("paymentId").asString();
        assertThat(offline.getBody().get("invoice").get("totalPaise").asLong())
                .isEqualTo(176_882);

        // Tenant is active after the offline payment.
        assertThat(exchange(HttpMethod.GET, "/api/v1/tenant/subscription/status",
                null, tenant.token()).getBody().get("status").asString()).isEqualTo("ACTIVE");

        // Refund requires step-up, a reason and produces a credit note.
        ResponseEntity<JsonNode> refundNoStep = exchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds",
                Map.of("paymentId", paymentId, "amountPaise", 50_000,
                        "reason", "Goodwill"), ownerToken);
        assertThat(refundNoStep.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(refundNoStep.getBody().get("code").asString()).isEqualTo("STEP_UP_REQUIRED");
        ResponseEntity<JsonNode> refundBlankReason = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds",
                Map.of("paymentId", paymentId, "amountPaise", 50_000, "reason", " "),
                ownerToken);
        assertThat(refundBlankReason.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        ResponseEntity<JsonNode> tooMuch = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds",
                Map.of("paymentId", paymentId, "amountPaise", 200_000, "reason", "Too much"),
                ownerToken);
        assertThat(tooMuch.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<JsonNode> refund = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds",
                Map.of("paymentId", paymentId, "amountPaise", 50_000,
                        "reason", "Service credit"), ownerToken);
        assertThat(refund.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(refund.getBody().get("payment").get("paymentStatus").asString())
                .isEqualTo("PARTIALLY_REFUNDED");
        JsonNode creditNote = refund.getBody().get("creditNote");
        assertThat(creditNote.get("reason").asString()).isEqualTo("Service credit");
        assertThat(creditNote.get("totalPaise").asLong()).isEqualTo(50_000);
        assertThat(creditNote.get("creditNoteNumber").asString()).hasSizeLessThanOrEqualTo(16);
        long creditTax = creditNote.get("cgstPaise").asLong()
                + creditNote.get("sgstPaise").asLong() + creditNote.get("igstPaise").asLong();
        assertThat(creditNote.get("taxableReversalPaise").asLong() + creditTax)
                .isEqualTo(50_000);

        // Tenant payment history and invoices are visible to the tenant.
        ResponseEntity<JsonNode> tenantPayments = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/payments", null, tenant.token());
        assertThat(tenantPayments.getBody().toString()).contains(paymentId);
        ResponseEntity<JsonNode> tenantCredits = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/credit-notes", null, tenant.token());
        assertThat(tenantCredits.getBody().size()).isEqualTo(1);

        // Platform console lists payments, invoices, overdue, GST register.
        assertThat(exchange(HttpMethod.GET, "/api/v1/platform/billing/payments?tenantId="
                + tenant.tenantId(), null, ownerToken).getBody().size()).isEqualTo(1);
        assertThat(exchange(HttpMethod.GET, "/api/v1/platform/billing/invoices?tenantId="
                + tenant.tenantId(), null, ownerToken).getBody().size()).isEqualTo(1);
        assertThat(exchange(HttpMethod.GET, "/api/v1/platform/billing/overdue", null, ownerToken)
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        HttpHeaders csvHeaders = new HttpHeaders();
        csvHeaders.setBearerAuth(ownerToken);
        ResponseEntity<String> register = restTemplate.exchange(
                "/api/v1/platform/billing/gst-register",
                HttpMethod.GET, new HttpEntity<>(csvHeaders), String.class);
        assertThat(register.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(register.getBody())
                .contains("documentType,documentNumber")
                .contains("INVOICE,INV")
                .contains("CREDIT_NOTE,CRN")
                .contains("50000");

        // MRR is computed from the real paid active subscription.
        ResponseEntity<JsonNode> summary = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/summary", null, ownerToken);
        assertThat(summary.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(summary.getBody().get("mrr").decimalValue())
                .isGreaterThanOrEqualTo(new java.math.BigDecimal("1499"));
        assertThat(summary.getBody().get("activeCount").asLong()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void pastDueGraceLockUnlockAndPaidReminders() {
        configureSupplier(true, false);
        Session tenant = registerAndLogin("bill-grace");
        saveProfile(tenant, "Karnataka", null);
        JsonNode order = createOrder(tenant, "STARTER", "MONTHLY");
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + order.get("orderId").asString() + "/simulate",
                null, tenant.token()).getStatusCode()).isEqualTo(HttpStatus.OK);
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        ZoneId ist = ZoneId.of("Asia/Kolkata");
        LocalDate today = LocalDate.now(ist);

        // Reminder at 3 days before period end.
        owner.update("""
                UPDATE polar_tenant.tenant_subscriptions
                   SET current_period_end = ?, updated_at = CURRENT_TIMESTAMP
                 WHERE tenant_id = ? AND is_deleted = FALSE
                """, java.sql.Date.valueOf(today.plusDays(3)), tenant.tenantId());
        triggerJob(tenant, "SUBSCRIPTION_TRIAL_REMINDER");
        Long reminders = owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                 WHERE tenant_id = ? AND template_code = 'SUBSCRIPTION_PAYMENT_REMINDER_3'
                """, Long.class, tenant.tenantId());
        assertThat(reminders).isGreaterThanOrEqualTo(1);

        // After period end: PAST_DUE with 7 days grace; access is not locked.
        owner.update("""
                UPDATE polar_tenant.tenant_subscriptions
                   SET current_period_start = ?, current_period_end = ?,
                       past_due_recorded = FALSE, updated_at = CURRENT_TIMESTAMP
                 WHERE tenant_id = ? AND is_deleted = FALSE
                """, java.sql.Date.valueOf(today.minusMonths(1)),
                java.sql.Date.valueOf(today.minusDays(1)), tenant.tenantId());
        ResponseEntity<JsonNode> inGrace = exchange(HttpMethod.GET,
                "/api/v1/org/employment-types?size=5", null, tenant.token());
        assertThat(inGrace.getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> status = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(status.getBody().get("status").asString()).isEqualTo("PAST_DUE");
        assertThat(status.getBody().get("locked").asBoolean()).isFalse();
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                 WHERE tenant_id = ? AND action = 'SUBSCRIPTION_PAST_DUE'
                """, Long.class, tenant.tenantId())).isEqualTo(1);

        // After grace: locked with SUBSCRIPTION_REQUIRED, not scheduler dependent.
        owner.update("""
                UPDATE polar_tenant.tenant_subscriptions
                   SET current_period_start = ?, current_period_end = ?,
                       past_due_recorded = TRUE, updated_at = CURRENT_TIMESTAMP
                 WHERE tenant_id = ? AND is_deleted = FALSE
                """, java.sql.Date.valueOf(today.minusMonths(1)),
                java.sql.Date.valueOf(today.minusDays(7)), tenant.tenantId());
        ResponseEntity<JsonNode> locked = exchange(HttpMethod.GET,
                "/api/v1/org/employment-types?size=5", null, tenant.token());
        assertThat(locked.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(locked.getBody().get("code").asString()).isEqualTo("SUBSCRIPTION_REQUIRED");

        // A locked tenant can still reach billing and pay.
        assertThat(exchange(HttpMethod.GET, "/api/v1/tenant/billing/invoices", null,
                tenant.token()).getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode renewalOrder = createOrder(tenant, "STARTER", "MONTHLY");
        ResponseEntity<JsonNode> paid = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + renewalOrder.get("orderId").asString()
                        + "/simulate", null, tenant.token());
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(paid.getBody().get("activated").asBoolean()).isTrue();
        assertThat(exchange(HttpMethod.GET, "/api/v1/org/employment-types?size=5", null,
                tenant.token()).getStatusCode()).isEqualTo(HttpStatus.OK);

        // Billing records survive a platform purge state.
        owner.update("""
                UPDATE polar_tenant.tenant_tenants SET status = 0, is_active = FALSE
                 WHERE tenant_id = ?
                """, tenant.tenantId());
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_invoices WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(2);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_payments WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(2);
    }

    @Test
    void upgradesProrateAndDowngradesScheduleAtPeriodEnd() {
        configureSupplier(false, false);
        Session tenant = registerAndLogin("bill-change");
        saveProfile(tenant, "Karnataka", null);
        // Start on STARTER monthly.
        JsonNode starter = createOrder(tenant, "STARTER", "MONTHLY");
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + starter.get("orderId").asString() + "/simulate",
                null, tenant.token()).getStatusCode()).isEqualTo(HttpStatus.OK);

        // Move the paid period to day 10 of 30 so the upgrade is pro-rated.
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        ownerJdbcTemplate(POSTGRES).update("""
                UPDATE polar_tenant.tenant_subscriptions
                   SET current_period_start = ?, current_period_end = ?,
                       updated_at = CURRENT_TIMESTAMP
                 WHERE tenant_id = ? AND is_deleted = FALSE
                """, java.sql.Date.valueOf(today.minusDays(10)),
                java.sql.Date.valueOf(today.plusDays(20)), tenant.tenantId());

        // Upgrade to PROFESSIONAL: immediate and prorated.
        ResponseEntity<JsonNode> upgradeQuote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", "PROFESSIONAL", "billingCycle", "MONTHLY"), tenant.token());
        assertThat(upgradeQuote.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(upgradeQuote.getBody().get("orderKind").asString()).isEqualTo("UPGRADE");
        long base = upgradeQuote.getBody().get("baseAmountPaise").asLong();
        long credit = upgradeQuote.getBody().get("prorationCreditPaise").asLong();
        assertThat(base).isGreaterThan(0).isLessThan(399_900);
        assertThat(credit).isGreaterThan(0).isLessThan(149_900);
        assertThat(upgradeQuote.getBody().get("taxablePaise").asLong()).isEqualTo(base - credit);
        JsonNode upgrade = createOrder(tenant, "PROFESSIONAL", "MONTHLY");
        ResponseEntity<JsonNode> upgradePaid = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + upgrade.get("orderId").asString() + "/simulate",
                null, tenant.token());
        assertThat(upgradePaid.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(exchange(HttpMethod.GET, "/api/v1/tenant/subscription/status", null,
                tenant.token()).getBody().get("planCode").asString()).isEqualTo("PROFESSIONAL");

        // Downgrade to STARTER: scheduled at period end with no charge now.
        ResponseEntity<JsonNode> downgrade = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), tenant.token());
        assertThat(downgrade.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(downgrade.getBody().get("orderStatus").asString()).isEqualTo("SCHEDULED");
        assertThat(downgrade.getBody().get("downgradeScheduled").asBoolean()).isTrue();
        String effective = downgrade.getBody().get("effectiveDate").asString();
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Map<String, Object> scheduled = owner.queryForMap("""
                SELECT scheduled_plan_effective_date, p.code AS scheduled_code
                FROM polar_tenant.tenant_subscriptions s
                JOIN polar_sys.sys_subscription_plans p ON p.plan_id = s.scheduled_plan_id
                WHERE s.tenant_id = ? AND s.is_deleted = FALSE
                """, tenant.tenantId());
        assertThat(scheduled.get("scheduled_plan_effective_date").toString()).isEqualTo(effective);
        assertThat(scheduled.get("scheduled_code")).isEqualTo("STARTER");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                 WHERE tenant_id = ? AND action = 'BILLING_PLAN_DOWNGRADE_SCHEDULED'
                """, Long.class, tenant.tenantId())).isEqualTo(1);
    }

    @Test
    void crossTenantAccessIsBlockedAndRoleMatrixHolds() {
        configureSupplier(true, false);
        Session a = registerAndLogin("bill-a");
        Session b = registerAndLogin("bill-b");
        saveProfile(a, "Karnataka", null);
        saveProfile(b, "Karnataka", null);
        JsonNode order = createOrder(a, "STARTER", "MONTHLY");
        UUID orderId = UUID.fromString(order.get("orderId").asString());

        // Tenant B cannot pay, read or download tenant A's billing records.
        ResponseEntity<JsonNode> verifyOther = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + orderId + "/simulate", null, b.token());
        assertThat(verifyOther.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(verifyOther.getBody().get("code").asString()).isEqualTo("ORDER_NOT_FOUND");

        ResponseEntity<JsonNode> paid = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + orderId + "/simulate", null, a.token());
        String invoiceId = paid.getBody().get("invoice").get("invoiceId").asString();
        assertThat(exchange(HttpMethod.GET, "/api/v1/tenant/billing/invoices/" + invoiceId,
                null, b.token()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        HttpHeaders pdfHeaders = jsonHeaders(b.token());
        assertThat(restTemplate.exchange(
                "/api/v1/tenant/billing/invoices/" + invoiceId + "/pdf",
                HttpMethod.GET, new HttpEntity<>(pdfHeaders), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange(HttpMethod.GET, "/api/v1/tenant/billing/invoices", null, b.token())
                .getBody().size()).isZero();

        // Non-admin tenant user cannot manage billing.
        Session employee = createTenantUserWithPermissions(a,
                "bill-employee-" + a.slug() + "@example.com",
                List.of("ATTENDANCE_READ_SELF"), "Billing", "Employee");
        assertThat(exchange(HttpMethod.POST, "/api/v1/tenant/billing/orders",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), employee.token())
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Platform role matrix for the new endpoints.
        String password = "Str0ng!Passw0rd#2026";
        Map<String, String> tokens = new LinkedHashMap<>();
        tokens.put("OWNER", ownerToken);
        Map<String, String> emails = new LinkedHashMap<>();
        emails.put("OWNER", "platform.admin@polar.local");
        for (String role : List.of("BILLING", "COMPLIANCE", "AUDITOR", "SUPPORT")) {
            String email = role.toLowerCase() + "-bill-" + UUID.randomUUID().toString()
                    .substring(0, 8) + "@example.com";
            ResponseEntity<JsonNode> created = platformExchange(HttpMethod.POST,
                    "/api/v1/platform/operator-users",
                    Map.of("email", email, "displayName", role + " Billing",
                            "role", role, "initialPassword", password), ownerToken);
            assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            tokens.put(role, PlatformAuthTestHelper.platformAdminToken(
                    restTemplate, email, password));
            emails.put(role, email);
        }
        for (String role : tokens.keySet()) {
            String token = tokens.get(role);
            String stepUp = PlatformAuthTestHelper.stepUpToken(
                    restTemplate, token, emails.get(role), password);
            HttpHeaders stepHeaders = PlatformAuthTestHelper.stepUpHeaders(
                    jsonHeaders(token), stepUp);
            assertThat(exchange(HttpMethod.GET, "/api/v1/platform/billing/payments", null, token)
                    .getStatusCode())
                    .isEqualTo(Set.of("OWNER", "BILLING", "AUDITOR").contains(role)
                            ? HttpStatus.OK : HttpStatus.FORBIDDEN);
            ResponseEntity<JsonNode> refund = restTemplate.exchange(
                    "/api/v1/platform/billing/refunds", HttpMethod.POST,
                    new HttpEntity<>(Map.of(), stepHeaders), JsonNode.class);
            assertThat(refund.getStatusCode())
                    .isEqualTo(Set.of("OWNER", "BILLING").contains(role)
                            ? HttpStatus.BAD_REQUEST : HttpStatus.FORBIDDEN);
            assertThat(exchange(HttpMethod.GET, "/api/v1/platform/compliance/reviews/status",
                    null, token).getStatusCode())
                    .isEqualTo(Set.of("OWNER", "COMPLIANCE", "AUDITOR").contains(role)
                            ? HttpStatus.OK : HttpStatus.FORBIDDEN);
        }
    }

    @Test
    void concurrentInvoiceNumberingIsGaplessAndUnique() throws Exception {
        configureSupplier(false, false);
        Session tenant = registerAndLogin("bill-concurrent");
        saveProfile(tenant, "Karnataka", null);
        int orders = 4;
        List<UUID> orderIds = new ArrayList<>();
        for (int i = 0; i < orders; i++) {
            orderIds.add(UUID.fromString(createOrder(tenant, "STARTER", "MONTHLY")
                    .get("orderId").asString()));
        }
        ExecutorService pool = Executors.newFixedThreadPool(orders);
        try {
            List<Callable<Integer>> tasks = new ArrayList<>();
            for (UUID orderId : orderIds) {
                tasks.add(() -> exchange(HttpMethod.POST,
                        "/api/v1/tenant/billing/orders/" + orderId + "/simulate",
                        null, tenant.token()).getStatusCode().value());
            }
            List<Future<Integer>> results = pool.invokeAll(tasks);
            for (Future<Integer> result : results) {
                assertThat(result.get()).isEqualTo(200);
            }
        } finally {
            pool.shutdownNow();
        }
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        List<String> numbers = owner.queryForList("""
                SELECT invoice_number FROM polar_billing.billing_invoices
                 WHERE tenant_id = ? ORDER BY invoice_number
                """, String.class, tenant.tenantId());
        assertThat(numbers).hasSize(orders);
        assertThat(numbers).doesNotHaveDuplicates();
        String prefix = numbers.get(0).substring(0, numbers.get(0).length() - 8);
        long firstSerial = Long.parseLong(numbers.get(0).substring(numbers.get(0).length() - 8));
        for (int i = 0; i < orders; i++) {
            assertThat(numbers.get(i)).isEqualTo(prefix
                    + String.format("%08d", firstSerial + i));
        }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private void configureSupplier(boolean withGstin, boolean confirmed) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("billing.gst_rate_percent", 18);
        values.put("billing.sac_code", "998314");
        values.put("billing.supplier_legal_name", "Polar Technologies Pvt Ltd");
        values.put("billing.supplier_address", "1 Test Street, Bengaluru 560001");
        values.put("billing.supplier_state", "Karnataka");
        values.put("billing.supplier_gstin", withGstin ? SUPPLIER_GSTIN : "");
        values.put("billing.invoice_prefix", "INV");
        values.put("billing.settings_confirmed", confirmed);
        ResponseEntity<JsonNode> response = platformExchange(HttpMethod.PUT,
                "/api/v1/platform/settings", Map.of("values", values), ownerToken);
        assertThat(response.getStatusCode()).as("configure supplier").isEqualTo(HttpStatus.OK);
    }

    private void saveProfile(Session tenant, String state, String gstin) {
        Map<String, Object> body = new HashMap<>();
        body.put("legalName", "Tenant Legal " + tenant.slug());
        body.put("address", "42 Tenant Road, " + state);
        body.put("state", state);
        if (gstin != null) {
            body.put("gstin", gstin);
        }
        ResponseEntity<JsonNode> response = exchange(HttpMethod.PUT,
                "/api/v1/tenant/billing/profile", body, tenant.token());
        assertThat(response.getStatusCode()).as("save billing profile").isEqualTo(HttpStatus.OK);
    }

    private JsonNode createOrder(Session tenant, String planCode, String cycle) {
        ResponseEntity<JsonNode> response = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", planCode, "billingCycle", cycle), tenant.token());
        assertThat(response.getStatusCode()).as("create billing order")
                .isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    private Map<String, Object> offlineBody(UUID tenantId, long amountPaise) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("planCode", "STARTER");
        body.put("billingCycle", "MONTHLY");
        body.put("reference", "NEFT-REF-001");
        body.put("paidOn", LocalDate.now(ZoneId.of("Asia/Kolkata")).toString());
        body.put("amountPaise", amountPaise);
        body.put("tdsPaise", 10_000);
        body.put("notes", "Bank transfer with TDS");
        return body;
    }

    private String webhookPayload(String eventId, String event, String paymentId,
                                  String gatewayOrderId, long amount) {
        return "{\"id\":\"" + eventId + "\",\"event\":\"" + event + "\",\"payload\":{\"payment\":"
                + "{\"entity\":{\"id\":\"" + paymentId + "\",\"order_id\":\""
                + gatewayOrderId + "\",\"amount\":" + amount + ",\"status\":\"captured\"}}}}";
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
