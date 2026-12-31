package com.polar.hrms.billing;

import com.polar.hrms.audit.Phase9ITSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Security blocker proof: with the default configuration (no Razorpay keys,
 * simulation disabled) a tenant administrator must not be able to activate a
 * paid plan through /orders/{id}/simulate or /orders/{id}/verify with a
 * simulated signature. Existing PENDING SIMULATED orders must also stay
 * unpayable because simulation is off.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class BillingSimulationDisabledIT extends Phase9ITSupport {

    private static final String OLD_DEFAULT_SIMULATED_SECRET = "local-simulated-billing-secret";

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
        // Default configuration: no Razorpay keys, no simulation flag, no
        // explicit simulated secret.
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    @Test
    void tenantAdminCannotActivatePaidPlanThroughSimulateOrSimulatedVerifyByDefault() {
        Session tenant = registerAndLogin("bill-sim-blocked");
        Map<String, Object> profile = new HashMap<>();
        profile.put("legalName", "Blocked Tenant Pvt Ltd");
        profile.put("address", "1 Blocked Road, Bengaluru");
        profile.put("state", "Karnataka");
        ResponseEntity<JsonNode> saved = exchange(HttpMethod.PUT,
                "/api/v1/tenant/billing/profile", profile, tenant.token());
        assertThat(saved.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Supply a legacy PENDING SIMULATED order for this tenant (as left by
        // older builds) and prove neither endpoint can activate it.
        UUID orderId = insertLegacySimulatedOrder(tenant.tenantId());
        String gatewayOrderId = "order_" + orderId.toString().replace("-", "");

        ResponseEntity<JsonNode> simulated = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + orderId + "/simulate",
                null, tenant.token());
        assertThat(simulated.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(simulated.getBody().get("code").asString())
                .isEqualTo("SIMULATION_DISABLED");

        String forgedSignature = BillingService.hmacHex(
                gatewayOrderId + "|pay_sim_forged", OLD_DEFAULT_SIMULATED_SECRET);
        ResponseEntity<JsonNode> verified = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders/" + orderId + "/verify",
                Map.of("razorpayPaymentId", "pay_sim_forged",
                        "razorpaySignature", forgedSignature,
                        "razorpayOrderId", gatewayOrderId),
                tenant.token());
        assertThat(verified.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(verified.getBody().get("code").asString())
                .isEqualTo("SIMULATION_DISABLED");

        // No gateway and no simulation: an online order is refused; the tenant
        // must pay by offline bank transfer recorded by the platform.
        ResponseEntity<JsonNode> order = exchange(HttpMethod.POST,
                "/api/v1/tenant/billing/orders",
                Map.of("planCode", "STARTER", "billingCycle", "MONTHLY"), tenant.token());
        assertThat(order.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(order.getBody().get("code").asString())
                .isEqualTo("ONLINE_PAYMENT_UNAVAILABLE");

        ResponseEntity<JsonNode> config = exchange(HttpMethod.GET,
                "/api/v1/tenant/billing/config", null, tenant.token());
        assertThat(config.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(config.getBody().get("simulationEnabled").asBoolean()).isFalse();
        assertThat(config.getBody().get("gatewayMode").asString()).isEqualTo("NONE");
        assertThat(config.getBody().get("razorpayConfigured").asBoolean()).isFalse();

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        assertThat(owner.queryForObject("""
                SELECT order_status FROM polar_billing.billing_orders WHERE order_id = ?
                """, String.class, orderId)).isEqualTo("PENDING");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_payments WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isZero();
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_billing.billing_invoices WHERE tenant_id = ?
                """, Long.class, tenant.tenantId())).isZero();
    }

    private UUID insertLegacySimulatedOrder(UUID tenantId) {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Map<String, Object> plan = owner.queryForMap("""
                SELECT plan_id, code, name FROM polar_sys.sys_subscription_plans
                 WHERE code = 'STARTER' AND is_deleted = FALSE
                """);
        UUID orderId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        String gatewayOrderId = "order_" + orderId.toString().replace("-", "");
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("orderId", orderId);
        row.put("tenantId", tenantId);
        row.put("planId", plan.get("plan_id"));
        row.put("planCode", plan.get("code"));
        row.put("planName", plan.get("name"));
        row.put("gatewayOrderId", gatewayOrderId);
        owner.update("""
                INSERT INTO polar_billing.billing_orders
                    (order_id, tenant_id, plan_id, plan_code, plan_name, billing_cycle,
                     order_kind, period_start, period_end, base_amount_paise,
                     proration_credit_paise, taxable_paise, tax_rate_bp, cgst_paise,
                     sgst_paise, igst_paise, total_paise, currency, place_of_supply_state,
                     tax_applied, order_status, gateway, gateway_order_id,
                     created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, 'MONTHLY', 'NEW', ?, ?, 149900, 0, 149900, 0, 0, 0, 0,
                        149900, 'INR', 'Karnataka', FALSE, 'PENDING', 'SIMULATED', ?, ?, ?)
                """, orderId, tenantId, plan.get("plan_id"), plan.get("code"),
                plan.get("name"), Date.valueOf(today), Date.valueOf(today.plusMonths(1)),
                gatewayOrderId, actorId, actorId);
        return orderId;
    }
}
