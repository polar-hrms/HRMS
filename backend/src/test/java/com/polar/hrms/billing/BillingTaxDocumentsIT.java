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

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Stage 4 tax and document coverage (G-06, G-16): DEMO-marked GST register,
 * GSTR-1 and GSTR-3B summary exports, e-invoicing disabled extension point and
 * invoice email to the billing contact.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class BillingTaxDocumentsIT extends Phase9ITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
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
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("billing.gst_rate_percent", 18);
        values.put("billing.sac_code", "998314");
        values.put("billing.supplier_state", "Telangana");
        values.put("billing.supplier_gstin", "36AAAAA0000A1Z5");
        values.put("billing.supplier_legal_name", "POLAR Demo (Unregistered Concept)");
        values.put("billing.supplier_address", "Demo Address, Hyderabad, Telangana 500001");
        values.put("billing.supplier_cin", "U00000TG0000PTC000000");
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
    void gstExportsAreMarkedDemoAndReconcileToInvoicesAndCreditNotes() {
        Session tenant = registerAndLogin("tax-export");
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("legalName", "Telangana Tenant " + tenant.slug());
        profile.put("address", "10 Banjara Hills, Hyderabad");
        profile.put("state", "Telangana");
        profile.put("gstin", "");
        profile.put("billingEmail", "billing@" + tenant.slug() + ".example");
        ResponseEntity<JsonNode> saved = exchange(HttpMethod.PUT,
                "/api/v1/tenant/billing/profile", profile, tenant.token());
        assertThat(saved.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> quote = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/quote",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), tenant.token());
        long total = quote.getBody().get("totalPaise").asLong();
        assertThat(total).isEqualTo(176_882);
        Map<String, Object> offline = new LinkedHashMap<>();
        offline.put("tenantId", tenant.tenantId().toString());
        offline.put("planCode", "STARTER");
        offline.put("billingCycle", "MONTHLY");
        offline.put("reference", "REF-TAX-" + UUID.randomUUID().toString().substring(0, 8));
        offline.put("paidOn", LocalDate.now(ZoneId.of("Asia/Kolkata")).toString());
        offline.put("amountPaise", total);
        offline.put("tdsPaise", 0);
        ResponseEntity<JsonNode> paid = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/offline-payments", offline, ownerToken);
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String invoiceId = paid.getBody().get("invoice").get("invoiceId").asString();
        JsonNode invoice = paid.getBody().get("invoice");
        long taxable = invoice.get("taxablePaise").asLong();
        long cgst = invoice.get("cgstPaise").asLong();
        long sgst = invoice.get("sgstPaise").asLong();
        long igst = invoice.get("igstPaise").asLong();
        assertThat(igst).isZero();
        assertThat(cgst).isPositive().isEqualTo(sgst);
        assertThat(taxable + cgst + sgst).isEqualTo(total);
        assertThat(invoice.get("documentTitle").asString()).contains("DEMO");
        assertThat(invoice.get("sacCode").asString()).isEqualTo("998314");
        assertThat(invoice.get("supplierCin").asString()).isEqualTo("U00000TG0000PTC000000");
        assertThat(invoice.get("placeOfSupplyStateCode").asString()).isEqualTo("36");

        String today = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString();
        ResponseEntity<String> register = platformCsv(
                "/api/v1/platform/billing/gst-register?from=" + today + "&to=" + today);
        assertThat(register.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(register.getBody()).contains("DEMO - NOT A TAX INVOICE");
        assertThat(register.getBody()).contains("INVOICE,INV");
        assertThat(register.getBody()).contains(invoice.get("invoiceNumber").asString());

        // Refund part of the payment: a credit note joins the same DEMO books.
        String paymentId = paid.getBody().get("payment").get("paymentId").asString();
        ResponseEntity<JsonNode> refund = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/refunds",
                Map.of("paymentId", paymentId, "amountPaise", 20_000,
                        "reason", "Goodwill", "idempotencyKey", "TAX-" + UUID.randomUUID()),
                ownerToken);
        assertThat(refund.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode credit = refund.getBody().get("creditNote");
        assertThat(credit.get("documentTitle").asString()).contains("DEMO");
        assertThat(credit.get("creditNoteNumber").asString()).startsWith("CRN");

        ResponseEntity<String> gstr1 = platformCsv(
                "/api/v1/platform/billing/gstr-1?from=" + today + "&to=" + today);
        assertThat(gstr1.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(gstr1.getBody()).contains("DEMO - NOT A TAX INVOICE");
        assertThat(gstr1.getBody()).contains("B2B_INVOICE,INV");
        assertThat(gstr1.getBody()).contains("B2B_CREDIT_NOTE,CRN");
        String invTotalLine = lineStarting(gstr1.getBody(), "TOTAL_INVOICES,");
        List<Long> invTotals = lastNumbers(invTotalLine, 5);
        assertThat(invTotals).containsExactly(taxable, cgst, sgst, igst, total);

        ResponseEntity<String> gstr3b = platformCsv(
                "/api/v1/platform/billing/gstr-3b?from=" + today + "&to=" + today);
        assertThat(gstr3b.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(gstr3b.getBody()).contains("DEMO - NOT A TAX INVOICE");
        assertThat(gstr3b.getBody()).contains("3.1(a)-NET");
        List<Long> net = lastNumbers(lineStarting(gstr3b.getBody(), "3.1(a)-NET,"), 5);
        assertThat(net.get(0)).isEqualTo(taxable - credit.get("taxableReversalPaise").asLong());
        assertThat(net.get(4)).isEqualTo(total - credit.get("totalPaise").asLong());
        List<Long> payable = lastNumbers(lineStarting(gstr3b.getBody(), "NET_PAYABLE,"), 4);
        assertThat(payable.get(0)).isEqualTo(cgst - credit.get("cgstPaise").asLong());
        assertThat(payable.get(3)).isEqualTo(
                (cgst - credit.get("cgstPaise").asLong())
                        + (sgst - credit.get("sgstPaise").asLong())
                        + (igst - credit.get("igstPaise").asLong()));

        // A LIVE export does not mix the DEMO books.
        ResponseEntity<String> live = platformCsv(
                "/api/v1/platform/billing/gstr-1?from=" + today + "&to=" + today
                        + "&bookMode=LIVE");
        assertThat(live.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(live.getBody()).doesNotContain(invoice.get("invoiceNumber").asString());
        assertThat(live.getBody()).doesNotContain("DEMO - NOT A TAX INVOICE");

        // E-invoicing extension point stays disabled.
        ResponseEntity<JsonNode> einvoice = platformExchange(HttpMethod.GET,
                "/api/v1/platform/billing/e-invoice/status", null, ownerToken);
        assertThat(einvoice.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(einvoice.getBody().get("enabled").asBoolean()).isFalse();
        assertThat(einvoice.getBody().get("provider").asString()).isEqualTo("DISABLED");

        // Invoice email goes to the billing contact and is audited.
        ResponseEntity<JsonNode> emailed = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/invoices/" + invoiceId + "/email", null, tenant.token());
        assertThat(emailed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(emailed.getBody().get("status").asString()).isEqualTo("SENT");
        assertThat(emailed.getBody().get("recipient").asString())
                .isEqualTo("billing@" + tenant.slug() + ".example");
        assertThat(emailed.getBody().get("demo").asBoolean()).isTrue();
        ResponseEntity<JsonNode> platformEmail = platformExchange(HttpMethod.POST,
                "/api/v1/platform/billing/invoices/" + invoiceId + "/email", Map.of(), ownerToken);
        assertThat(platformEmail.getStatusCode()).isEqualTo(HttpStatus.OK);
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'BILLING_INVOICE_EMAILED'
                """, Long.class, tenant.tenantId())).isEqualTo(2);
    }

    private ResponseEntity<String> platformCsv(String path) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(ownerToken);
        headers.setAccept(List.of(MediaType.TEXT_PLAIN, MediaType.APPLICATION_JSON));
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private static String lineStarting(String csv, String prefix) {
        for (String line : csv.split("\\R")) {
            if (line.startsWith(prefix)) {
                return line;
            }
        }
        throw new AssertionError("No line starts with " + prefix + " in:\n" + csv);
    }

    private static List<Long> lastNumbers(String line, int count) {
        String[] parts = line.split(",");
        List<Long> values = new ArrayList<>();
        for (int i = parts.length - 1; i >= 0 && values.size() < count; i--) {
            try {
                values.add(0, Long.parseLong(parts[i].trim()));
            } catch (NumberFormatException ignored) {
                // Headers and currency labels are not numbers.
            }
        }
        assertThat(values).hasSize(count);
        return values;
    }
}
