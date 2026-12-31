package com.polar.hrms.billing;

import com.polar.hrms.audit.Phase9ITSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ledger backfill on seeded old records (invoices, payments, TDS partial
 * refunds, comp/manual plan changes) plus classification of old-bug records.
 * Backfill only inserts missing journals; issued documents are never updated.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class BillingBackfillIT extends Phase9ITSupport {

    private static final UUID SYSTEM_ACTOR =
            UUID.fromString("00000000-0000-0000-0000-000000000000");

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
    void seededOldRecordsBackfillTwiceWithoutDuplicatesAndClassifyOldBugs() {
        // A current tenant produces real rows (with journals) used as templates.
        Session template = registerAndLogin("backfill-template");
        saveProfile(template);
        ResponseEntity<JsonNode> paid = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/offline-payments",
                offlineBody(template.tenantId(), 166_882, 10_000,
                        "TEMPLATE-REF-" + UUID.randomUUID().toString().substring(0, 8)),
                ownerToken);
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String templatePaymentId = paid.getBody().get("payment").get("paymentId").asString();
        ResponseEntity<JsonNode> refund = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds",
                Map.of("paymentId", templatePaymentId, "amountPaise", 50_000,
                        "reason", "Template partial refund"), ownerToken);
        assertThat(refund.getStatusCode()).isEqualTo(HttpStatus.OK);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID tOrderId = UUID.fromString(owner.queryForObject(
                "SELECT order_id::text FROM polar_billing.billing_orders WHERE tenant_id = ? ORDER BY created_at DESC LIMIT 1",
                String.class, template.tenantId()));
        UUID tPaymentId = UUID.fromString(templatePaymentId);
        UUID tInvoiceId = UUID.fromString(owner.queryForObject(
                "SELECT invoice_id::text FROM polar_billing.billing_invoices WHERE payment_id = ?",
                String.class, tPaymentId));
        UUID tCreditId = UUID.fromString(owner.queryForObject(
                "SELECT credit_note_id::text FROM polar_billing.billing_credit_notes WHERE payment_id = ?",
                String.class, tPaymentId));

        Session old = registerAndLogin("backfill-old");
        saveProfile(old);
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        UUID oldOrderId = UUID.randomUUID();
        UUID oldPaymentId = UUID.randomUUID();
        UUID oldInvoiceId = UUID.randomUUID();
        UUID oldCreditId = UUID.randomUUID();

        // Clone the old invoice, payment (TDS 10,000), partial refund (50,000)
        // and order without any ledger journals, like pre-ledger data.
        owner.update("""
                INSERT INTO polar_billing.billing_orders
                    (order_id, tenant_id, plan_id, plan_code, plan_name, billing_cycle,
                     order_kind, period_start, period_end, base_amount_paise,
                     proration_credit_paise, taxable_paise, tax_rate_bp, cgst_paise,
                     sgst_paise, igst_paise, total_paise, currency, place_of_supply_state,
                     tax_applied, order_status, gateway, gateway_order_id, test_mode,
                     book_mode, gateway_mode, list_price_paise, created_by, updated_by)
                SELECT ?, ?, plan_id, plan_code, plan_name, billing_cycle, order_kind,
                       period_start, period_end, base_amount_paise, proration_credit_paise,
                       taxable_paise, tax_rate_bp, cgst_paise, sgst_paise, igst_paise,
                       total_paise, currency, place_of_supply_state, tax_applied,
                       order_status, gateway, NULL, test_mode, book_mode, gateway_mode,
                       list_price_paise, created_by, updated_by
                FROM polar_billing.billing_orders WHERE order_id = ?
                """, oldOrderId, old.tenantId(), tOrderId);
        owner.update("""
                INSERT INTO polar_billing.billing_payments
                    (payment_id, tenant_id, order_id, amount_paise, tds_paise, gross_paise,
                     refunded_paise, currency, payment_status, gateway, gateway_payment_id,
                     payment_reference, payment_date, paid_at, notes, book_mode,
                     created_by, updated_by)
                SELECT ?, ?, ?, amount_paise, tds_paise, gross_paise, refunded_paise,
                       currency, payment_status, gateway, gateway_payment_id, ?, payment_date,
                       paid_at, notes, book_mode, created_by, updated_by
                FROM polar_billing.billing_payments WHERE payment_id = ?
                """, oldPaymentId, old.tenantId(), oldOrderId,
                "OLD-REF-" + tag, tPaymentId);
        owner.update("""
                INSERT INTO polar_billing.billing_invoices
                    (invoice_id, tenant_id, order_id, payment_id, invoice_number,
                     financial_year, document_title, invoice_date, supplier_legal_name,
                     supplier_address, supplier_state, supplier_gstin, recipient_legal_name,
                     recipient_address, recipient_state, recipient_gstin,
                     place_of_supply_state, sac_code, plan_code, plan_name, billing_cycle,
                     period_start, period_end, base_amount_paise, proration_credit_paise,
                     taxable_paise, tax_rate_bp, cgst_paise, sgst_paise, igst_paise,
                     total_paise, currency, tax_applied, test_mode, book_mode,
                     authorised_signatory, created_by)
                SELECT ?, ?, ?, ?, ?, financial_year, document_title, invoice_date,
                       supplier_legal_name, supplier_address, supplier_state, supplier_gstin,
                       recipient_legal_name, recipient_address, recipient_state,
                       recipient_gstin, place_of_supply_state, sac_code, plan_code,
                       plan_name, billing_cycle, period_start, period_end,
                       base_amount_paise, proration_credit_paise, taxable_paise,
                       tax_rate_bp, cgst_paise, sgst_paise, igst_paise, total_paise,
                       currency, tax_applied, test_mode, book_mode, authorised_signatory,
                       created_by
                FROM polar_billing.billing_invoices WHERE invoice_id = ?
                """, oldInvoiceId, old.tenantId(), oldOrderId, oldPaymentId,
                "OI" + tag, tInvoiceId);
        owner.update("""
                INSERT INTO polar_billing.billing_credit_notes
                    (credit_note_id, tenant_id, invoice_id, payment_id, credit_note_number,
                     financial_year, credit_note_date, document_title, reason, amount_paise,
                     taxable_reversal_paise, cgst_paise, sgst_paise, igst_paise,
                     total_paise, currency, test_mode, book_mode, gateway_refund_id,
                     gateway_status, idempotency_key, created_by)
                SELECT ?, ?, ?, ?, ?, financial_year, credit_note_date, document_title, ?,
                       amount_paise, taxable_reversal_paise, cgst_paise, sgst_paise,
                       igst_paise, total_paise, currency, test_mode, book_mode, NULL,
                       gateway_status, NULL, created_by
                FROM polar_billing.billing_credit_notes WHERE credit_note_id = ?
                """, oldCreditId, old.tenantId(), oldInvoiceId, oldPaymentId,
                "OCN" + tag, "Old partial refund with TDS", tCreditId);

        // Old zero-value annual-to-higher-monthly upgrade invoice (old G-02 bug).
        UUID zeroOrderId = UUID.randomUUID();
        UUID zeroPaymentId = UUID.randomUUID();
        UUID zeroInvoiceId = UUID.randomUUID();
        owner.update("""
                INSERT INTO polar_billing.billing_orders
                    (order_id, tenant_id, plan_id, plan_code, plan_name, billing_cycle,
                     order_kind, period_start, period_end, base_amount_paise,
                     proration_credit_paise, taxable_paise, tax_rate_bp, cgst_paise,
                     sgst_paise, igst_paise, total_paise, currency, place_of_supply_state,
                     tax_applied, order_status, gateway, test_mode, book_mode,
                     gateway_mode, list_price_paise, created_by, updated_by)
                VALUES (?, ?, (SELECT plan_id FROM polar_sys.sys_subscription_plans
                               WHERE code = 'PROFESSIONAL' AND is_deleted = FALSE),
                        'PROFESSIONAL', 'Professional', 'MONTHLY', 'UPGRADE',
                        CURRENT_DATE, CURRENT_DATE + 30, 399900, 399900, 0, 0, 0, 0, 0, 0,
                        'INR', 'Karnataka', FALSE, 'PAID', 'SIMULATED', FALSE, 'DEMO',
                        'DEMO', 0, ?, ?)
                """, zeroOrderId, old.tenantId(), SYSTEM_ACTOR, SYSTEM_ACTOR);
        owner.update("""
                INSERT INTO polar_billing.billing_payments
                    (payment_id, tenant_id, order_id, amount_paise, tds_paise, gross_paise,
                     refunded_paise, currency, payment_status, gateway, payment_date,
                     paid_at, book_mode, created_by, updated_by)
                VALUES (?, ?, ?, 0, 0, 0, 0, 'INR', 'CAPTURED', 'SIMULATED', CURRENT_DATE,
                        CURRENT_TIMESTAMP, 'DEMO', ?, ?)
                """, zeroPaymentId, old.tenantId(), zeroOrderId, SYSTEM_ACTOR, SYSTEM_ACTOR);
        owner.update("""
                INSERT INTO polar_billing.billing_invoices
                    (invoice_id, tenant_id, order_id, payment_id, invoice_number,
                     financial_year, document_title, invoice_date, supplier_legal_name,
                     supplier_address, supplier_state, supplier_gstin, recipient_legal_name,
                     recipient_address, recipient_state, recipient_gstin,
                     place_of_supply_state, sac_code, plan_code, plan_name, billing_cycle,
                     period_start, period_end, base_amount_paise, proration_credit_paise,
                     taxable_paise, tax_rate_bp, cgst_paise, sgst_paise, igst_paise,
                     total_paise, currency, tax_applied, test_mode, book_mode,
                     authorised_signatory, created_by)
                SELECT ?, ?, ?, ?, ?, financial_year, document_title, invoice_date,
                       supplier_legal_name, supplier_address, supplier_state, supplier_gstin,
                       recipient_legal_name, recipient_address, recipient_state,
                       recipient_gstin, place_of_supply_state, sac_code, 'PROFESSIONAL',
                       'Professional', 'MONTHLY', CURRENT_DATE, CURRENT_DATE + 30,
                       399900, 399900, 0, 0, 0, 0, 0, 0, 'INR', FALSE, FALSE, 'DEMO',
                       authorised_signatory, created_by
                FROM polar_billing.billing_invoices WHERE invoice_id = ?
                """, zeroInvoiceId, old.tenantId(), zeroOrderId, zeroPaymentId,
                "OZ" + tag, tInvoiceId);

        // Old manual/comp plan change: zero-value COMP order, no memo journal.
        UUID compOrderId = UUID.randomUUID();
        owner.update("""
                INSERT INTO polar_billing.billing_orders
                    (order_id, tenant_id, plan_id, plan_code, plan_name, billing_cycle,
                     order_kind, period_start, period_end, base_amount_paise,
                     proration_credit_paise, taxable_paise, tax_rate_bp, cgst_paise,
                     sgst_paise, igst_paise, total_paise, currency, place_of_supply_state,
                     tax_applied, order_status, gateway, test_mode, book_mode,
                     gateway_mode, list_price_paise, comp_reason, comp_approved_by,
                     comp_end_date, created_by, updated_by)
                VALUES (?, ?, (SELECT plan_id FROM polar_sys.sys_subscription_plans
                               WHERE code = 'STARTER' AND is_deleted = FALSE),
                        'STARTER', 'Starter', 'MONTHLY', 'COMP',
                        CURRENT_DATE - 60, CURRENT_DATE - 30, 0, 0, 0, 0, 0, 0, 0, 0,
                        'INR', 'Karnataka', FALSE, 'PAID', 'COMP', FALSE, 'DEMO', 'DEMO',
                        0, 'Legacy board comp', ?, CURRENT_DATE - 30, ?, ?)
                """, compOrderId, old.tenantId(), SYSTEM_ACTOR, SYSTEM_ACTOR, SYSTEM_ACTOR);

        // Cannot be classified: a row with UNCLASSIFIED book mode.
        UUID unclassifiedOrderId = UUID.randomUUID();
        owner.update("""
                INSERT INTO polar_billing.billing_orders
                    (order_id, tenant_id, plan_id, plan_code, plan_name, billing_cycle,
                     order_kind, period_start, period_end, total_paise, currency,
                     order_status, gateway, test_mode, book_mode, gateway_mode,
                     created_by, updated_by)
                VALUES (?, ?, (SELECT plan_id FROM polar_sys.sys_subscription_plans
                               WHERE code = 'STARTER' AND is_deleted = FALSE),
                        'STARTER', 'Starter', 'MONTHLY', 'NEW', CURRENT_DATE,
                        CURRENT_DATE + 30, 0, 'INR', 'PENDING', 'SIMULATED', FALSE,
                        'UNCLASSIFIED', 'DEMO', ?, ?)
                """, unclassifiedOrderId, old.tenantId(), SYSTEM_ACTOR, SYSTEM_ACTOR);

        // Old G-03 bug: ACTIVE period with no paid or comp order covering it.
        Session uncovered = registerAndLogin("backfill-uncovered");
        owner.update("""
                UPDATE polar_tenant.tenant_subscriptions
                SET subscription_status = 'ACTIVE', billing_cycle = 'MONTHLY',
                    current_period_start = CURRENT_DATE,
                    current_period_end = CURRENT_DATE + 30, test_mode = FALSE,
                    updated_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, uncovered.tenantId());

        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journals WHERE tenant_id = ?
                """, Long.class, old.tenantId())).isZero();

        ResponseEntity<JsonNode> first = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/ledger/backfill", Map.of(), ownerToken);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(first.getBody().get("invoicesPosted").asInt()).isEqualTo(2);
        assertThat(first.getBody().get("creditNotesPosted").asInt()).isEqualTo(1);
        assertThat(first.getBody().get("compOrdersPosted").asInt()).isEqualTo(1);
        JsonNode affected = first.getBody().get("affectedOldBugRecords");
        assertThat(affected.get("zeroValueUpgradeInvoices").size()).isEqualTo(1);
        assertThat(affected.get("zeroValueUpgradeInvoices").get(0).get("invoice_id").asString())
                .isEqualTo(zeroInvoiceId.toString());
        assertThat(affected.get("activePeriodsWithoutPaidOrCompOrder").size()).isEqualTo(1);
        assertThat(affected.get("activePeriodsWithoutPaidOrCompOrder").get(0)
                .get("tenant_id").asString()).isEqualTo(uncovered.tenantId().toString());
        assertThat(first.getBody().get("cannotClassify").size()).isEqualTo(1);
        assertThat(first.getBody().get("cannotClassify").get(0).get("table").asString())
                .isEqualTo("billing_orders");
        assertThat(first.getBody().get("cannotClassify").get(0).get("sampleIds").get(0)
                .asString()).isEqualTo(unclassifiedOrderId.toString());

        long journalsAfterFirst = owner.queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journals WHERE tenant_id = ?
                """, Long.class, old.tenantId());
        assertThat(journalsAfterFirst).isEqualTo(4);

        // Run twice: no duplicate journal rows and the report is unchanged.
        ResponseEntity<JsonNode> second = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/ledger/backfill", Map.of(), ownerToken);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(second.getBody().get("invoicesPosted").asInt()).isZero();
        assertThat(second.getBody().get("creditNotesPosted").asInt()).isZero();
        assertThat(second.getBody().get("compOrdersPosted").asInt()).isZero();
        assertThat(second.getBody().get("affectedOldBugRecords")
                .get("zeroValueUpgradeInvoices").size()).isEqualTo(1);
        assertThat(second.getBody().get("affectedOldBugRecords")
                .get("activePeriodsWithoutPaidOrCompOrder").size()).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journals WHERE tenant_id = ?
                """, Long.class, old.tenantId())).isEqualTo(journalsAfterFirst);

        // Journals balance to the paise and include TDS, tax and reversal lines.
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journal_lines l
                JOIN polar_gl.gl_journals j ON j.journal_id = l.journal_id
                JOIN polar_gl.gl_accounts a ON a.account_id = l.account_id
                WHERE j.tenant_id = ? AND j.source_type = 'INVOICE'
                  AND a.account_code = '1200' AND l.debit_paise = 10000
                """, Long.class, old.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journals
                WHERE tenant_id = ? AND source_type = 'CREDIT_NOTE'
                """, Long.class, old.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT SUM(l.debit_paise) FROM polar_gl.gl_journal_lines l
                JOIN polar_gl.gl_journals j ON j.journal_id = l.journal_id
                WHERE j.tenant_id = ? AND j.source_type = 'CREDIT_NOTE'
                """, Long.class, old.tenantId())).isEqualTo(50_000);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journals
                WHERE tenant_id = ? AND source_type = 'COMP'
                  AND memo LIKE '%Legacy board comp%'
                """, Long.class, old.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_gl.gl_journal_lines l
                JOIN polar_gl.gl_journals j ON j.journal_id = l.journal_id
                WHERE j.tenant_id = ? AND j.source_type = 'COMP'
                """, Long.class, old.tenantId())).isZero();

        // Issued documents and payments were not edited by the backfill.
        Map<String, Object> oldInvoice = owner.queryForMap("""
                SELECT base_amount_paise, proration_credit_paise, total_paise
                FROM polar_billing.billing_invoices WHERE invoice_id = ?
                """, oldInvoiceId);
        assertThat(((Number) oldInvoice.get("total_paise")).longValue()).isEqualTo(176_882);
        assertThat(((Number) oldInvoice.get("base_amount_paise")).longValue()).isEqualTo(149_900);
        assertThat(owner.queryForObject("""
                SELECT refunded_paise FROM polar_billing.billing_payments WHERE payment_id = ?
                """, Long.class, oldPaymentId)).isEqualTo(50_000);
        assertThat(owner.queryForObject("""
                SELECT total_paise FROM polar_billing.billing_invoices WHERE invoice_id = ?
                """, Long.class, zeroInvoiceId)).isZero();
        assertThat(owner.queryForObject("""
                SELECT gateway_refund_id FROM polar_billing.billing_credit_notes
                WHERE credit_note_id = ?
                """, String.class, oldCreditId)).isNull();

        ResponseEntity<JsonNode> ledger = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/ledger?bookMode=DEMO", null, ownerToken);
        assertThat(ledger.getBody().get("trialBalance").get("balanced").asBoolean()).isTrue();
        assertThat(ledger.getBody().get("trialBalance").get("differencePaise").asLong()).isZero();
        ResponseEntity<JsonNode> oldLedger = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/ledger", null, old.token());
        assertThat(oldLedger.getBody().get("trialBalance").get("balanced").asBoolean()).isTrue();
        assertThat(oldLedger.getBody().get("trialBalance").get("differencePaise").asLong())
                .isZero();
    }

    private void saveProfile(Session tenant) {
        Map<String, Object> body = new HashMap<>();
        body.put("legalName", "Tenant Legal " + tenant.slug());
        body.put("address", "42 Tenant Road, Hyderabad");
        body.put("state", "Telangana");
        assertThat(exchange(HttpMethod.PUT, "/api/v1/tenant/billing/profile", body,
                tenant.token()).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private Map<String, Object> offlineBody(UUID tenantId, long amountPaise, long tdsPaise,
                                            String reference) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("planCode", "STARTER");
        body.put("billingCycle", "MONTHLY");
        body.put("reference", reference);
        body.put("paidOn", LocalDate.now(ZoneId.of("Asia/Kolkata")).toString());
        body.put("amountPaise", amountPaise);
        body.put("tdsPaise", tdsPaise);
        return body;
    }
}
