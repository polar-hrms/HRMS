package com.polar.hrms.billing;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.polar.hrms.audit.Phase9ITSupport;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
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
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * G-11 auto-pay coverage: consent, feature flag, TEST-only refusal, every
 * mandate state, the Rs 15,000 boundary, 24-hour notice timing, duplicate and
 * out-of-order webhooks, gateway timeout, concurrent jobs, failure and retry,
 * manual-payment race, cancellation before a debit, plan change, tenant
 * isolation and a balanced ledger. Uses a local gateway stub.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class BillingAutopayIT extends Phase9ITSupport {

    private static final String TEST_KEY_ID = "rzp_test_stubkey";
    private static final String TEST_KEY_SECRET = "rzp_test_stub_secret_0123456789";
    private static final String WEBHOOK_SECRET = "test_razorpay_autopay_webhook_secret";
    private static final AtomicInteger ORDER_COUNTER = new AtomicInteger();
    private static final AtomicInteger CUSTOMER_COUNTER = new AtomicInteger();
    private static final AtomicInteger PAYMENT_COUNTER = new AtomicInteger();
    private static final AtomicInteger REFUND_COUNTER = new AtomicInteger();
    private static final AtomicInteger RECURRING_CALLS = new AtomicInteger();
    private static final Map<String, Map<String, Object>> PAYMENTS = new ConcurrentHashMap<>();
    private static final Map<String, String> TOKEN_STATES = new ConcurrentHashMap<>();
    private static final List<String> CANCELLED_TOKENS = new ArrayList<>();
    private static final AtomicBoolean FAIL_NEXT_RECURRING = new AtomicBoolean(false);
    private static final java.util.concurrent.atomic.AtomicReference<String> LAST_CUSTOMER_BODY =
            new java.util.concurrent.atomic.AtomicReference<>("");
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
        registry.add("app.billing.autopay-enabled", () -> "true");
        registry.add("app.scheduler.enabled", () -> "true");
    }

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @Autowired
    private BillingAutopayService autopayService;

    @Autowired
    private TenantAwareTransactionCallback tenantTx;

    @Autowired
    private JdbcTemplate jdbc;

    private String ownerToken;
    private JdbcTemplate owner;

    @BeforeEach
    void resetState() {
        ownerToken = platformAdminToken();
        owner = ownerJdbcTemplate(POSTGRES);
        PAYMENTS.clear();
        TOKEN_STATES.clear();
        synchronized (CANCELLED_TOKENS) {
            CANCELLED_TOKENS.clear();
        }
        RECURRING_CALLS.set(0);
        FAIL_NEXT_RECURRING.set(false);
        setStarterMonthlyPrice(new BigDecimal("1499.00"));
        updateSettings(true, "DEMO");
    }

    @Test
    void consentFeatureFlagThresholdAndLiveRefusal() {
        Session tenant = registerAndLogin("auto-consent");
        activatePaid(tenant);
        // Before opt-in the status shows the preview maximum and frequency.
        ResponseEntity<JsonNode> preview = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/autopay", null, tenant.token());
        assertThat(preview.getBody().get("consentText").asString())
                .contains("Rs 1499.00").contains("monthly").contains("cancel");

        // Explicit consent is required.
        ResponseEntity<JsonNode> noConsent = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/autopay/enable",
                Map.of("method", "UPI", "consent", false), tenant.token());
        assertThat(noConsent.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(noConsent.getBody().get("code").asString()).isEqualTo("CONSENT_REQUIRED");

        // Feature flag default off blocks auto-pay.
        updateSettings(false, "DEMO");
        ResponseEntity<JsonNode> disabled = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/autopay/enable",
                Map.of("method", "UPI", "consent", true), tenant.token());
        assertThat(disabled.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(disabled.getBody().get("code").asString()).isEqualTo("AUTOPAY_DISABLED");
        ResponseEntity<JsonNode> statusOff = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/autopay", null, tenant.token());
        assertThat(statusOff.getBody().get("enabled").asBoolean()).isFalse();

        // LIVE mode or live keys are refused for auto-pay in this release.
        updateSettings(true, "LIVE");
        ResponseEntity<JsonNode> liveRefused = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/autopay/enable",
                Map.of("method", "CARD", "consent", true), tenant.token());
        assertThat(liveRefused.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(liveRefused.getBody().get("code").asString())
                .isEqualTo("AUTOPAY_TEST_MODE_ONLY");
        updateSettings(true, "DEMO");

        // Rs 15,000 including tax: exactly Rs 15,000 is allowed, above is refused.
        setStarterMonthlyPrice(new BigDecimal("15000.00"));
        ResponseEntity<JsonNode> enabled = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/autopay/enable",
                Map.of("method", "UPI", "consent", true), tenant.token());
        assertThat(enabled.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(enabled.getBody().get("maxAmountPaise").asLong()).isEqualTo(1_500_000L);
        assertThat(enabled.getBody().get("frequency").asString()).isEqualTo("MONTHLY");
        // Razorpay recurring orders require the customer to carry a contact
        // and email (real TEST-mode probe returned 'contact field is required').
        assertThat(LAST_CUSTOMER_BODY.get()).contains("\"contact\":\"+919000000000\"")
                .contains("hello-auto-consent");
        UUID mandateId = UUID.fromString(enabled.getBody().get("mandateId").asString());
        Map<String, Object> row = owner.queryForMap("""
                SELECT consent_given, consent_text, consented_by, consented_at,
                       gateway_customer_id, gateway_token_id, mandate_status
                FROM polar_billing.billing_mandates WHERE mandate_id = ?
                """, mandateId);
        assertThat(row.get("consent_given")).isEqualTo(true);
        assertThat(row.get("consent_text").toString()).contains("Rs 15000.00")
                .contains("Rs 15,000").contains("cancel");
        assertThat(row.get("consented_by")).isNotNull();
        assertThat(row.get("consented_at")).isNotNull();
        assertThat(row.get("gateway_customer_id").toString()).startsWith("cust_stub_");
        assertThat(row.get("gateway_token_id")).isNull();
        assertThat(row.get("mandate_status")).isEqualTo("PENDING");

        Session above = registerAndLogin("auto-above");
        activatePaid(above);
        setStarterMonthlyPrice(new BigDecimal("15000.01"));
        ResponseEntity<JsonNode> refused = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/autopay/enable",
                Map.of("method", "UPI", "consent", true), above.token());
        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(refused.getBody().get("code").asString())
                .isEqualTo("AUTOPAY_ABOVE_THRESHOLD");
    }

    @Test
    void mandateStatesDuplicateOutOfOrderAndTenantIsolation() {
        Session a = registerAndLogin("auto-states-a");
        activatePaid(a);
        JsonNode enableA = enableAutopay(a, "UPI");
        String tokenA = "token_stub_" + suffix();
        String custA = enableA.get("gatewayCustomerId").asString();

        String confirmEvent = "evt_confirm_" + suffix();
        assertThat(postToken(tokenA, custA, confirmEvent, "token.confirmed", "confirmed")
                .get("status").asString()).isEqualTo("PROCESSED");
        assertThat(mandateStatus(a.tenantId())).isEqualTo("CONFIRMED");
        // Duplicate webhook event id is ignored.
        assertThat(postToken(tokenA, custA, confirmEvent, "token.confirmed", "confirmed")
                .get("status").asString()).isEqualTo("DUPLICATE");

        assertThat(postToken(tokenA, custA, "evt_pause_" + suffix(), "token.paused", "paused")
                .get("status").asString()).isEqualTo("PROCESSED");
        assertThat(mandateStatus(a.tenantId())).isEqualTo("PAUSED");
        assertThat(postToken(tokenA, custA, "evt_resume_" + suffix(), "token.confirmed", "confirmed")
                .get("status").asString()).isEqualTo("PROCESSED");
        assertThat(mandateStatus(a.tenantId())).isEqualTo("CONFIRMED");
        assertThat(postToken(tokenA, custA, "evt_cancel_" + suffix(), "token.cancelled", "cancelled")
                .get("status").asString()).isEqualTo("PROCESSED");
        assertThat(mandateStatus(a.tenantId())).isEqualTo("CANCELLED");
        // Out-of-order event cannot reopen a terminal state.
        assertThat(postToken(tokenA, custA, "evt_late_confirm_" + suffix(), "token.confirmed",
                "confirmed").get("status").asString()).isEqualTo("IGNORED");
        assertThat(mandateStatus(a.tenantId())).isEqualTo("CANCELLED");

        Session b = registerAndLogin("auto-states-b");
        activatePaid(b);
        JsonNode enableB = enableAutopay(b, "CARD");
        String tokenB = "token_stub_" + suffix();
        String custB = enableB.get("gatewayCustomerId").asString();
        assertThat(postToken(tokenB, custB, "evt_reject_" + suffix(), "token.rejected", "rejected")
                .get("status").asString()).isEqualTo("PROCESSED");
        assertThat(mandateStatus(b.tenantId())).isEqualTo("REJECTED");
        assertThat(postToken(tokenB, custB, "evt_reject_confirm_" + suffix(), "token.confirmed",
                "confirmed").get("status").asString()).isEqualTo("IGNORED");
        assertThat(mandateStatus(b.tenantId())).isEqualTo("REJECTED");

        Session c = registerAndLogin("auto-states-c");
        activatePaid(c);
        JsonNode enableC = enableAutopay(c, "UPI");
        String tokenC = "token_stub_" + suffix();
        String custC = enableC.get("gatewayCustomerId").asString();
        postToken(tokenC, custC, "evt_exp_confirm_" + suffix(), "token.confirmed", "confirmed");
        postToken(tokenC, custC, "evt_expire_" + suffix(), "token.expired", "expired");
        assertThat(mandateStatus(c.tenantId())).isEqualTo("EXPIRED");

        // Unknown token is ignored; tenant isolation hides other tenants' data.
        assertThat(postToken("token_unknown_" + suffix(), "cust_unknown", "evt_unknown_"
                + suffix(), "token.confirmed", "confirmed").get("status").asString())
                .isEqualTo("IGNORED");
        ResponseEntity<JsonNode> bStatus = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/autopay", null, b.token());
        assertThat(bStatus.getBody().get("mandate").isNull()).isTrue();
        ResponseEntity<JsonNode> cStatus = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/autopay", null, c.token());
        assertThat(cStatus.getBody().get("mandate").isNull()).isTrue();
        ResponseEntity<JsonNode> platformForC = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/mandates?tenantId=" + c.tenantId(), null, ownerToken);
        assertThat(platformForC.getBody().size()).isEqualTo(1);
        assertThat(platformForC.getBody().get(0).get("tenantId").asString())
                .isEqualTo(c.tenantId().toString());
        // Audit actions recorded for the state changes.
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action IN ('AUTOPAY_MANDATE_CONFIRMED',
                    'AUTOPAY_MANDATE_PAUSED', 'AUTOPAY_MANDATE_CANCELLED')
                """, Long.class, a.tenantId())).isGreaterThanOrEqualTo(3);
    }

    @Test
    void noticeTimingChargeCaptureReconcileAndBalancedLedger() {
        Session tenant = registerAndLogin("auto-notice");
        activatePaid(tenant);
        JsonNode enable = enableAutopay(tenant, "UPI");
        String token = "token_stub_" + suffix();
        String cust = enable.get("gatewayCustomerId").asString();
        postToken(token, cust, "evt_confirm_" + suffix(), "token.confirmed", "confirmed");
        movePeriodEndTo(tenant.tenantId(), LocalDate.now(Pricing.IST).plusDays(1));

        JsonNode firstJob = triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(firstJob.get("status").asString()).isEqualTo("COMPLETED");
        Map<String, Object> debit = latestDebit(tenant.tenantId());
        assertThat(debit.get("debit_status")).isEqualTo("NOTICE_SENT");
        assertThat(((Number) debit.get("amount_paise")).longValue()).isEqualTo(149_900L);
        Instant notice = instant(debit.get("notice_sent_at"));
        Instant notBefore = instant(debit.get("charge_not_before"));
        assertThat(notBefore).isAfterOrEqualTo(notice.plusSeconds(24 * 3600L));
        assertThat(autopayOrders(tenant.tenantId())).isZero();
        assertThat(notificationCount(tenant.tenantId(), "AUTOPAY_NOTICE_SENT")).isGreaterThan(0);

        // Before the 24-hour permitted time, the job must not charge.
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(autopayOrders(tenant.tenantId())).isZero();
        assertThat(RECURRING_CALLS.get()).isZero();

        // After the permitted time it creates one order and starts the debit.
        owner.update("""
                UPDATE polar_billing.billing_autopay_debits
                SET notice_sent_at = CURRENT_TIMESTAMP - INTERVAL '25 hours',
                    charge_not_before = CURRENT_TIMESTAMP - INTERVAL '1 minute'
                WHERE tenant_id = ?
                """, tenant.tenantId());
        triggerJob(tenant, "BILLING_RECONCILE");
        debit = latestDebit(tenant.tenantId());
        assertThat(debit.get("debit_status")).isEqualTo("CHARGING");
        assertThat(autopayOrders(tenant.tenantId())).isEqualTo(1);
        assertThat(RECURRING_CALLS.get()).isEqualTo(1);
        String gatewayOrderId = debit.get("gateway_order_id").toString();
        String gatewayPaymentId = addCapturedPayment(gatewayOrderId, 149_900L);

        // A repeat job while CHARGING does not create a second debit.
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(autopayOrders(tenant.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_autopay_debits WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(1);

        // Reconciliation completes the payment, invoice, subscription and debit.
        triggerJob(tenant, "BILLING_RECONCILE");
        debit = latestDebit(tenant.tenantId());
        assertThat(debit.get("debit_status")).isEqualTo("CAPTURED");
        assertThat(debit.get("gateway_payment_id")).isEqualTo(gatewayPaymentId);
        assertThat(owner.queryForObject("""
                SELECT order_status FROM polar_billing.billing_orders WHERE order_id = ?::uuid
                """, String.class, debit.get("order_id").toString())).isEqualTo("PAID");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_invoices WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(2);
        ResponseEntity<JsonNode> status = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(status.getBody().get("status").asString()).isEqualTo("ACTIVE");
        LocalDate renewalStart = LocalDate.now(Pricing.IST).plusDays(1);
        assertThat(status.getBody().get("currentPeriodEnd").asString())
                .isEqualTo(Pricing.cycleEnd(renewalStart, "MONTHLY").toString());
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_autopay_debits WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertBalancedLedger();
        // Cancellation is not needed; all gateway identifiers stored are IDs only.
        Map<String, Object> mandate = owner.queryForMap("""
                SELECT gateway_customer_id, gateway_token_id FROM polar_billing.billing_mandates
                WHERE tenant_id = ?
                """, tenant.tenantId());
        assertThat(mandate.get("gateway_token_id")).isEqualTo(token);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = 'polar_billing' AND table_name IN
                    ('billing_mandates', 'billing_autopay_debits')
                  AND column_name IN ('card_number', 'cvv', 'upi_pin', 'vpa')
                """, Long.class)).isZero();
    }

    @Test
    void timeoutLeavesUnknownThenReconcileCapturesOnce() {
        Session tenant = registerAndLogin("auto-timeout");
        activatePaid(tenant);
        JsonNode enable = enableAutopay(tenant, "UPI");
        String token = "token_stub_" + suffix();
        postToken(token, enable.get("gatewayCustomerId").asString(), "evt_confirm_" + suffix(),
                "token.confirmed", "confirmed");
        movePeriodEndTo(tenant.tenantId(), LocalDate.now(Pricing.IST).plusDays(1));
        triggerJob(tenant, "BILLING_RECONCILE");
        owner.update("""
                UPDATE polar_billing.billing_autopay_debits
                SET notice_sent_at = CURRENT_TIMESTAMP - INTERVAL '25 hours',
                    charge_not_before = CURRENT_TIMESTAMP - INTERVAL '1 minute'
                WHERE tenant_id = ?
                """, tenant.tenantId());
        FAIL_NEXT_RECURRING.set(true);
        triggerJob(tenant, "BILLING_RECONCILE");
        Map<String, Object> debit = latestDebit(tenant.tenantId());
        assertThat(debit.get("debit_status")).isEqualTo("CHARGING");
        assertThat(debit.get("last_error").toString()).contains("UNKNOWN");
        assertThat(alertCount(tenant.tenantId(), "AUTOPAY_CHARGE_UNKNOWN")).isEqualTo(1);
        assertThat(autopayOrders(tenant.tenantId())).isEqualTo(1);
        int callsAfterTimeout = RECURRING_CALLS.get();

        // Unknown outcome: no second order or second debit is created.
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(autopayOrders(tenant.tenantId())).isEqualTo(1);
        assertThat(RECURRING_CALLS.get()).isEqualTo(callsAfterTimeout);

        String gatewayOrderId = debit.get("gateway_order_id").toString();
        addCapturedPayment(gatewayOrderId, 149_900L);
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(latestDebit(tenant.tenantId()).get("debit_status")).isEqualTo("CAPTURED");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_autopay_debits WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertBalancedLedger();
    }

    @Test
    void failureRetryWithNewNoticeAndRecovery() {
        Session tenant = registerAndLogin("auto-retry");
        activatePaid(tenant);
        JsonNode enable = enableAutopay(tenant, "UPI");
        String token = "token_stub_" + suffix();
        postToken(token, enable.get("gatewayCustomerId").asString(), "evt_confirm_" + suffix(),
                "token.confirmed", "confirmed");
        movePeriodEndTo(tenant.tenantId(), LocalDate.now(Pricing.IST).plusDays(1));
        triggerJob(tenant, "BILLING_RECONCILE");
        owner.update("""
                UPDATE polar_billing.billing_autopay_debits
                SET notice_sent_at = CURRENT_TIMESTAMP - INTERVAL '25 hours',
                    charge_not_before = CURRENT_TIMESTAMP - INTERVAL '1 minute'
                WHERE tenant_id = ?
                """, tenant.tenantId());
        triggerJob(tenant, "BILLING_RECONCILE");
        Map<String, Object> debit = latestDebit(tenant.tenantId());
        String gatewayOrderId = debit.get("gateway_order_id").toString();

        String failEventId = "evt_fail_" + suffix();
        String failBody = "{\"id\":\"" + failEventId + "\",\"event\":\"payment.failed\","
                + "\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_fail_" + suffix()
                + "\",\"order_id\":\"" + gatewayOrderId
                + "\",\"amount\":149900,\"status\":\"failed\"}}}}";
        assertThat(postWebhook(failBody, sign(failBody)).getStatusCode()).isEqualTo(HttpStatus.OK);
        debit = latestDebit(tenant.tenantId());
        assertThat(debit.get("debit_status")).isEqualTo("FAILED");
        assertThat(((Number) debit.get("attempt_count")).intValue()).isEqualTo(1);
        assertThat(notificationCount(tenant.tenantId(), "AUTOPAY_CHARGE_FAILED")).isGreaterThan(0);
        assertThat(owner.queryForObject("""
                SELECT order_status FROM polar_billing.billing_orders WHERE order_id = ?::uuid
                """, String.class, debit.get("order_id").toString())).isEqualTo("FAILED");

        // Retry only after backoff; it sends a new 24-hour notice first.
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(latestDebit(tenant.tenantId()).get("debit_status")).isEqualTo("FAILED");
        owner.update("""
                UPDATE polar_billing.billing_autopay_debits
                SET next_retry_at = CURRENT_TIMESTAMP - INTERVAL '1 minute'
                WHERE tenant_id = ?
                """, tenant.tenantId());
        triggerJob(tenant, "BILLING_RECONCILE");
        debit = latestDebit(tenant.tenantId());
        assertThat(debit.get("debit_status")).isEqualTo("NOTICE_SENT");
        assertThat(((Number) debit.get("notice_count")).intValue()).isEqualTo(2);
        assertThat(instant(debit.get("charge_not_before")))
                .isAfterOrEqualTo(instant(debit.get("notice_sent_at")).plusSeconds(24 * 3600L));
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'AUTOPAY_RETRY_SCHEDULED'
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertThat(notificationCount(tenant.tenantId(), "AUTOPAY_RETRY_SCHEDULED"))
                .isGreaterThan(0);

        // After the new notice window a new order is created and captured.
        owner.update("""
                UPDATE polar_billing.billing_autopay_debits
                SET notice_sent_at = CURRENT_TIMESTAMP - INTERVAL '25 hours',
                    charge_not_before = CURRENT_TIMESTAMP - INTERVAL '1 minute'
                WHERE tenant_id = ?
                """, tenant.tenantId());
        triggerJob(tenant, "BILLING_RECONCILE");
        debit = latestDebit(tenant.tenantId());
        assertThat(debit.get("debit_status")).isEqualTo("CHARGING");
        assertThat(autopayOrders(tenant.tenantId())).isEqualTo(2);
        String secondOrder = debit.get("gateway_order_id").toString();
        assertThat(secondOrder).isNotEqualTo(gatewayOrderId);
        addCapturedPayment(secondOrder, 149_900L);
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(latestDebit(tenant.tenantId()).get("debit_status")).isEqualTo("CAPTURED");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_autopay_debits WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_invoices WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(2);
        assertBalancedLedger();
    }

    @Test
    void manualPaymentRaceLateSuccessDetectedAndRefundedAfterReview() {
        Session tenant = registerAndLogin("auto-race");
        activatePaid(tenant);
        JsonNode enable = enableAutopay(tenant, "UPI");
        String token = "token_stub_" + suffix();
        postToken(token, enable.get("gatewayCustomerId").asString(), "evt_confirm_" + suffix(),
                "token.confirmed", "confirmed");
        LocalDate periodStart = LocalDate.now(Pricing.IST).plusDays(1);
        movePeriodEndTo(tenant.tenantId(), periodStart);
        triggerJob(tenant, "BILLING_RECONCILE");
        owner.update("""
                UPDATE polar_billing.billing_autopay_debits
                SET notice_sent_at = CURRENT_TIMESTAMP - INTERVAL '25 hours',
                    charge_not_before = CURRENT_TIMESTAMP - INTERVAL '1 minute'
                WHERE tenant_id = ?
                """, tenant.tenantId());
        triggerJob(tenant, "BILLING_RECONCILE");
        Map<String, Object> debit = latestDebit(tenant.tenantId());
        assertThat(debit.get("debit_status")).isEqualTo("CHARGING");
        String autopayGatewayOrder = debit.get("gateway_order_id").toString();
        String debitId = debit.get("debit_id").toString();

        // Manual renewal for the same period completes while the debit is unknown.
        JsonNode manualOrder = createOrder(tenant.token(), "STARTER", "MONTHLY");
        payViaVerify(tenant, manualOrder);
        assertThat(latestDebit(tenant.tenantId()).get("debit_status")).isEqualTo("CHARGING");

        // The late auto-pay capture is detected, not silently activated twice.
        addCapturedPayment(autopayGatewayOrder, 149_900L);
        triggerJob(tenant, "BILLING_RECONCILE");
        debit = latestDebit(tenant.tenantId());
        assertThat(debit.get("debit_status")).isEqualTo("LATE_SUCCESS");
        assertThat(alertCount(tenant.tenantId(), "AUTOPAY_LATE_SUCCESS")).isEqualTo(1);
        assertThat(notificationCount(tenant.tenantId(), "AUTOPAY_LATE_SUCCESS"))
                .isGreaterThan(0);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_credit_notes WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isZero();

        ResponseEntity<JsonNode> refunded = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/autopay-debits/" + debitId + "/refund-late",
                Map.of(), ownerToken);
        assertThat(refunded.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(refunded.getBody().get("creditNote").get("totalPaise").asLong())
                .isEqualTo(149_900L);
        assertThat(refunded.getBody().get("payment").get("paymentStatus").asString())
                .isEqualTo("REFUNDED");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'AUTOPAY_REFUNDED_AFTER_REVIEW'
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertBalancedLedger();
    }

    @Test
    void cancellationPlanChangeAndAboveConsentMaximum() {
        // Cancellation before the scheduled debit stops it and keeps the subscription.
        Session tenant = registerAndLogin("auto-cancel");
        activatePaid(tenant);
        JsonNode enable = enableAutopay(tenant, "UPI");
        String token = "token_stub_" + suffix();
        String cust = enable.get("gatewayCustomerId").asString();
        postToken(token, cust, "evt_confirm_" + suffix(), "token.confirmed", "confirmed");
        movePeriodEndTo(tenant.tenantId(), LocalDate.now(Pricing.IST).plusDays(1));
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(latestDebit(tenant.tenantId()).get("debit_status")).isEqualTo("NOTICE_SENT");

        ResponseEntity<JsonNode> cancelled = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/autopay/cancel", Map.of("reason", "Too costly"), tenant.token());
        assertThat(cancelled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cancelled.getBody().get("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.getBody().get("subscriptionCancelled").asBoolean()).isFalse();
        assertThat(cancelled.getBody().get("gatewayCancel").asString()).isEqualTo("CANCELLED");
        synchronized (CANCELLED_TOKENS) {
            assertThat(CANCELLED_TOKENS).contains(token);
        }
        assertThat(latestDebit(tenant.tenantId()).get("debit_status")).isEqualTo("CANCELLED");
        owner.update("""
                UPDATE polar_billing.billing_autopay_debits
                SET notice_sent_at = CURRENT_TIMESTAMP - INTERVAL '25 hours',
                    charge_not_before = CURRENT_TIMESTAMP - INTERVAL '1 minute'
                WHERE tenant_id = ?
                """, tenant.tenantId());
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(autopayOrders(tenant.tenantId())).isZero();
        ResponseEntity<JsonNode> sub = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(sub.getBody().get("status").asString()).isEqualTo("ACTIVE");
        assertThat(sub.getBody().get("cancelAtPeriodEnd").asBoolean()).isFalse();

        // Plan change revokes the mandate.
        Session plan = registerAndLogin("auto-plan");
        activatePaid(plan);
        JsonNode enablePlan = enableAutopay(plan, "CARD");
        postToken("token_stub_" + suffix(), enablePlan.get("gatewayCustomerId").asString(),
                "evt_plan_confirm_" + suffix(), "token.confirmed", "confirmed");
        ResponseEntity<JsonNode> upgrade = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", "PROFESSIONAL", "billingCycle", "MONTHLY"), plan.token());
        assertThat(upgrade.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(mandateStatus(plan.tenantId())).isEqualTo("CANCELLED");
        assertThat(owner.queryForObject("""
                SELECT cancel_reason FROM polar_billing.billing_mandates WHERE tenant_id = ?
                """, String.class, plan.tenantId())).isEqualTo("PLAN_CHANGED");

        // A charge above the consented maximum needs new consent and is not started.
        Session max = registerAndLogin("auto-max");
        activatePaid(max);
        JsonNode enableMax = enableAutopay(max, "UPI");
        postToken("token_stub_" + suffix(), enableMax.get("gatewayCustomerId").asString(),
                "evt_max_confirm_" + suffix(), "token.confirmed", "confirmed");
        movePeriodEndTo(max.tenantId(), LocalDate.now(Pricing.IST).plusDays(1));
        setStarterMonthlyPrice(new BigDecimal("2000.00"));
        triggerJob(max, "BILLING_RECONCILE");
        Map<String, Object> debit = latestDebit(max.tenantId());
        assertThat(debit.get("debit_status")).isEqualTo("NEEDS_CONSENT");
        assertThat(alertCount(max.tenantId(), "AUTOPAY_NEW_CONSENT_REQUIRED")).isEqualTo(1);
        triggerJob(max, "BILLING_RECONCILE");
        assertThat(autopayOrders(max.tenantId())).isZero();
    }

    @Test
    void concurrentJobsCreateOneDebitAndOneOrderPerPeriod() throws Exception {
        Session tenant = registerAndLogin("auto-concurrent");
        activatePaid(tenant);
        JsonNode enable = enableAutopay(tenant, "UPI");
        String token = "token_stub_" + suffix();
        postToken(token, enable.get("gatewayCustomerId").asString(), "evt_conc_confirm_" + suffix(),
                "token.confirmed", "confirmed");
        movePeriodEndTo(tenant.tenantId(), LocalDate.now(Pricing.IST).plusDays(1));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return tenantTx.executeInTenant(tenant.tenantId(),
                        () -> autopayService.processTenant(tenant.tenantId()));
            }));
        }
        start.countDown();
        for (Future<?> future : futures) {
            future.get(30, TimeUnit.SECONDS);
        }
        pool.shutdownNow();
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_autopay_debits WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertThat(autopayOrders(tenant.tenantId())).isZero();

        owner.update("""
                UPDATE polar_billing.billing_autopay_debits
                SET notice_sent_at = CURRENT_TIMESTAMP - INTERVAL '25 hours',
                    charge_not_before = CURRENT_TIMESTAMP - INTERVAL '1 minute'
                WHERE tenant_id = ?
                """, tenant.tenantId());
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(autopayOrders(tenant.tenantId())).isEqualTo(1);
        assertThat(RECURRING_CALLS.get()).isEqualTo(1);
        Map<String, Object> debit = latestDebit(tenant.tenantId());
        addCapturedPayment(debit.get("gateway_order_id").toString(), 149_900L);
        triggerJob(tenant, "BILLING_RECONCILE");
        assertThat(latestDebit(tenant.tenantId()).get("debit_status")).isEqualTo("CAPTURED");
        assertBalancedLedger();
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private void updateSettings(boolean autopayEnabled, String mode) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("billing.gst_rate_percent", 18);
        values.put("billing.sac_code", "");
        values.put("billing.supplier_legal_name", "");
        values.put("billing.supplier_address", "");
        values.put("billing.supplier_state", "");
        values.put("billing.supplier_gstin", "");
        values.put("billing.invoice_prefix", "INV");
        values.put("billing.settings_confirmed", false);
        values.put("billing.mode", mode);
        values.put("billing.live_enabled", false);
        values.put("billing.credit_note_prefix", "CRN");
        values.put("billing.price_notice_days", 30);
        values.put("billing.autopay_enabled", autopayEnabled);
        ResponseEntity<JsonNode> response = platformExchange(HttpMethod.PUT,
                "/api/v1/platform/settings", Map.of("values", values), ownerToken);
        assertThat(response.getStatusCode()).as("update billing settings").isEqualTo(HttpStatus.OK);
    }

    private void setStarterMonthlyPrice(BigDecimal price) {
        int updated = owner.update("""
                UPDATE polar_sys.sys_plan_price_versions
                SET monthly_price = ?
                WHERE plan_id = (SELECT plan_id FROM polar_sys.sys_subscription_plans
                                 WHERE code = 'STARTER')
                  AND effective_from = DATE '2020-01-01'
                """, price);
        assertThat(updated).isEqualTo(1);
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

    private void activatePaid(Session tenant) {
        saveProfile(tenant);
        JsonNode order = createOrder(tenant.token(), "STARTER", "MONTHLY");
        payViaVerify(tenant, order);
    }

    private void payViaVerify(Session tenant, JsonNode order) {
        String orderId = order.get("orderId").asString();
        String gatewayOrderId = order.get("gatewayOrderId").asString();
        long total = order.get("totalPaise").asLong();
        String paymentId = "pay_auto_" + suffix();
        PAYMENTS.put(paymentId, paymentMap(paymentId, gatewayOrderId, total, "captured"));
        String signature = BillingService.hmacHex(gatewayOrderId + "|" + paymentId,
                TEST_KEY_SECRET);
        ResponseEntity<JsonNode> verified = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + orderId + "/verify",
                Map.of("razorpayPaymentId", paymentId,
                        "razorpaySignature", signature,
                        "razorpayOrderId", gatewayOrderId), tenant.token());
        assertThat(verified.getStatusCode()).as("verify payment").isEqualTo(HttpStatus.OK);
    }

    private JsonNode createOrder(String token, String planCode, String cycle) {
        ResponseEntity<JsonNode> response = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", planCode, "billingCycle", cycle), token);
        assertThat(response.getStatusCode()).as("create billing order")
                .isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    private JsonNode enableAutopay(Session tenant, String method) {
        ResponseEntity<JsonNode> response = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/autopay/enable",
                Map.of("method", method, "consent", true), tenant.token());
        assertThat(response.getStatusCode()).as("enable autopay").isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    private JsonNode postToken(String tokenId, String customerId, String eventId,
                               String eventName, String status) {
        String body = "{\"id\":\"" + eventId + "\",\"event\":\"" + eventName + "\","
                + "\"payload\":{\"token\":{\"entity\":{\"id\":\"" + tokenId + "\","
                + "\"customer_id\":\"" + customerId + "\",\"status\":\"" + status + "\","
                + "\"frequency\":\"monthly\"}}}}";
        ResponseEntity<JsonNode> response = postWebhook(body, sign(body));
        assertThat(response.getStatusCode()).as("token webhook " + eventName)
                .isEqualTo(HttpStatus.OK);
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

    private String addCapturedPayment(String gatewayOrderId, long amount) {
        String paymentId = "pay_auto_" + suffix();
        PAYMENTS.put(paymentId, paymentMap(paymentId, gatewayOrderId, amount, "captured"));
        return paymentId;
    }

    private void movePeriodEndTo(UUID tenantId, LocalDate date) {
        int updated = owner.update("""
                UPDATE polar_tenant.tenant_subscriptions
                SET current_period_end = ?
                WHERE tenant_id = ? AND is_deleted = FALSE
                  AND subscription_status IN ('ACTIVE', 'PAST_DUE')
                """, Date.valueOf(date), tenantId);
        assertThat(updated).isGreaterThanOrEqualTo(1);
    }

    private String mandateStatus(UUID tenantId) {
        List<String> rows = owner.queryForList("""
                SELECT mandate_status FROM polar_billing.billing_mandates
                WHERE tenant_id = ? AND is_deleted = FALSE
                ORDER BY created_at DESC LIMIT 1
                """, String.class, tenantId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Map<String, Object> latestDebit(UUID tenantId) {
        return owner.queryForMap("""
                SELECT * FROM polar_billing.billing_autopay_debits
                WHERE tenant_id = ? AND is_deleted = FALSE
                ORDER BY created_at DESC LIMIT 1
                """, tenantId);
    }

    private long autopayOrders(UUID tenantId) {
        return owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_orders
                WHERE tenant_id = ? AND order_kind = 'AUTOPAY' AND is_deleted = FALSE
                """, Long.class, tenantId);
    }

    private long notificationCount(UUID tenantId, String templateCode) {
        return owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = ?
                """, Long.class, tenantId, templateCode);
    }

    private long alertCount(UUID tenantId, String alertType) {
        return owner.queryForObject("""
                SELECT count(*) FROM polar_sys.billing_alerts
                WHERE tenant_id = ? AND alert_type = ?
                """, Long.class, tenantId, alertType);
    }

    private void assertBalancedLedger() {
        ResponseEntity<JsonNode> ledger = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/ledger?bookMode=DEMO", null, ownerToken);
        assertThat(ledger.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ledger.getBody().get("trialBalance").get("balanced").asBoolean()).isTrue();
        assertThat(ledger.getBody().get("trialBalance").get("differencePaise").asLong()).isZero();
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

    private static Instant instant(Object value) {
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toInstant();
        }
        if (value instanceof Instant instant) {
            return instant;
        }
        return Instant.parse(value.toString());
    }

    private static String suffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private static HttpServer startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/v1/customers", exchange -> {
                String path = exchange.getRequestURI().getPath();
                String method = exchange.getRequestMethod();
                if ("POST".equals(method)) {
                    LAST_CUSTOMER_BODY.set(new String(exchange.getRequestBody().readAllBytes(),
                            StandardCharsets.UTF_8));
                    String id = "cust_stub_" + CUSTOMER_COUNTER.incrementAndGet();
                    respond(exchange, 200, "{\"id\":\"" + id + "\",\"entity\":\"customer\"}");
                    return;
                }
                if (path.endsWith("/cancel") && "PUT".equals(method)) {
                    String[] parts = path.split("/");
                    // /v1/customers/{cust}/tokens/{token}/cancel
                    String tokenId = parts[parts.length - 2];
                    synchronized (CANCELLED_TOKENS) {
                        CANCELLED_TOKENS.add(tokenId);
                    }
                    respond(exchange, 200, "{\"status\":\"cancelled\"}");
                    return;
                }
                String[] parts = path.split("/");
                if ("GET".equals(method) && parts.length >= 6 && "tokens".equals(parts[4])) {
                    String tokenId = parts[5];
                    String status = TOKEN_STATES.getOrDefault(tokenId, "confirmed");
                    respond(exchange, 200, "{\"id\":\"" + tokenId + "\",\"status\":\""
                            + status + "\",\"customer_id\":\"" + parts[3] + "\"}");
                    return;
                }
                respond(exchange, 404, "{\"error\":\"not_found\"}");
            });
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
                respond(exchange, 200, "{\"id\":\"" + id + "\",\"amount\":" + amount + "}");
            });
            server.createContext("/v1/payments/create/recurring", exchange -> {
                if (FAIL_NEXT_RECURRING.getAndSet(false)) {
                    exchange.sendResponseHeaders(503, -1);
                    exchange.close();
                    return;
                }
                RECURRING_CALLS.incrementAndGet();
                String id = "pay_rec_" + PAYMENT_COUNTER.incrementAndGet();
                respond(exchange, 200, "{\"id\":\"" + id + "\",\"status\":\"created\"}");
            });
            server.createContext("/v1/payments/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                String method = exchange.getRequestMethod();
                if ("POST".equals(method) && path.endsWith("/refund")) {
                    String id = "rfnd_stub_" + REFUND_COUNTER.incrementAndGet();
                    respond(exchange, 200, "{\"id\":\"" + id + "\",\"status\":\"processed\"}");
                    return;
                }
                if ("GET".equals(method) && path.endsWith("/refunds")) {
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
            server.createContext("/v1/settlements", exchange ->
                    respond(exchange, 200, "{\"items\":[]}"));
            server.setExecutor(Executors.newCachedThreadPool(runnable -> {
                Thread thread = new Thread(runnable, "razorpay-autopay-stub");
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
