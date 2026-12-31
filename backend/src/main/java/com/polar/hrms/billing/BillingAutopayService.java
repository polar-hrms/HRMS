package com.polar.hrms.billing;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.billing.BillingDtos.AutopayCancelRequest;
import com.polar.hrms.billing.BillingDtos.AutopayEnableRequest;
import com.polar.hrms.billing.BillingDtos.AutopayEnableResponse;
import com.polar.hrms.billing.BillingDtos.AutopayStatusResponse;
import com.polar.hrms.billing.BillingDtos.WebhookResult;
import com.polar.hrms.billing.BillingSettingsService.BillingSettings;
import com.polar.hrms.billing.Pricing.TaxBreakup;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.tenant.PlatformAdminTransactionCallback;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * G-11: optional monthly auto-pay with Razorpay token-based recurring
 * payments (TEST keys only in this release). POLAR remains the source of
 * truth for amounts, periods, invoices and the ledger. Only gateway customer
 * and token identifiers are stored; no card number or UPI PIN is kept.
 */
@Service
public class BillingAutopayService {

    public static final long MONTHLY_THRESHOLD_PAISE = 1_500_000L; // Rs 15,000 including tax
    public static final long AUTH_AMOUNT_PAISE = 100L; // Rs 1 authorisation payment
    public static final int NOTICE_HOURS = 24;
    public static final int MAX_ATTEMPTS = 3;
    public static final String CONSENT_VERSION = "AUTOPAY-CONSENT-2026-12-31";
    public static final String CANCEL_INSTRUCTIONS =
            "You can cancel auto-pay at any time from Billing > Auto-pay, or from your UPI app or "
                    + "card mandate portal. Cancelling auto-pay stops future automatic debits and "
                    + "does not cancel your subscription.";

    private static final UUID SYSTEM_ACTOR =
            UUID.fromString("00000000-0000-0000-0000-000000000000");
    private static final List<String> ACTIVE_STATUSES =
            List.of("PENDING", "CONFIRMED", "PAUSED");
    private static final List<String> TERMINAL_STATUSES =
            List.of("CANCELLED", "EXPIRED");

    private final JdbcTemplate jdbc;
    private final BillingSettingsService settingsService;
    private final BillingProperties properties;
    private final RazorpayClient razorpay;
    private final TenantAwareTransactionCallback tenantTx;
    private final PlatformAdminTransactionCallback platformTx;
    private final AuditService auditService;
    private final BillingEventService eventService;

    public BillingAutopayService(
            JdbcTemplate jdbc,
            BillingSettingsService settingsService,
            BillingProperties properties,
            RazorpayClient razorpay,
            TenantAwareTransactionCallback tenantTx,
            PlatformAdminTransactionCallback platformTx,
            AuditService auditService,
            BillingEventService eventService) {
        this.jdbc = jdbc;
        this.settingsService = settingsService;
        this.properties = properties;
        this.razorpay = razorpay;
        this.tenantTx = tenantTx;
        this.platformTx = platformTx;
        this.auditService = auditService;
        this.eventService = eventService;
    }

    // ------------------------------------------------------------------
    // Consent and mandate setup
    // ------------------------------------------------------------------

    public AutopayStatusResponse status(UUID tenantId) {
        return tenantTx.executeInTenant(tenantId, () -> {
            BillingSettings settings = settingsService.load();
            boolean featureFlag = settings.autopayEnabled();
            Map<String, Object> mandate = loadActiveMandate(tenantId);
            List<Map<String, Object>> debits = listTenantDebits(tenantId);
            Map<String, Object> nextDebit = null;
            for (Map<String, Object> debit : debits) {
                String status = str(debit.get("status"));
                if ("NOTICE_SENT".equals(status) || "CHARGING".equals(status)
                        || "FAILED".equals(status)) {
                    nextDebit = debit;
                    break;
                }
            }
            String message;
            if (featureFlag) {
                message = "Auto-pay is available. It renews a monthly plan automatically. "
                        + "Charges above Rs 15,000 including tax are never auto-debited.";
            } else if (Boolean.TRUE.equals(isLiveMode(settings))) {
                message = "Auto-pay is not available with LIVE keys in this release.";
            } else {
                message = "Auto-pay is turned off. Renew manually from this screen.";
            }
            long max = mandate == null ? 0L
                    : ((Number) mandate.get("maxAmountPaise")).longValue();
            if (mandate == null) {
                Map<String, Object> sub = queryOne("""
                        SELECT s.plan_id, s.current_period_end
                        FROM polar_tenant.tenant_subscriptions s
                        WHERE s.tenant_id = ? AND s.is_deleted = FALSE
                          AND s.subscription_status IN ('ACTIVE', 'PAST_DUE')
                        ORDER BY s.created_at DESC LIMIT 1
                        """, tenantId);
                Map<String, Object> prof = queryOne("""
                        SELECT state FROM polar_billing.billing_profiles
                        WHERE tenant_id = ? AND is_deleted = FALSE
                        """, tenantId);
                if (sub != null && prof != null) {
                    LocalDate previewDate = date(sub.get("current_period_end"));
                    if (previewDate == null || previewDate.isBefore(LocalDate.now(Pricing.IST))) {
                        previewDate = LocalDate.now(Pricing.IST);
                    }
                    long preview = computeMonthlyCharge(uuid(sub.get("plan_id")), previewDate,
                            settings, prof).totalPaise();
                    max = Math.min(preview, MONTHLY_THRESHOLD_PAISE);
                }
            }
            String consentText = consentText(max, "MONTHLY");
            return new AutopayStatusResponse(
                    featureFlag, properties.isAutopayEnabled(), true, message, mandate,
                    nextDebit, debits, consentText, CANCEL_INSTRUCTIONS,
                    MONTHLY_THRESHOLD_PAISE, "MONTHLY");
        });
    }

    private Boolean isLiveMode(BillingSettings settings) {
        return settings.livePaymentsEnabled() || settings.liveKeysActive()
                || BillingSettingsService.MODE_LIVE.equals(settings.mode())
                || properties.liveConfigured();
    }

    public AutopayEnableResponse enable(UUID tenantId, AutopayEnableRequest request, UUID actorId) {
        return tenantTx.executeInTenant(tenantId, () -> {
            BillingSettings settings = settingsService.load();
            if (Boolean.TRUE.equals(isLiveMode(settings))) {
                audit(tenantId, actorId, "AUTOPAY_REFUSED_LIVE_MODE", tenantId,
                        Map.of("tenantId", tenantId.toString(), "reason", "LIVE_KEYS_REFUSED"));
                throw new BusinessException(HttpStatus.CONFLICT, "AUTOPAY_TEST_MODE_ONLY",
                        "Auto-pay is available only with Razorpay TEST keys in this release");
            }
            if (!settings.autopayEnabled()) {
                throw new BusinessException(HttpStatus.CONFLICT, "AUTOPAY_DISABLED",
                        "Auto-pay is turned off");
            }
            if (!properties.testModeConfigured()) {
                throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "GATEWAY_NOT_CONFIGURED",
                        "Test payment gateway keys are not configured");
            }
            if (!Boolean.TRUE.equals(request.consent())) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "CONSENT_REQUIRED",
                        "Explicit consent is required to enable auto-pay");
            }
            String method = request.method() == null ? "" : request.method().trim().toUpperCase();
            if (!"CARD".equals(method) && !"UPI".equals(method)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_AUTOPAY_METHOD",
                        "Auto-pay method must be CARD or UPI");
            }
            Map<String, Object> profile = queryOne("""
                    SELECT legal_name, address, state, state_code, gstin, billing_email
                    FROM polar_billing.billing_profiles
                    WHERE tenant_id = ? AND is_deleted = FALSE
                    """, tenantId);
            if (profile == null) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "BILLING_PROFILE_REQUIRED",
                        "Save the billing profile before enabling auto-pay");
            }
            Map<String, Object> subscription = queryOne("""
                    SELECT s.subscription_id, s.plan_id, s.subscription_status, s.billing_cycle,
                           s.current_period_start, s.current_period_end, s.cancel_at_period_end,
                           p.code AS plan_code, p.name AS plan_name
                    FROM polar_tenant.tenant_subscriptions s
                    JOIN polar_sys.sys_subscription_plans p ON p.plan_id = s.plan_id
                    WHERE s.tenant_id = ? AND s.is_deleted = FALSE
                      AND s.subscription_status IN ('ACTIVE', 'PAST_DUE')
                    ORDER BY s.created_at DESC LIMIT 1
                    """, tenantId);
            if (subscription == null) {
                throw new BusinessException(HttpStatus.CONFLICT, "SUBSCRIPTION_NOT_ACTIVE",
                        "Auto-pay needs an active paid monthly subscription");
            }
            String cycle = str(subscription.get("billing_cycle"));
            if (!"MONTHLY".equalsIgnoreCase(cycle)) {
                throw new BusinessException(HttpStatus.CONFLICT, "AUTOPAY_ANNUAL_NOT_SUPPORTED",
                        "Annual plans stay manual. Auto-pay is for monthly plans only.");
            }
            if (Boolean.TRUE.equals(subscription.get("cancel_at_period_end"))) {
                throw new BusinessException(HttpStatus.CONFLICT, "SUBSCRIPTION_CANCELLING",
                        "The subscription is scheduled to cancel; auto-pay is not available");
            }
            if (loadActiveMandate(tenantId) != null) {
                throw new BusinessException(HttpStatus.CONFLICT, "AUTOPAY_ALREADY_ENABLED",
                        "Auto-pay is already enabled or pending for this tenant");
            }
            LocalDate today = LocalDate.now(Pricing.IST);
            LocalDate periodStart = date(subscription.get("current_period_end"));
            if (!today.isBefore(periodStart)) {
                periodStart = today;
            }
            UUID planId = uuid(subscription.get("plan_id"));
            Charge charge = computeMonthlyCharge(planId, periodStart, settings, profile);
            if (charge.totalPaise() > MONTHLY_THRESHOLD_PAISE) {
                throw new BusinessException(HttpStatus.CONFLICT, "AUTOPAY_ABOVE_THRESHOLD",
                        "A monthly charge above Rs 15,000 including tax is never auto-debited. "
                                + "Use the manual payment flow.");
            }
            String bookMode = settings.mode();
            UUID mandateId = UUID.randomUUID();
            String consentText = consentText(charge.totalPaise(), "MONTHLY");
            Map<String, Object> tenantRow = queryOne("""
                    SELECT business_email, contact_number FROM polar_tenant.tenant_tenants
                    WHERE tenant_id = ?
                    """, tenantId);
            String email = profile.get("billing_email") == null ? null
                    : str(profile.get("billing_email"));
            if (email == null && tenantRow != null) {
                email = str(tenantRow.get("business_email"));
            }
            String contact = tenantRow == null ? null : str(tenantRow.get("contact_number"));
            if (contact != null) {
                contact = contact.replaceAll("[\\s-]", "");
            }
            String customerId = razorpay.createCustomer(str(profile.get("legal_name")), email,
                    contact, tenantId, bookMode);
            long expireEpoch = Instant.now().plus(3650, ChronoUnit.DAYS).getEpochSecond();
            String authOrderId;
            try {
                authOrderId = razorpay.createMandateAuthOrder(mandateId, AUTH_AMOUNT_PAISE,
                        charge.totalPaise(), expireEpoch, customerId, method,
                        str(subscription.get("plan_code")), bookMode);
            } catch (RuntimeException ex) {
                throw ex;
            }
            jdbc.update("""
                    INSERT INTO polar_billing.billing_mandates
                        (mandate_id, tenant_id, gateway, gateway_customer_id, method,
                         mandate_status, max_amount_paise, frequency, currency, plan_id,
                         plan_code, plan_name, billing_cycle, consent_given, consent_text,
                         consented_by, consented_at, gateway_auth_order_id, expires_at,
                         status_changed_at, test_mode, book_mode, created_by, updated_by)
                    VALUES (?, ?, 'RAZORPAY', ?, ?, 'PENDING', ?, 'MONTHLY', 'INR', ?, ?, ?,
                            'MONTHLY', TRUE, ?, ?, CURRENT_TIMESTAMP, ?, ?, CURRENT_TIMESTAMP,
                            TRUE, ?, ?, ?)
                    """, mandateId, tenantId, customerId, method, charge.totalPaise(), planId,
                    str(subscription.get("plan_code")), str(subscription.get("plan_name")),
                    consentText, actorId, authOrderId,
                    Timestamp.from(Instant.ofEpochSecond(expireEpoch)), bookMode, actorId, actorId);
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("tenantId", tenantId.toString());
            meta.put("mandateId", mandateId.toString());
            meta.put("method", method);
            meta.put("maxAmountPaise", charge.totalPaise());
            meta.put("frequency", "MONTHLY");
            meta.put("consentVersion", CONSENT_VERSION);
            meta.put("consentText", consentText);
            meta.put("consentedBy", actorId.toString());
            audit(tenantId, actorId, "AUTOPAY_ENABLED", mandateId, meta);
            audit(tenantId, actorId, "AUTOPAY_CONSENT_RECORDED", mandateId, meta);
            return new AutopayEnableResponse(mandateId, "PENDING", method, charge.totalPaise(),
                    "MONTHLY", properties.getRazorpayKeyId(), customerId, authOrderId,
                    consentText, CANCEL_INSTRUCTIONS);
        });
    }

    public Map<String, Object> cancel(UUID tenantId, AutopayCancelRequest request, UUID actorId) {
        String reason = request == null || request.reason() == null || request.reason().isBlank()
                ? "Cancelled by tenant" : request.reason().trim();
        return tenantTx.executeInTenant(tenantId, () -> {
            Map<String, Object> mandate = loadActiveMandate(tenantId);
            if (mandate == null) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "MANDATE_NOT_FOUND",
                        "No auto-pay mandate is active or pending");
            }
            UUID mandateId = uuid(mandate.get("mandateId"));
            String customerId = str(mandate.get("gatewayCustomerId"));
            String tokenId = str(mandate.get("gatewayTokenId"));
            String gatewayCancel = "NOT_APPLICABLE";
            if (tokenId != null && !tokenId.isBlank() && customerId != null
                    && !customerId.isBlank()) {
                try {
                    razorpay.cancelToken(customerId, tokenId);
                    gatewayCancel = "CANCELLED";
                } catch (RuntimeException ex) {
                    gatewayCancel = "FAILED";
                    eventService.raiseAlert("AUTOPAY_CANCEL_FAILED", "WARNING", tenantId,
                            "Auto-pay was cancelled locally, but the gateway token cancel failed. "
                                    + "No future debit will be started by POLAR.",
                            Map.of("mandateId", mandateId.toString(),
                                    "tokenId", tokenId));
                }
            }
            int debitsCancelled = cancelPendingDebits(tenantId, mandateId, "AUTOPAY_CANCELLED");
            jdbc.update("""
                    UPDATE polar_billing.billing_mandates
                    SET mandate_status = 'CANCELLED', cancelled_at = CURRENT_TIMESTAMP,
                        cancel_reason = ?, status_changed_at = CURRENT_TIMESTAMP,
                        updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                        row_version = row_version + 1
                    WHERE mandate_id = ? AND mandate_status IN ('PENDING', 'CONFIRMED', 'PAUSED')
                    """, reason, actorId, mandateId);
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("tenantId", tenantId.toString());
            meta.put("mandateId", mandateId.toString());
            meta.put("reason", reason);
            meta.put("gatewayCancel", gatewayCancel);
            meta.put("debitsCancelled", debitsCancelled);
            audit(tenantId, actorId, "AUTOPAY_CANCELLED_BY_TENANT", mandateId, meta);
            notifyAdmins(tenantId, "AUTOPAY_CANCELLED", "Auto-pay cancelled",
                    "Auto-pay is cancelled. Future automatic debits are stopped. "
                            + "Your subscription is not cancelled.");
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("mandateId", mandateId.toString());
            result.put("status", "CANCELLED");
            result.put("gatewayCancel", gatewayCancel);
            result.put("debitsCancelled", debitsCancelled);
            result.put("subscriptionCancelled", false);
            return result;
        });
    }

    /** Revokes the active mandate inside the caller's tenant transaction. */
    public void revokeInCurrentTx(UUID tenantId, String reason, UUID actorId, String auditAction) {
        Map<String, Object> mandate = loadActiveMandate(tenantId);
        if (mandate == null) {
            return;
        }
        UUID mandateId = uuid(mandate.get("mandateId"));
        String tokenId = str(mandate.get("gatewayTokenId"));
        String customerId = str(mandate.get("gatewayCustomerId"));
        String gatewayCancel = "NOT_APPLICABLE";
        if (tokenId != null && !tokenId.isBlank() && customerId != null && !customerId.isBlank()) {
            try {
                razorpay.cancelToken(customerId, tokenId);
                gatewayCancel = "CANCELLED";
            } catch (RuntimeException ex) {
                gatewayCancel = "FAILED";
                eventService.raiseAlert("AUTOPAY_CANCEL_FAILED", "WARNING", tenantId,
                        "Auto-pay was revoked locally, but the gateway token cancel failed.",
                        Map.of("mandateId", mandateId.toString()));
            }
        }
        int debitsCancelled = cancelPendingDebits(tenantId, mandateId, reason);
        jdbc.update("""
                UPDATE polar_billing.billing_mandates
                SET mandate_status = 'CANCELLED', cancelled_at = CURRENT_TIMESTAMP,
                    cancel_reason = ?, status_changed_at = CURRENT_TIMESTAMP,
                    updated_by = ?, updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                WHERE mandate_id = ? AND mandate_status IN ('PENDING', 'CONFIRMED', 'PAUSED')
                """, reason, actorId, mandateId);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("tenantId", tenantId.toString());
        meta.put("mandateId", mandateId.toString());
        meta.put("reason", reason);
        meta.put("gatewayCancel", gatewayCancel);
        meta.put("debitsCancelled", debitsCancelled);
        audit(tenantId, actorId,
                auditAction == null || auditAction.isBlank() ? "AUTOPAY_REVOKED_PLAN_CHANGE"
                        : auditAction,
                mandateId, meta);
    }

    private int cancelPendingDebits(UUID tenantId, UUID mandateId, String reason) {
        List<Map<String, Object>> pending = jdbc.queryForList("""
                SELECT debit_id FROM polar_billing.billing_autopay_debits
                WHERE tenant_id = ? AND mandate_id = ? AND is_deleted = FALSE
                  AND debit_status IN ('NOTICE_SENT', 'FAILED', 'NEEDS_CONSENT')
                FOR UPDATE
                """, tenantId, mandateId);
        for (Map<String, Object> row : pending) {
            cancelDebit(tenantId, uuid(row.get("debit_id")), reason, SYSTEM_ACTOR);
        }
        return pending.size();
    }

    private void cancelDebit(UUID tenantId, UUID debitId, String reason, UUID actorId) {
        int updated = jdbc.update("""
                UPDATE polar_billing.billing_autopay_debits
                SET debit_status = 'CANCELLED', last_error = ?,
                    updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                    row_version = row_version + 1
                WHERE debit_id = ?
                  AND debit_status IN ('NOTICE_SENT', 'FAILED', 'NEEDS_CONSENT')
                """, reason, actorId, debitId);
        if (updated > 0) {
            audit(tenantId, actorId, "AUTOPAY_DEBIT_CANCELLED", debitId,
                    Map.of("tenantId", tenantId.toString(), "debitId", debitId.toString(),
                            "reason", reason == null ? "" : reason));
        }
    }

    // ------------------------------------------------------------------
    // Token webhook state machine
    // ------------------------------------------------------------------

    public WebhookResult handleTokenWebhook(JsonNode root, String stableEventId,
                                            String eventType) {
        JsonNode token = root.path("payload").path("token").path("entity");
        String tokenId = textOrNull(token.path("id"));
        if (tokenId == null || tokenId.isBlank()) {
            return new WebhookResult("IGNORED", eventType, null);
        }
        String customerIdForLookup = textOrNull(token.path("customer_id"));
        Map<String, Object> lookup = platformTx.execute(() -> queryOne("""
                SELECT tenant_id, book_mode FROM polar_billing.billing_mandates
                WHERE is_deleted = FALSE
                  AND (gateway_token_id = ?
                       OR (gateway_customer_id = ? AND mandate_status = 'PENDING'))
                LIMIT 1
                """, tokenId, customerIdForLookup));
        if (lookup == null) {
            return new WebhookResult("IGNORED", eventType, null);
        }
        UUID tenantId = uuid(lookup.get("tenant_id"));
        String bookMode = str(lookup.get("book_mode"));
        String currentMode = settingsService.load().mode();
        if (bookMode != null && !"UNCLASSIFIED".equals(bookMode)
                && !currentMode.equalsIgnoreCase(bookMode)) {
            platformTx.execute(() -> {
                eventService.raiseAlert("WEBHOOK_MODE_MISMATCH", "ERROR", null,
                        "Rejected token webhook for book " + bookMode
                                + " while mode is " + currentMode,
                        Map.of("incomingMode", bookMode, "currentMode", currentMode));
                return null;
            });
            throw new BusinessException(HttpStatus.BAD_REQUEST, "WEBHOOK_MODE_REJECTED",
                    "Webhook book mode does not match the mandate or current billing mode");
        }
        String gatewayStatus = textOrNull(token.path("status"));
        String target = mapTokenStatus(eventType, gatewayStatus);
        if (target == null) {
            return new WebhookResult("IGNORED", eventType, null);
        }
        String customerId = textOrNull(token.path("customer_id"));
        String eventPaymentId = textOrNull(token.path("payment_id"));
        return tenantTx.executeInTenant(tenantId, () -> {
            Map<String, Object> mandate = queryOne("""
                    SELECT * FROM polar_billing.billing_mandates
                    WHERE tenant_id = ? AND is_deleted = FALSE
                      AND (gateway_token_id = ?
                           OR (gateway_customer_id = ? AND mandate_status = 'PENDING'))
                    ORDER BY (gateway_token_id = ?) DESC, created_at DESC
                    LIMIT 1 FOR UPDATE
                    """, tenantId, tokenId, customerId, tokenId);
            if (mandate == null) {
                markEvent(stableEventId, "IGNORED", "Unknown token");
                return new WebhookResult("IGNORED", eventType, null);
            }
            UUID mandateId = uuid(mandate.get("mandate_id"));
            if (mandate.get("gateway_token_id") == null) {
                jdbc.update("""
                        UPDATE polar_billing.billing_mandates
                        SET gateway_token_id = ?, updated_at = CURRENT_TIMESTAMP,
                            row_version = row_version + 1
                        WHERE mandate_id = ? AND gateway_token_id IS NULL
                        """, tokenId, mandateId);
                mandate.put("gateway_token_id", tokenId);
            }
            String current = str(mandate.get("mandate_status"));
            if (current.equals(target) || "REJECTED".equals(target) && "CANCELLED".equals(current)) {
                jdbc.update("""
                        UPDATE polar_billing.billing_mandates
                        SET last_gateway_sync_at = CURRENT_TIMESTAMP
                        WHERE mandate_id = ?
                        """, mandateId);
                markEvent(stableEventId, "PROCESSED", null);
                return new WebhookResult("PROCESSED", eventType, null);
            }
            if (TERMINAL_STATUSES.contains(current) && !TERMINAL_STATUSES.contains(target)) {
                markEvent(stableEventId, "IGNORED", "Out-of-order token event");
                return new WebhookResult("IGNORED", eventType, null);
            }
            if ("REJECTED".equals(current) && ("PENDING".equals(target)
                    || "CONFIRMED".equals(target) || "PAUSED".equals(target))) {
                markEvent(stableEventId, "IGNORED", "Out-of-order token event");
                return new WebhookResult("IGNORED", eventType, null);
            }
            applyMandateStatus(tenantId, mandate, target, customerId, eventPaymentId,
                    SYSTEM_ACTOR);
            markEvent(stableEventId, "PROCESSED", null);
            return new WebhookResult("PROCESSED", eventType, null);
        });
    }

    private String mapTokenStatus(String eventType, String gatewayStatus) {
        String status = gatewayStatus == null ? "" : gatewayStatus.trim().toLowerCase();
        if ("token.confirmed".equals(eventType) || "token.resumed".equals(eventType)) {
            return "CONFIRMED";
        }
        if ("token.rejected".equals(eventType)) {
            return "REJECTED";
        }
        if ("token.paused".equals(eventType)) {
            return "PAUSED";
        }
        if ("token.cancelled".equals(eventType)) {
            return "CANCELLED";
        }
        if ("token.expired".equals(eventType)) {
            return "EXPIRED";
        }
        return switch (status) {
            case "initiated", "created" -> "PENDING";
            case "confirmed", "active", "resumed" -> "CONFIRMED";
            case "rejected", "failed" -> "REJECTED";
            case "paused" -> "PAUSED";
            case "cancelled", "cancellation_initiated", "closed" -> "CANCELLED";
            case "expired" -> "EXPIRED";
            default -> null;
        };
    }

    private void applyMandateStatus(UUID tenantId, Map<String, Object> mandate, String target,
                                    String customerId, String eventPaymentId, UUID actorId) {
        UUID mandateId = uuid(mandate.get("mandate_id"));
        String previous = str(mandate.get("mandate_status"));
        String tokenId = str(mandate.get("gateway_token_id"));
        String newTokenId = tokenId;
        String newCustomer = str(mandate.get("gateway_customer_id"));
        if (newCustomer == null || newCustomer.isBlank()) {
            newCustomer = customerId;
        }
        boolean terminal = "CANCELLED".equals(target) || "EXPIRED".equals(target);
        jdbc.update("""
                UPDATE polar_billing.billing_mandates
                SET mandate_status = ?, status_changed_at = CURRENT_TIMESTAMP,
                    last_gateway_sync_at = CURRENT_TIMESTAMP,
                    gateway_token_id = COALESCE(gateway_token_id, ?),
                    gateway_customer_id = COALESCE(gateway_customer_id, ?),
                    gateway_auth_payment_id = COALESCE(gateway_auth_payment_id, ?),
                    cancelled_at = CASE WHEN ? THEN CURRENT_TIMESTAMP ELSE cancelled_at END,
                    cancel_reason = CASE WHEN ? THEN COALESCE(cancel_reason, ?) ELSE cancel_reason END,
                    updated_by = ?, updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                WHERE mandate_id = ?
                """, target, newTokenId, newCustomer, eventPaymentId, terminal, terminal,
                "TOKEN_" + target, actorId, mandateId);
        int cancelled = 0;
        if (!"CONFIRMED".equals(target)) {
            cancelled = cancelPendingDebits(tenantId, mandateId, "TOKEN_" + target);
        }
        if ("EXPIRED".equals(target)) {
            jdbc.update("""
                    UPDATE polar_billing.billing_mandates
                    SET cancelled_at = COALESCE(cancelled_at, CURRENT_TIMESTAMP),
                        cancel_reason = COALESCE(cancel_reason, 'TOKEN_EXPIRED')
                    WHERE mandate_id = ?
                    """, mandateId);
        }
        String action = switch (target) {
            case "CONFIRMED" -> "AUTOPAY_MANDATE_CONFIRMED";
            case "REJECTED" -> "AUTOPAY_MANDATE_REJECTED";
            case "PAUSED" -> "AUTOPAY_MANDATE_PAUSED";
            case "CANCELLED" -> "AUTOPAY_MANDATE_CANCELLED";
            case "EXPIRED" -> "AUTOPAY_MANDATE_EXPIRED";
            default -> null;
        };
        if (action != null) {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("tenantId", tenantId.toString());
            meta.put("mandateId", mandateId.toString());
            meta.put("fromStatus", previous);
            meta.put("toStatus", target);
            meta.put("debitsCancelled", cancelled);
            audit(tenantId, actorId, action, mandateId, meta);
            eventService.enqueue("AUTOPAY_MANDATE_" + target,
                    "AUTOPAY_MANDATE_" + target + ":" + mandateId + ":" + UUID.randomUUID(),
                    tenantId, mandateId, meta, str(mandate.get("book_mode")));
        }
        if ("CONFIRMED".equals(target)) {
            notifyAdmins(tenantId, "AUTOPAY_MANDATE_CONFIRMED", "Auto-pay is active",
                    "Your monthly auto-pay mandate is confirmed. Charges above Rs 15,000 are "
                            + "never auto-debited. " + CANCEL_INSTRUCTIONS);
        } else if ("PAUSED".equals(target) || "REJECTED".equals(target)
                || "CANCELLED".equals(target) || "EXPIRED".equals(target)) {
            notifyAdmins(tenantId, "AUTOPAY_MANDATE_" + target,
                    "Auto-pay mandate " + target.toLowerCase(),
                    "Auto-pay is not active because the mandate is " + target.toLowerCase()
                            + ". Pay manually to keep access. " + CANCEL_INSTRUCTIONS);
        }
    }

    // ------------------------------------------------------------------
    // Payment hooks called by BillingService
    // ------------------------------------------------------------------

    public void onOrderPaid(Map<String, Object> order, Map<String, Object> paymentRow) {
        UUID tenantId = uuid(order.get("tenant_id"));
        UUID orderId = uuid(order.get("order_id"));
        String kind = str(order.get("order_kind"));
        String paymentId = str(paymentRow.get("gateway_payment_id"));
        UUID localPaymentId = uuid(paymentRow.get("payment_id"));
        if ("AUTOPAY".equals(kind)) {
            Map<String, Object> debit = queryOne("""
                    SELECT * FROM polar_billing.billing_autopay_debits
                    WHERE tenant_id = ? AND order_id = ? AND is_deleted = FALSE FOR UPDATE
                    """, tenantId, orderId);
            if (debit == null) {
                return;
            }
            UUID debitId = uuid(debit.get("debit_id"));
            Map<String, Object> manual = queryOne("""
                    SELECT o.order_id, o.order_kind, p.payment_id, p.gateway_payment_id
                    FROM polar_billing.billing_orders o
                    JOIN polar_billing.billing_payments p
                      ON p.order_id = o.order_id AND p.payment_status <> 'FAILED'
                     AND p.is_deleted = FALSE
                    WHERE o.tenant_id = ? AND o.order_id <> ? AND o.is_deleted = FALSE
                      AND o.order_status = 'PAID' AND o.order_kind <> 'AUTOPAY'
                      AND o.period_start = ? AND o.period_end = ?
                    LIMIT 1
                    """, tenantId, orderId, debit.get("period_start"), debit.get("period_end"));
            if (manual != null) {
                jdbc.update("""
                        UPDATE polar_billing.billing_autopay_debits
                        SET debit_status = 'LATE_SUCCESS', gateway_payment_id = ?,
                            last_error = 'Late success after manual payment', attempt_count = attempt_count + 1,
                            updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                        WHERE debit_id = ?
                        """, paymentId, debitId);
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("tenantId", tenantId.toString());
                meta.put("debitId", debitId.toString());
                meta.put("orderId", orderId.toString());
                meta.put("paymentId", paymentId);
                meta.put("manualOrderId", uuid(manual.get("order_id")).toString());
                meta.put("manualPaymentId", str(manual.get("gateway_payment_id")));
                audit(tenantId, SYSTEM_ACTOR, "AUTOPAY_LATE_SUCCESS", debitId, meta);
                eventService.raiseAlert("AUTOPAY_LATE_SUCCESS", "ERROR", tenantId,
                        "Auto-pay debit was captured after a manual payment for the same period. "
                                + "Owner review and refund by credit note are required.",
                        meta);
                notifyAdmins(tenantId, "AUTOPAY_LATE_SUCCESS", "Auto-pay payment needs review",
                        "An auto-pay payment arrived after your manual payment for the same period. "
                                + "The platform owner will review it and refund it by credit note.");
                eventService.enqueue("AUTOPAY_CHARGE_CAPTURED",
                        "AUTOPAY_LATE_SUCCESS:" + debitId, tenantId, debitId, meta,
                        str(order.get("book_mode")));
                return;
            }
            jdbc.update("""
                    UPDATE polar_billing.billing_autopay_debits
                    SET debit_status = 'CAPTURED', gateway_payment_id = ?, last_error = NULL,
                        attempt_count = attempt_count + 1,
                        updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                    WHERE debit_id = ? AND debit_status IN ('CHARGING', 'NOTICE_SENT', 'FAILED')
                    """, paymentId, debitId);
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("tenantId", tenantId.toString());
            meta.put("debitId", debitId.toString());
            meta.put("orderId", orderId.toString());
            meta.put("paymentId", paymentId);
            meta.put("paymentRowId", localPaymentId == null ? "" : localPaymentId.toString());
            audit(tenantId, SYSTEM_ACTOR, "AUTOPAY_CHARGE_CAPTURED", debitId, meta);
            eventService.enqueue("AUTOPAY_CHARGE_CAPTURED",
                    "AUTOPAY_CHARGE_CAPTURED:" + debitId, tenantId, debitId, meta,
                    str(order.get("book_mode")));
            return;
        }
        // A manual payment for the same period cancels a debit that has not
        // reached the gateway. A debit already CHARGING stays pending/unknown;
        // a late capture is detected in the AUTOPAY branch above.
        List<Map<String, Object>> scheduled = jdbc.queryForList("""
                SELECT debit_id, debit_status FROM polar_billing.billing_autopay_debits
                WHERE tenant_id = ? AND period_start = ? AND period_end = ?
                  AND is_deleted = FALSE
                  AND debit_status IN ('NOTICE_SENT', 'FAILED', 'NEEDS_CONSENT')
                FOR UPDATE
                """, tenantId, order.get("period_start"), order.get("period_end"));
        for (Map<String, Object> row : scheduled) {
            cancelDebit(tenantId, uuid(row.get("debit_id")), "MANUAL_PAYMENT", SYSTEM_ACTOR);
        }
    }

    public void onOrderFailed(Map<String, Object> order, String gatewayPaymentId, String reason) {
        if (!"AUTOPAY".equals(str(order.get("order_kind")))) {
            return;
        }
        UUID tenantId = uuid(order.get("tenant_id"));
        UUID orderId = uuid(order.get("order_id"));
        Map<String, Object> debit = queryOne("""
                SELECT * FROM polar_billing.billing_autopay_debits
                WHERE tenant_id = ? AND order_id = ? AND is_deleted = FALSE FOR UPDATE
                """, tenantId, orderId);
        if (debit == null) {
            return;
        }
        String status = str(debit.get("debit_status"));
        if ("CAPTURED".equals(status) || "LATE_SUCCESS".equals(status)) {
            return;
        }
        UUID debitId = uuid(debit.get("debit_id"));
        jdbc.update("""
                UPDATE polar_billing.billing_orders
                SET order_status = 'FAILED', updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                    row_version = row_version + 1
                WHERE order_id = ? AND order_status = 'PENDING'
                """, SYSTEM_ACTOR, orderId);
        jdbc.update("""
                UPDATE polar_billing.billing_autopay_debits
                SET debit_status = 'FAILED', gateway_payment_id = COALESCE(?, gateway_payment_id),
                    last_error = ?, attempt_count = attempt_count + 1,
                    next_retry_at = CURRENT_TIMESTAMP + INTERVAL '12 hours',
                    updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                WHERE debit_id = ?
                """, gatewayPaymentId, reason == null ? "PAYMENT_FAILED" : reason, debitId);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("tenantId", tenantId.toString());
        meta.put("debitId", debitId.toString());
        meta.put("orderId", orderId.toString());
        meta.put("gatewayPaymentId", gatewayPaymentId == null ? "" : gatewayPaymentId);
        meta.put("reason", reason == null ? "PAYMENT_FAILED" : reason);
        audit(tenantId, SYSTEM_ACTOR, "AUTOPAY_CHARGE_FAILED", debitId, meta);
        eventService.enqueue("AUTOPAY_CHARGE_FAILED", "AUTOPAY_CHARGE_FAILED:" + debitId
                        + ":" + (gatewayPaymentId == null ? "unknown" : gatewayPaymentId),
                tenantId, debitId, meta, str(order.get("book_mode")));
        notifyAdmins(tenantId, "AUTOPAY_CHARGE_FAILED", "Auto-pay payment failed",
                "An automatic payment failed. Pay manually from Billing within the 7-day grace "
                        + "period to avoid a lock. " + CANCEL_INSTRUCTIONS);
    }

    // ------------------------------------------------------------------
    // Scheduled job and reconciliation
    // ------------------------------------------------------------------

    public int processTenant(UUID tenantId) {
        BillingSettings settings = settingsService.load();
        if (!settings.autopayEnabled()) {
            return 0;
        }
        int processed = 0;
        processed += reconcileTokens(tenantId);
        List<Map<String, Object>> mandates = jdbc.queryForList("""
                SELECT * FROM polar_billing.billing_mandates
                WHERE tenant_id = ? AND is_deleted = FALSE
                  AND mandate_status IN ('PENDING', 'CONFIRMED', 'PAUSED')
                ORDER BY created_at LIMIT 5
                """, tenantId);
        if (mandates.isEmpty()) {
            return processed;
        }
        Map<String, Object> subscription = queryOne("""
                SELECT s.subscription_id, s.plan_id, s.subscription_status, s.billing_cycle,
                       s.current_period_start, s.current_period_end, s.cancel_at_period_end,
                       p.code AS plan_code, p.name AS plan_name
                FROM polar_tenant.tenant_subscriptions s
                JOIN polar_sys.sys_subscription_plans p ON p.plan_id = s.plan_id
                WHERE s.tenant_id = ? AND s.is_deleted = FALSE
                ORDER BY s.created_at DESC LIMIT 1
                """, tenantId);
        Map<String, Object> profile = queryOne("""
                SELECT state FROM polar_billing.billing_profiles
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, tenantId);
        LocalDate today = LocalDate.now(Pricing.IST);
        Instant now = Instant.now();
        for (Map<String, Object> mandate : mandates) {
            UUID mandateId = uuid(mandate.get("mandate_id"));
            String mandateStatus = str(mandate.get("mandate_status"));
            if (subscription == null
                    || subscription.get("cancel_at_period_end") != null
                    && Boolean.TRUE.equals(subscription.get("cancel_at_period_end"))
                    || "CANCELLED".equals(str(subscription.get("subscription_status")))) {
                revokeInCurrentTx(tenantId, "SUBSCRIPTION_CANCELLED", SYSTEM_ACTOR,
                        "AUTOPAY_REVOKED_CANCELLATION");
                processed++;
                continue;
            }
            String subscriptionStatus = str(subscription.get("subscription_status"));
            String cycle = str(subscription.get("billing_cycle"));
            UUID planId = uuid(subscription.get("plan_id"));
            if (!"MONTHLY".equalsIgnoreCase(cycle)
                    || !planId.equals(uuid(mandate.get("plan_id")))) {
                revokeInCurrentTx(tenantId, "PLAN_CHANGED", SYSTEM_ACTOR,
                        "AUTOPAY_REVOKED_PLAN_CHANGE");
                processed++;
                continue;
            }
            if (!"CONFIRMED".equals(mandateStatus)) {
                continue;
            }
            if (profile == null) {
                continue;
            }
            LocalDate currentPeriodEnd = date(subscription.get("current_period_end"));
            LocalDate periodStart;
            LocalDate periodEndNew;
            LocalDate priceDate;
            if (("ACTIVE".equals(subscriptionStatus) || "TRIAL".equals(subscriptionStatus))
                    && today.isBefore(currentPeriodEnd)) {
                periodStart = currentPeriodEnd;
                periodEndNew = Pricing.cycleEnd(periodStart, "MONTHLY");
                priceDate = periodStart;
            } else if ("ACTIVE".equals(subscriptionStatus)
                    || "PAST_DUE".equals(subscriptionStatus)) {
                periodStart = today;
                periodEndNew = Pricing.cycleEnd(periodStart, "MONTHLY");
                priceDate = today;
            } else {
                continue;
            }
            boolean withinGrace = !today.isAfter(currentPeriodEnd.plusDays(7));
            if (!withinGrace) {
                continue;
            }
            Charge charge = computeMonthlyCharge(planId, priceDate, settings, profile);
            if (charge.totalPaise() > MONTHLY_THRESHOLD_PAISE) {
                if (!eventService.alertExistsOpen("AUTOPAY_ABOVE_THRESHOLD")) {
                    eventService.raiseAlert("AUTOPAY_ABOVE_THRESHOLD", "INFO", tenantId,
                            "Monthly auto-pay charge is above Rs 15,000 including tax. "
                                    + "Manual payment is required.",
                            Map.of("tenantId", tenantId.toString(),
                                    "amountPaise", charge.totalPaise()));
                    audit(tenantId, SYSTEM_ACTOR, "AUTOPAY_NEEDS_NEW_CONSENT", mandateId,
                            Map.of("tenantId", tenantId.toString(),
                                    "amountPaise", charge.totalPaise(),
                                    "reason", "ABOVE_THRESHOLD"));
                }
                processed++;
                continue;
            }
            Map<String, Object> existing = queryOne("""
                    SELECT * FROM polar_billing.billing_autopay_debits
                    WHERE tenant_id = ? AND period_start = ? AND period_end = ?
                      AND is_deleted = FALSE FOR UPDATE
                    """, tenantId, periodStart, periodEndNew);
            if (existing != null) {
                String status = str(existing.get("debit_status"));
                if ("NOTICE_SENT".equals(status)) {
                    Instant notBefore = instant(existing.get("charge_not_before"));
                    if (!now.isBefore(notBefore)) {
                        processed += initiateCharge(tenantId, mandate, existing, charge,
                                settings, profile, subscription);
                    }
                } else if ("FAILED".equals(status)) {
                    int attempts = ((Number) existing.get("attempt_count")).intValue();
                    Instant nextRetry = existing.get("next_retry_at") == null ? null
                            : instant(existing.get("next_retry_at"));
                    if (attempts < MAX_ATTEMPTS && (nextRetry == null || !now.isBefore(nextRetry))) {
                        Timestamp noticeAt = Timestamp.from(now);
                        Timestamp notBefore = Timestamp.from(now.plus(NOTICE_HOURS, ChronoUnit.HOURS));
                        jdbc.update("""
                                UPDATE polar_billing.billing_autopay_debits
                                SET debit_status = 'NOTICE_SENT', notice_sent_at = ?,
                                    charge_not_before = ?, notice_count = notice_count + 1,
                                    last_error = NULL,
                                    updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                                WHERE debit_id = ?
                                """, noticeAt, notBefore, uuid(existing.get("debit_id")));
                        UUID debitId = uuid(existing.get("debit_id"));
                        Map<String, Object> meta = new LinkedHashMap<>();
                        meta.put("tenantId", tenantId.toString());
                        meta.put("debitId", debitId.toString());
                        meta.put("attempt", attempts + 1);
                        meta.put("amountPaise", longValue(existing.get("amount_paise")));
                        meta.put("noticeSentAt", now.toString());
                        meta.put("chargeNotBefore", notBefore.toInstant().toString());
                        meta.put("frequency", "MONTHLY");
                        meta.put("cancelInstructions", CANCEL_INSTRUCTIONS);
                        audit(tenantId, SYSTEM_ACTOR, "AUTOPAY_RETRY_SCHEDULED", debitId, meta);
                        notifyAdmins(tenantId, "AUTOPAY_RETRY_SCHEDULED",
                                "Auto-pay will retry",
                                "A new 24-hour notice was sent. The payment of "
                                        + formatRupees(longValue(existing.get("amount_paise")))
                                        + " will be attempted after that time. "
                                        + CANCEL_INSTRUCTIONS);
                        processed++;
                    }
                }
                continue;
            }
            Long charging = jdbc.queryForObject("""
                    SELECT count(*) FROM polar_billing.billing_autopay_debits
                    WHERE tenant_id = ? AND is_deleted = FALSE AND debit_status = 'CHARGING'
                    """, Long.class, tenantId);
            if (charging != null && charging > 0) {
                continue;
            }
            Map<String, Object> manualPaid = queryOne("""
                    SELECT o.order_id FROM polar_billing.billing_orders o
                    JOIN polar_billing.billing_payments p
                      ON p.order_id = o.order_id AND p.payment_status <> 'FAILED'
                     AND p.is_deleted = FALSE
                    WHERE o.tenant_id = ? AND o.order_id IS NOT NULL AND o.is_deleted = FALSE
                      AND o.order_status = 'PAID' AND o.order_kind <> 'AUTOPAY'
                      AND o.period_start = ? AND o.period_end = ?
                    LIMIT 1
                    """, tenantId, periodStart, periodEndNew);
            if (manualPaid != null) {
                continue;
            }
            Instant periodStartInstant = periodStart.atStartOfDay(Pricing.IST).toInstant();
            Instant noticeWindow = periodStartInstant.minus(NOTICE_HOURS, ChronoUnit.HOURS);
            if (now.isBefore(noticeWindow)) {
                continue;
            }
            UUID debitId = UUID.randomUUID();
            boolean overMax = charge.totalPaise() > longValue(mandate.get("max_amount_paise"));
            Timestamp noticeAt = Timestamp.from(now);
            Timestamp notBefore = Timestamp.from(now.plus(NOTICE_HOURS, ChronoUnit.HOURS));
            String status = overMax ? "NEEDS_CONSENT" : "NOTICE_SENT";
            int insertedDebit = jdbc.update("""
                    INSERT INTO polar_billing.billing_autopay_debits
                        (debit_id, tenant_id, mandate_id, plan_code, plan_name, billing_cycle,
                         period_start, period_end, amount_paise, debit_status, notice_sent_at,
                         charge_not_before, notice_count, test_mode, book_mode, created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, 'MONTHLY', ?, ?, ?, ?, ?, ?, 1, TRUE, ?, ?, ?)
                    ON CONFLICT DO NOTHING
                    """, debitId, tenantId, mandateId, str(mandate.get("plan_code")),
                    str(mandate.get("plan_name")), periodStart, periodEndNew,
                    charge.totalPaise(), status, noticeAt, notBefore, str(mandate.get("book_mode")),
                    SYSTEM_ACTOR, SYSTEM_ACTOR);
            if (insertedDebit == 0) {
                // Another worker created the one debit for this period first.
                continue;
            }
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("tenantId", tenantId.toString());
            meta.put("debitId", debitId.toString());
            meta.put("mandateId", mandateId.toString());
            meta.put("amountPaise", charge.totalPaise());
            meta.put("maxAmountPaise", longValue(mandate.get("max_amount_paise")));
            meta.put("periodStart", periodStart.toString());
            meta.put("periodEnd", periodEndNew.toString());
            meta.put("frequency", "MONTHLY");
            meta.put("noticeSentAt", now.toString());
            meta.put("chargeNotBefore", notBefore.toInstant().toString());
            meta.put("cancelInstructions", CANCEL_INSTRUCTIONS);
            if (overMax) {
                audit(tenantId, SYSTEM_ACTOR, "AUTOPAY_NEEDS_NEW_CONSENT", debitId, meta);
                eventService.raiseAlert("AUTOPAY_NEW_CONSENT_REQUIRED", "WARNING", tenantId,
                        "Auto-pay charge exceeds the consented maximum. New consent is required; "
                                + "the charge was not started.",
                        meta);
                notifyAdmins(tenantId, "AUTOPAY_NEW_CONSENT_REQUIRED",
                        "New consent needed for auto-pay",
                        "The next monthly charge is above your consented maximum of "
                                + formatRupees(longValue(mandate.get("max_amount_paise")))
                                + ". Auto-pay did not charge. Pay manually or enable auto-pay again.");
            } else {
                audit(tenantId, SYSTEM_ACTOR, "AUTOPAY_NOTICE_SENT", debitId, meta);
                eventService.enqueue("AUTOPAY_NOTICE_SENT", "AUTOPAY_NOTICE_SENT:" + debitId,
                        tenantId, debitId, meta, str(mandate.get("book_mode")));
                notifyAdmins(tenantId, "AUTOPAY_NOTICE_SENT", "Upcoming auto-pay debit",
                        "Auto-pay will debit " + formatRupees(charge.totalPaise())
                                + " monthly for the period " + periodStart + " to " + periodEndNew
                                + ", not before " + notBefore.toInstant()
                                + ". " + CANCEL_INSTRUCTIONS);
            }
            processed++;
        }
        return processed;
    }

    private int initiateCharge(UUID tenantId, Map<String, Object> mandate,
                               Map<String, Object> debit, Charge charge,
                               BillingSettings settings, Map<String, Object> profile,
                               Map<String, Object> subscription) {
        UUID mandateId = uuid(mandate.get("mandate_id"));
        UUID debitId = uuid(debit.get("debit_id"));
        String mandateStatus = str(mandate.get("mandate_status"));
        String tokenId = str(mandate.get("gateway_token_id"));
        String customerId = str(mandate.get("gateway_customer_id"));
        if (!"CONFIRMED".equals(mandateStatus) || tokenId == null || tokenId.isBlank()
                || customerId == null || customerId.isBlank()) {
            return 0;
        }
        long amount = longValue(debit.get("amount_paise"));
        if (amount > MONTHLY_THRESHOLD_PAISE || amount > longValue(mandate.get("max_amount_paise"))) {
            jdbc.update("""
                    UPDATE polar_billing.billing_autopay_debits
                    SET debit_status = 'NEEDS_CONSENT', updated_at = CURRENT_TIMESTAMP,
                        row_version = row_version + 1
                    WHERE debit_id = ?
                    """, debitId);
            audit(tenantId, SYSTEM_ACTOR, "AUTOPAY_NEEDS_NEW_CONSENT", debitId,
                    Map.of("tenantId", tenantId.toString(), "amountPaise", amount));
            return 1;
        }
        Map<String, Object> manualPaid = queryOne("""
                SELECT o.order_id FROM polar_billing.billing_orders o
                JOIN polar_billing.billing_payments p
                  ON p.order_id = o.order_id AND p.payment_status <> 'FAILED' AND p.is_deleted = FALSE
                WHERE o.tenant_id = ? AND o.is_deleted = FALSE AND o.order_status = 'PAID'
                  AND o.order_kind <> 'AUTOPAY'
                  AND o.period_start = ? AND o.period_end = ?
                LIMIT 1
                """, tenantId, debit.get("period_start"), debit.get("period_end"));
        if (manualPaid != null) {
            cancelDebit(tenantId, debitId, "MANUAL_PAYMENT", SYSTEM_ACTOR);
            return 1;
        }
        if (debit.get("order_id") != null) {
            Map<String, Object> previousOrder = queryOne("""
                    SELECT order_status FROM polar_billing.billing_orders WHERE order_id = ?
                    """, debit.get("order_id"));
            String previousStatus = previousOrder == null ? null
                    : str(previousOrder.get("order_status"));
            if ("PENDING".equals(previousStatus) || "PAID".equals(previousStatus)) {
                // An order is pending or paid; let reconciliation resolve it
                // instead of starting a second debit.
                return 0;
            }
        }
        long balance = charge.totalPaise();
        UUID orderId = UUID.randomUUID();
        String bookMode = str(mandate.get("book_mode"));
        Timestamp expiresAt = Timestamp.from(Instant.now().plus(4, ChronoUnit.DAYS));
        jdbc.update("""
                INSERT INTO polar_billing.billing_orders
                    (order_id, tenant_id, plan_id, plan_code, plan_name, billing_cycle, order_kind,
                     period_start, period_end, base_amount_paise, proration_credit_paise,
                     taxable_paise, tax_rate_bp, cgst_paise, sgst_paise, igst_paise, total_paise,
                     currency, place_of_supply_state, tax_applied, order_status, gateway,
                     test_mode, book_mode, gateway_mode, idempotency_key, expires_at,
                     list_price_paise, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, 'MONTHLY', 'AUTOPAY', ?, ?, ?, 0, ?, ?, ?, ?, ?, ?, 'INR',
                        ?, ?, 'PENDING', 'RAZORPAY', TRUE, ?, ?, ?, ?, ?, ?, ?)
                """, orderId, tenantId, uuid(mandate.get("plan_id")), str(mandate.get("plan_code")),
                str(mandate.get("plan_name")), debit.get("period_start"), debit.get("period_end"),
                charge.baseAmountPaise(), charge.taxablePaise(), charge.taxRateBp(),
                charge.cgstPaise(), charge.sgstPaise(), charge.igstPaise(), charge.totalPaise(),
                str(profile.get("state")), charge.taxApplied(), bookMode, bookMode,
                "AUTOPAY:" + debitId + ":" + orderId, expiresAt, charge.baseAmountPaise(),
                SYSTEM_ACTOR, SYSTEM_ACTOR);
        String gatewayOrderId;
        try {
            gatewayOrderId = razorpay.createOrder(orderId, balance,
                    str(mandate.get("plan_code")), bookMode);
        } catch (RuntimeException ex) {
            jdbc.update("""
                    UPDATE polar_billing.billing_orders
                    SET order_status = 'CANCELLED', updated_at = CURRENT_TIMESTAMP,
                        row_version = row_version + 1
                    WHERE order_id = ?
                    """, orderId);
            markDebitFailed(tenantId, debitId, "GATEWAY_ORDER_FAILED", amount, false);
            return 1;
        }
        jdbc.update("""
                UPDATE polar_billing.billing_orders
                SET gateway_order_id = ?, updated_at = CURRENT_TIMESTAMP,
                    row_version = row_version + 1
                WHERE order_id = ?
                """, gatewayOrderId, orderId);
        jdbc.update("""
                UPDATE polar_billing.billing_autopay_debits
                SET order_id = ?, gateway_order_id = ?, debit_status = 'CHARGING',
                    last_error = NULL, updated_at = CURRENT_TIMESTAMP,
                    row_version = row_version + 1
                WHERE debit_id = ?
                """, orderId, gatewayOrderId, debitId);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("tenantId", tenantId.toString());
        meta.put("debitId", debitId.toString());
        meta.put("mandateId", mandateId.toString());
        meta.put("orderId", orderId.toString());
        meta.put("gatewayOrderId", gatewayOrderId);
        meta.put("amountPaise", amount);
        try {
            String gatewayPaymentId = razorpay.createRecurringCharge(gatewayOrderId,
                    customerId, tokenId);
            if (gatewayPaymentId != null) {
                meta.put("gatewayPaymentId", gatewayPaymentId);
                jdbc.update("""
                        UPDATE polar_billing.billing_autopay_debits
                        SET gateway_payment_id = COALESCE(gateway_payment_id, ?)
                        WHERE debit_id = ?
                        """, gatewayPaymentId, debitId);
            }
            audit(tenantId, SYSTEM_ACTOR, "AUTOPAY_CHARGE_INITIATED", debitId, meta);
            eventService.enqueue("AUTOPAY_CHARGE_INITIATED",
                    "AUTOPAY_CHARGE_INITIATED:" + debitId + ":" + UUID.randomUUID(),
                    tenantId, debitId, meta, bookMode);
        } catch (RuntimeException ex) {
            // Outcome is unknown: the gateway may have queued the debit. Keep
            // CHARGING so no second debit is created; reconciliation resolves it.
            jdbc.update("""
                    UPDATE polar_billing.billing_autopay_debits
                    SET last_error = 'GATEWAY_CHARGE_OUTCOME_UNKNOWN',
                        updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                    WHERE debit_id = ?
                    """, debitId);
            meta.put("outcome", "UNKNOWN");
            audit(tenantId, SYSTEM_ACTOR, "AUTOPAY_CHARGE_INITIATED", debitId, meta);
            eventService.raiseAlert("AUTOPAY_CHARGE_UNKNOWN", "WARNING", tenantId,
                    "Recurring charge outcome is unknown. Another debit will not be created "
                            + "until reconciliation resolves it.",
                    meta);
            return 0;
        }
        return 1;
    }

    private void markDebitFailed(UUID tenantId, UUID debitId, String error, long amount,
                                 boolean unknownOutcome) {
        if (unknownOutcome) {
            jdbc.update("""
                    UPDATE polar_billing.billing_autopay_debits
                    SET last_error = ?, updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                    WHERE debit_id = ?
                    """, error, debitId);
            return;
        }
        jdbc.update("""
                UPDATE polar_billing.billing_autopay_debits
                SET debit_status = 'FAILED', last_error = ?, attempt_count = attempt_count + 1,
                    next_retry_at = CURRENT_TIMESTAMP + INTERVAL '6 hours',
                    updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                WHERE debit_id = ?
                """, error, debitId);
        audit(tenantId, SYSTEM_ACTOR, "AUTOPAY_CHARGE_FAILED", debitId,
                Map.of("tenantId", tenantId.toString(), "reason", error,
                        "amountPaise", amount));
    }

    private int reconcileTokens(UUID tenantId) {
        if (!properties.razorpayConfigured()) {
            return 0;
        }
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT * FROM polar_billing.billing_mandates
                WHERE tenant_id = ? AND is_deleted = FALSE
                  AND mandate_status IN ('CONFIRMED', 'PAUSED')
                  AND gateway_token_id IS NOT NULL AND gateway_customer_id IS NOT NULL
                """, tenantId);
        int changed = 0;
        for (Map<String, Object> mandate : rows) {
            UUID mandateId = uuid(mandate.get("mandate_id"));
            String status = str(mandate.get("mandate_status"));
            Instant expiresAt = mandate.get("expires_at") == null ? null
                    : instant(mandate.get("expires_at"));
            if (expiresAt != null && Instant.now().isAfter(expiresAt) && "CONFIRMED".equals(status)) {
                applyMandateStatus(tenantId, mandate, "EXPIRED", null, null, SYSTEM_ACTOR);
                changed++;
                continue;
            }
            try {
                Map<String, Object> remote = razorpay.fetchToken(
                        str(mandate.get("gateway_customer_id")),
                        str(mandate.get("gateway_token_id")));
                String gatewayStatus = str(remote.get("status"));
                if (gatewayStatus == null && remote.get("token") instanceof Map<?, ?> tokenMap) {
                    gatewayStatus = str(tokenMap.get("status"));
                }
                String target = mapTokenStatus("", gatewayStatus);
                if (target != null && !target.equals(status)
                        && !"PENDING".equals(target)) {
                    applyMandateStatus(tenantId, mandate, target,
                            str(remote.get("customer_id")), null, SYSTEM_ACTOR);
                    changed++;
                }
            } catch (RuntimeException ex) {
                if (!eventService.alertExistsOpen("AUTOPAY_TOKEN_RECONCILE_FAILED")) {
                    eventService.raiseAlert("AUTOPAY_TOKEN_RECONCILE_FAILED", "WARNING", tenantId,
                            "Could not reconcile an auto-pay mandate with the gateway.",
                            Map.of("mandateId", mandateId.toString()));
                }
            }
        }
        return changed;
    }

    // ------------------------------------------------------------------
    // Platform views and late-success refund after owner review
    // ------------------------------------------------------------------

    public List<Map<String, Object>> listMandates(UUID tenantId) {
        return platformTx.execute(() -> {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT m.*, t.display_name AS tenant_name, t.slug AS tenant_slug
                    FROM polar_billing.billing_mandates m
                    JOIN polar_tenant.tenant_tenants t ON t.tenant_id = m.tenant_id
                    WHERE (?::uuid IS NULL OR m.tenant_id = ?::uuid) AND m.is_deleted = FALSE
                    ORDER BY m.created_at DESC LIMIT 200
                    """, tenantId, tenantId);
            List<Map<String, Object>> result = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                result.add(mapMandate(row));
            }
            return result;
        });
    }

    public List<Map<String, Object>> listDebits(String status, UUID tenantId) {
        return platformTx.execute(() -> {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT d.*, t.display_name AS tenant_name, t.slug AS tenant_slug
                    FROM polar_billing.billing_autopay_debits d
                    JOIN polar_tenant.tenant_tenants t ON t.tenant_id = d.tenant_id
                    WHERE (?::uuid IS NULL OR d.tenant_id = ?::uuid) AND d.is_deleted = FALSE
                      AND (?::text IS NULL OR UPPER(d.debit_status) = UPPER(?::text))
                    ORDER BY d.created_at DESC LIMIT 200
                    """, tenantId, tenantId, status, status);
            List<Map<String, Object>> result = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                result.add(mapDebit(row));
            }
            return result;
        });
    }

    public Map<String, Object> requireLateSuccessDebit(UUID debitId) {
        return platformTx.execute(() -> {
            Map<String, Object> debit = queryOne("""
                    SELECT d.*, p.payment_id AS local_payment_id, p.amount_paise AS paid_paise
                    FROM polar_billing.billing_autopay_debits d
                    LEFT JOIN polar_billing.billing_payments p
                      ON p.order_id = d.order_id AND p.payment_status <> 'FAILED'
                     AND p.is_deleted = FALSE
                    WHERE d.debit_id = ? AND d.is_deleted = FALSE
                    """, debitId);
            if (debit == null) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "AUTOPAY_DEBIT_NOT_FOUND",
                        "Auto-pay debit was not found");
            }
            if (!"LATE_SUCCESS".equals(str(debit.get("debit_status")))) {
                throw new BusinessException(HttpStatus.CONFLICT, "AUTOPAY_DEBIT_NOT_LATE_SUCCESS",
                        "Only a late auto-pay success after a manual payment can be refunded here");
            }
            return debit;
        });
    }

    public void markRefundedAfterReview(UUID tenantId, UUID debitId, String creditNoteNumber,
                                        UUID actorId) {
        tenantTx.executeInTenant(tenantId, () -> {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("tenantId", tenantId.toString());
            meta.put("debitId", debitId.toString());
            meta.put("creditNoteNumber", creditNoteNumber);
            meta.put("reviewedBy", actorId.toString());
            auditService.recordPlatformTenantEvent(tenantId, actorId, "AUTOPAY_REFUNDED_AFTER_REVIEW",
                    "AUTOPAY", debitId, meta);
            auditService.recordPlatformSystemEvent("AUTOPAY_REFUNDED_AFTER_REVIEW", "AUTOPAY",
                    debitId, meta);
            jdbc.update("""
                    UPDATE polar_billing.billing_autopay_debits
                    SET last_error = COALESCE(last_error, '') || ' | refunded after owner review',
                        updated_by = ?, updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                    WHERE debit_id = ? AND tenant_id = ?
                    """, actorId, debitId, tenantId);
            return null;
        });
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private Map<String, Object> loadActiveMandate(UUID tenantId) {
        Map<String, Object> row = queryOne("""
                SELECT * FROM polar_billing.billing_mandates
                WHERE tenant_id = ? AND is_deleted = FALSE
                  AND mandate_status IN ('PENDING', 'CONFIRMED', 'PAUSED')
                ORDER BY created_at DESC LIMIT 1
                """, tenantId);
        return row == null ? null : mapMandate(row);
    }

    private List<Map<String, Object>> listTenantDebits(UUID tenantId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT * FROM polar_billing.billing_autopay_debits
                WHERE tenant_id = ? AND is_deleted = FALSE
                ORDER BY created_at DESC LIMIT 24
                """, tenantId);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            result.add(mapDebit(row));
        }
        return result;
    }

    private Map<String, Object> mapMandate(Map<String, Object> row) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("mandateId", uuid(row.get("mandate_id")).toString());
        item.put("tenantId", uuid(row.get("tenant_id")).toString());
        if (row.get("tenant_name") != null) {
            item.put("tenantName", row.get("tenant_name"));
            item.put("tenantSlug", row.get("tenant_slug"));
        }
        item.put("method", row.get("method"));
        item.put("status", row.get("mandate_status"));
        item.put("maxAmountPaise", longValue(row.get("max_amount_paise")));
        item.put("frequency", row.get("frequency"));
        item.put("planCode", row.get("plan_code"));
        item.put("planName", row.get("plan_name"));
        item.put("billingCycle", row.get("billing_cycle"));
        item.put("consentGiven", Boolean.TRUE.equals(row.get("consent_given")));
        item.put("consentText", row.get("consent_text"));
        item.put("consentedBy", row.get("consented_by") == null ? null
                : row.get("consented_by").toString());
        item.put("consentedAt", row.get("consented_at"));
        item.put("gatewayCustomerId", row.get("gateway_customer_id"));
        item.put("gatewayTokenId", row.get("gateway_token_id"));
        item.put("gatewayAuthOrderId", row.get("gateway_auth_order_id"));
        item.put("expiresAt", row.get("expires_at"));
        item.put("cancelledAt", row.get("cancelled_at"));
        item.put("cancelReason", row.get("cancel_reason"));
        item.put("statusChangedAt", row.get("status_changed_at"));
        item.put("testMode", Boolean.TRUE.equals(row.get("test_mode")));
        item.put("bookMode", row.get("book_mode"));
        return item;
    }

    private Map<String, Object> mapDebit(Map<String, Object> row) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("debitId", uuid(row.get("debit_id")).toString());
        item.put("tenantId", uuid(row.get("tenant_id")).toString());
        if (row.get("tenant_name") != null) {
            item.put("tenantName", row.get("tenant_name"));
            item.put("tenantSlug", row.get("tenant_slug"));
        }
        item.put("mandateId", uuid(row.get("mandate_id")).toString());
        item.put("orderId", row.get("order_id") == null ? null : row.get("order_id").toString());
        item.put("planCode", row.get("plan_code"));
        item.put("planName", row.get("plan_name"));
        item.put("billingCycle", row.get("billing_cycle"));
        item.put("periodStart", row.get("period_start"));
        item.put("periodEnd", row.get("period_end"));
        item.put("amountPaise", longValue(row.get("amount_paise")));
        item.put("status", row.get("debit_status"));
        item.put("noticeSentAt", row.get("notice_sent_at"));
        item.put("chargeNotBefore", row.get("charge_not_before"));
        item.put("noticeCount", row.get("notice_count"));
        item.put("gatewayOrderId", row.get("gateway_order_id"));
        item.put("gatewayPaymentId", row.get("gateway_payment_id"));
        item.put("attemptCount", row.get("attempt_count"));
        item.put("lastError", row.get("last_error"));
        item.put("nextRetryAt", row.get("next_retry_at"));
        item.put("testMode", Boolean.TRUE.equals(row.get("test_mode")));
        item.put("bookMode", row.get("book_mode"));
        item.put("createdAt", row.get("created_at"));
        return item;
    }

    private Charge computeMonthlyCharge(UUID planId, LocalDate date, BillingSettings settings,
                                        Map<String, Object> profile) {
        long base = priceFor(planId, date);
        long taxable = Math.max(0, base);
        TaxBreakup tax = Pricing.tax(
                taxable,
                settings.supplierHasGstin(),
                settings.gstRatePercent(),
                settings.supplierState(),
                str(profile.get("state")));
        return new Charge(base, tax.taxablePaise(), tax.taxRateBp(), tax.cgstPaise(),
                tax.sgstPaise(), tax.igstPaise(), tax.totalPaise(), tax.taxApplied());
    }

    private long priceFor(UUID planId, LocalDate date) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT monthly_price FROM polar_sys.sys_plan_price_versions
                WHERE plan_id = ? AND effective_from <= ?
                ORDER BY effective_from DESC LIMIT 1
                """, planId, java.sql.Date.valueOf(date));
        if (!rows.isEmpty()) {
            Object monthly = rows.get(0).get("monthly_price");
            if (monthly instanceof java.math.BigDecimal value) {
                return Pricing.toPaise(value);
            }
        }
        java.math.BigDecimal monthly = jdbc.queryForObject("""
                SELECT monthly_price FROM polar_sys.sys_subscription_plans WHERE plan_id = ?
                """, java.math.BigDecimal.class, planId);
        return Pricing.toPaise(monthly == null ? java.math.BigDecimal.ZERO : monthly);
    }

    private String consentText(long maxAmountPaise, String frequency) {
        return "I agree to automatic monthly renewal by " + (frequency.equals("MONTHLY")
                ? "monthly" : frequency) + " debit up to " + formatRupees(maxAmountPaise)
                + " per charge including tax. Charges above Rs 15,000 are never auto-debited. "
                + "I can cancel at any time. " + CANCEL_INSTRUCTIONS
                + " Consent version " + CONSENT_VERSION + ".";
    }

    private static String formatRupees(long paise) {
        return "Rs " + java.math.BigDecimal.valueOf(paise, 2).toPlainString();
    }

    private void audit(UUID tenantId, UUID actorId, String action, UUID entityId,
                       Map<String, Object> metadata) {
        Map<String, Object> meta = new LinkedHashMap<>(metadata);
        meta.put("tenantId", tenantId.toString());
        auditService.recordSystem(tenantId, action, "AUTOPAY", entityId, meta);
        auditService.recordPlatformSystemEvent(action, "AUTOPAY", entityId, meta);
    }

    private void notifyAdmins(UUID tenantId, String templateCode, String title, String body) {
        List<UUID> admins = jdbc.queryForList("""
                SELECT DISTINCT u.tenant_user_id
                FROM polar_tenant.tenant_users u
                JOIN polar_iam.iam_user_role_assignments a
                  ON a.tenant_id = u.tenant_id AND a.tenant_user_id = u.tenant_user_id
                 AND a.is_deleted = FALSE AND a.is_active = TRUE
                JOIN polar_iam.iam_roles r ON r.role_id = a.role_id AND r.is_deleted = FALSE
                WHERE u.tenant_id = ? AND u.is_deleted = FALSE AND u.is_active = TRUE
                  AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN')
                """, UUID.class, tenantId);
        for (UUID adminId : admins) {
            jdbc.update("""
                    INSERT INTO polar_notif.notif_notifications
                        (notification_id, tenant_id, user_id, template_code, title, body,
                         entity_type, entity_id, action_url, is_read, created_at)
                    VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, 'SUBSCRIPTION', ?, ?, FALSE,
                            CURRENT_TIMESTAMP)
                    ON CONFLICT DO NOTHING
                    """, tenantId, adminId, templateCode, title, body, tenantId,
                    "/dashboard/settings/billing");
        }
    }

    private void markEvent(String eventId, String status, String error) {
        jdbc.update("""
                UPDATE polar_sys.billing_webhook_events
                SET process_status = ?, error_message = ?, processed_at = CURRENT_TIMESTAMP
                WHERE gateway = 'RAZORPAY' AND event_id = ?
                """, status, error == null ? null : error.substring(0, Math.min(500, error.length())),
                eventId);
    }

    private Map<String, Object> queryOne(String sql, Object... args) {
        List<Map<String, Object>> rows = jdbc.queryForList(sql, args);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static UUID uuid(Object value) {
        if (value == null) return null;
        if (value instanceof UUID u) return u;
        return UUID.fromString(value.toString());
    }

    private static String str(Object value) {
        return value == null ? null : value.toString();
    }

    private static String textOrNull(JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull() ? null : node.asString();
    }

    private static long longValue(Object value) {
        if (value == null) return 0L;
        if (value instanceof Number n) return n.longValue();
        return Long.parseLong(value.toString());
    }

    private static LocalDate date(Object value) {
        if (value == null) return null;
        if (value instanceof LocalDate d) return d;
        if (value instanceof java.sql.Date d) return d.toLocalDate();
        return LocalDate.parse(value.toString());
    }

    private static Instant instant(Object value) {
        if (value == null) return null;
        if (value instanceof Instant i) return i;
        if (value instanceof Timestamp t) return t.toInstant();
        return Instant.parse(value.toString());
    }

    private record Charge(
            long baseAmountPaise,
            long taxablePaise,
            int taxRateBp,
            long cgstPaise,
            long sgstPaise,
            long igstPaise,
            long totalPaise,
            boolean taxApplied) {
    }
}
