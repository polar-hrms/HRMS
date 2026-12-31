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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Stage 2 ledger coverage (G-04, G-22): double-entry postings for invoice,
 * TDS, revenue recognition, credit note, settlement import, append-only
 * journals, DEMO/LIVE separation, CSV export, period close and repeatable
 * backfill. The trial balance must balance to the paise.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class BillingLedgerIT extends Phase9ITSupport {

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

    private String ownerToken;

    @BeforeEach
    void resetSettings() {
        ownerToken = platformAdminToken();
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("billing.gst_rate_percent", 18);
        values.put("billing.sac_code", "998314");
        values.put("billing.supplier_legal_name", "POLAR Demo (Unregistered Concept)");
        values.put("billing.supplier_address", "Demo Address, Hyderabad, Telangana 500001");
        values.put("billing.supplier_state", "Telangana");
        values.put("billing.supplier_gstin", "36AAAAA0000A1Z5");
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
    void trialBalanceBalancesToThePaiseAndBooksAreSeparated() {
        Session tenant = registerAndLogin("ledger-main");
        Map<String, Object> profile = new HashMap<>();
        profile.put("legalName", "Tenant Legal " + tenant.slug());
        profile.put("address", "42 Tenant Road, Hyderabad");
        profile.put("state", "Telangana");
        assertThat(exchange(HttpMethod.PUT, "/api/v1/tenant/billing/profile", profile,
                tenant.token()).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> quote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), tenant.token());
        assertThat(quote.getBody().get("totalPaise").asLong()).isEqualTo(176_882);
        Map<String, Object> offline = new LinkedHashMap<>();
        offline.put("tenantId", tenant.tenantId().toString());
        offline.put("planCode", "STARTER");
        offline.put("billingCycle", "MONTHLY");
        offline.put("reference", "LEDGER-REF-" + UUID.randomUUID().toString().substring(0, 8));
        offline.put("paidOn", LocalDate.now(ZoneId.of("Asia/Kolkata")).toString());
        offline.put("amountPaise", 166_882);
        offline.put("tdsPaise", 10_000);
        ResponseEntity<JsonNode> paid = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/offline-payments", offline, ownerToken);
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String paymentId = paid.getBody().get("payment").get("paymentId").asString();

        // Invoice posting: bank + TDS = deferred revenue + GST output.
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journals
                WHERE book_mode = 'DEMO' AND source_type = 'INVOICE'
                """, Long.class)).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journal_lines l
                JOIN polar_gl.gl_journals j ON j.journal_id = l.journal_id
                JOIN polar_gl.gl_accounts a ON a.account_id = l.account_id
                WHERE j.source_type = 'INVOICE' AND a.account_code = '1200'
                  AND l.debit_paise = 10000
                """, Long.class)).isEqualTo(1);

        // Revenue recognition moves deferred revenue to revenue.
        ResponseEntity<JsonNode> recognized = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/ledger/recognize?bookMode=DEMO&asOf="
                        + quote.getBody().get("periodEnd").asString(),
                Map.of(), ownerToken);
        assertThat(recognized.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(recognized.getBody().get("amountPaise").asLong()).isEqualTo(149_900);

        // Partial goodwill refund posts a credit note reversal journal.
        ResponseEntity<JsonNode> refund = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds",
                Map.of("paymentId", paymentId, "amountPaise", 50_000, "reason", "Goodwill"),
                ownerToken);
        assertThat(refund.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journals
                WHERE book_mode = 'DEMO' AND source_type IN ('INVOICE', 'CREDIT_NOTE',
                    'REVENUE_RECOGNITION')
                """, Long.class)).isEqualTo(3);

        // Settlement import balances clearing against bank and gateway fees.
        Map<String, Object> settlement = new LinkedHashMap<>();
        settlement.put("gateway", "RAZORPAY");
        settlement.put("gatewaySettlementId", "SET-" + UUID.randomUUID().toString().substring(0, 8));
        settlement.put("settlementDate", LocalDate.now(ZoneId.of("Asia/Kolkata")).toString());
        settlement.put("grossPaise", 100_000);
        settlement.put("feePaise", 2_000);
        settlement.put("netPaise", 98_000);
        settlement.put("items", java.util.List.of(Map.of("gatewayPaymentId", "pay_unknown",
                "amountPaise", 100_000, "feePaise", 2_000)));
        ResponseEntity<JsonNode> imported = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/settlements", settlement, ownerToken);
        assertThat(imported.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(imported.getBody().get("journalCreated").asBoolean()).isTrue();
        ResponseEntity<JsonNode> duplicateSettlement = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/settlements", settlement, ownerToken);
        assertThat(duplicateSettlement.getBody().get("duplicate").asBoolean()).isTrue();

        // DEMO trial balance balances to the paise; LIVE book has no entries.
        ResponseEntity<JsonNode> report = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/ledger?bookMode=DEMO", null, ownerToken);
        assertThat(report.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode trial = report.getBody().get("trialBalance");
        assertThat(trial.get("balanced").asBoolean()).isTrue();
        assertThat(trial.get("differencePaise").asLong()).isZero();
        assertThat(trial.get("totalDebitPaise").asLong())
                .isEqualTo(trial.get("totalCreditPaise").asLong())
                .isPositive();
        JsonNode liveReport = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/ledger?bookMode=LIVE", null, ownerToken).getBody();
        assertThat(liveReport.get("trialBalance").get("totalDebitPaise").asLong()).isZero();
        assertThat(liveReport.get("trialBalance").get("totalCreditPaise").asLong()).isZero();

        // Tenant ledger shows only its own postings; export is DEMO-marked.
        ResponseEntity<JsonNode> tenantLedger = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/ledger", null, tenant.token());
        assertThat(tenantLedger.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(tenantLedger.getBody().get("trialBalance").get("balanced").asBoolean())
                .isTrue();
        HttpHeaders headers = jsonHeaders(ownerToken);
        ResponseEntity<String> csv = restTemplate.exchange(
                "/api/v1/platform/billing/ledger/export?bookMode=DEMO",
                HttpMethod.GET, new HttpEntity<>(headers), String.class);
        assertThat(csv.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(csv.getBody()).startsWith("# DEMO - NOT A TAX INVOICE")
                .contains("journalDate,journalId").contains("4000")
                .contains("Revenue - SaaS Subscriptions");

        // Append-only: a posted journal cannot be updated or deleted.
        UUID journalId = owner.queryForObject(
                "SELECT journal_id FROM polar_gl.gl_journals LIMIT 1", UUID.class);
        assertThatThrownBy(() -> owner.update(
                "UPDATE polar_gl.gl_journals SET memo = 'tampered' WHERE journal_id = ?",
                journalId)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> owner.update(
                "DELETE FROM polar_gl.gl_journal_lines WHERE journal_id = ?",
                journalId)).isInstanceOf(org.springframework.dao.DataAccessException.class);

        // Period close is repeatable and reports already closed on retry.
        Map<String, Object> closeBody = new LinkedHashMap<>();
        closeBody.put("bookMode", "DEMO");
        closeBody.put("periodStart", LocalDate.now(ZoneId.of("Asia/Kolkata")).withDayOfMonth(1)
                .toString());
        closeBody.put("periodEnd", LocalDate.now(ZoneId.of("Asia/Kolkata"))
                .withDayOfMonth(LocalDate.now(ZoneId.of("Asia/Kolkata")).lengthOfMonth())
                .toString());
        ResponseEntity<JsonNode> closed = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/ledger/period-close", closeBody, ownerToken);
        assertThat(closed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(closed.getBody().get("alreadyClosed").asBoolean()).isFalse();
        ResponseEntity<JsonNode> closedAgain = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/ledger/period-close", closeBody, ownerToken);
        assertThat(closedAgain.getBody().get("alreadyClosed").asBoolean()).isTrue();
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE action = 'BILLING_PERIOD_CLOSED'
                """, Long.class)).isGreaterThanOrEqualTo(1);

        // Repeatable backfill posts nothing new and reports no guesses.
        ResponseEntity<JsonNode> backfill = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/ledger/backfill", Map.of(), ownerToken);
        assertThat(backfill.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(backfill.getBody().get("invoicesPosted").asInt()).isZero();
        assertThat(backfill.getBody().get("creditNotesPosted").asInt()).isZero();
        assertThat(backfill.getBody().get("unclassified").size()).isZero();
    }
}
