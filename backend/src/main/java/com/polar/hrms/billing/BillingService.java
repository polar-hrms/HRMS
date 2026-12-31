package com.polar.hrms.billing;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.auth.service.EmailService;
import com.polar.hrms.billing.BillingDtos.BillingConfigResponse;
import com.polar.hrms.billing.BillingDtos.BillingProfileRequest;
import com.polar.hrms.billing.BillingDtos.BillingProfileResponse;
import com.polar.hrms.billing.BillingDtos.CreateOrderRequest;
import com.polar.hrms.billing.BillingDtos.CreditNoteResponse;
import com.polar.hrms.billing.BillingDtos.InvoiceResponse;
import com.polar.hrms.billing.BillingDtos.OfflinePaymentRequest;
import com.polar.hrms.billing.BillingDtos.OrderResponse;
import com.polar.hrms.billing.BillingDtos.OverdueTenantResponse;
import com.polar.hrms.billing.BillingDtos.PaymentResponse;
import com.polar.hrms.billing.BillingDtos.PaymentResultResponse;
import com.polar.hrms.billing.BillingDtos.QuoteRequest;
import com.polar.hrms.billing.BillingDtos.QuoteResponse;
import com.polar.hrms.billing.BillingDtos.ReconcileRequest;
import com.polar.hrms.billing.BillingDtos.ReconcileResponse;
import com.polar.hrms.billing.BillingDtos.RefundRequest;
import com.polar.hrms.billing.BillingDtos.RefundResponse;
import com.polar.hrms.billing.BillingDtos.VerifyPaymentRequest;
import com.polar.hrms.billing.BillingDtos.WebhookResult;
import com.polar.hrms.billing.BillingSettingsService.BillingSettings;
import com.polar.hrms.billing.Pricing.TaxBreakup;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.TenantSubscriptionResponse;
import com.polar.hrms.platform.entity.SysSubscriptionPlan;
import com.polar.hrms.platform.entity.TenantSubscription;
import com.polar.hrms.platform.repository.SysSubscriptionPlanRepository;
import com.polar.hrms.platform.repository.TenantSubscriptionRepository;
import com.polar.hrms.platform.service.TenantSubscriptionService;
import com.polar.hrms.tenant.PlatformAdminTransactionCallback;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.entity.Tenant;
import com.polar.hrms.tenant.repository.TenantRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Part A: prepaid tenant billing with Razorpay Checkout, offline bank
 * transfers, immutable GST invoices, credit notes, webhooks and reconciliation.
 * Every amount is set by the server in integer paise.
 */
@Service
public class BillingService {

    private static final List<String> LIVE_STATUSES = List.of(
            TenantSubscription.STATUS_TRIAL,
            TenantSubscription.STATUS_ACTIVE,
            TenantSubscription.STATUS_PAST_DUE);
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final UUID SYSTEM_ACTOR =
            UUID.fromString("00000000-0000-0000-0000-000000000000");
    private static final String GSTIN_PATTERN =
            "^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][0-9A-Z]Z[0-9A-Z]$";

    private final JdbcTemplate jdbc;
    private final JsonMapper objectMapper;
    private final BillingSettingsService settingsService;
    private final BillingProperties properties;
    private final RazorpayClient razorpay;
    private final TenantAwareTransactionCallback tenantTx;
    private final PlatformAdminTransactionCallback platformTx;
    private final AuditService auditService;
    private final TenantSubscriptionService subscriptionService;
    private final TenantSubscriptionRepository subscriptionRepository;
    private final SysSubscriptionPlanRepository planRepository;
    private final TenantRepository tenantRepository;
    private final BillingLedgerService ledgerService;
    private final BillingEventService eventService;
    private final EmailService emailService;
    private final EInvoiceProvider eInvoiceProvider;
    private final BillingAutopayService autopayService;

    public BillingService(
            JdbcTemplate jdbc,
            JsonMapper objectMapper,
            BillingSettingsService settingsService,
            BillingProperties properties,
            RazorpayClient razorpay,
            TenantAwareTransactionCallback tenantTx,
            PlatformAdminTransactionCallback platformTx,
            AuditService auditService,
            TenantSubscriptionService subscriptionService,
            TenantSubscriptionRepository subscriptionRepository,
            SysSubscriptionPlanRepository planRepository,
            TenantRepository tenantRepository,
            BillingLedgerService ledgerService,
            BillingEventService eventService,
            EmailService emailService,
            EInvoiceProvider eInvoiceProvider,
            BillingAutopayService autopayService) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.settingsService = settingsService;
        this.properties = properties;
        this.razorpay = razorpay;
        this.tenantTx = tenantTx;
        this.platformTx = platformTx;
        this.auditService = auditService;
        this.subscriptionService = subscriptionService;
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.tenantRepository = tenantRepository;
        this.ledgerService = ledgerService;
        this.eventService = eventService;
        this.emailService = emailService;
        this.eInvoiceProvider = eInvoiceProvider;
        this.autopayService = autopayService;
    }

    /** E-invoicing extension point status (disabled in this release). */
    public Map<String, Object> eInvoiceStatus() {
        return eInvoiceProvider.status();
    }

    public BillingConfigResponse getConfig() {
        return settingsService.config();
    }

    // ------------------------------------------------------------------
    // Tenant billing profile
    // ------------------------------------------------------------------

    public BillingProfileResponse getProfile(UUID tenantId) {
        return tenantTx.executeInTenant(tenantId, () -> loadProfile(tenantId));
    }

    public BillingProfileResponse updateProfile(
            UUID tenantId, BillingProfileRequest request, UUID actorId) {
        String legalName = request.legalName().trim();
        String address = request.address().trim();
        String state = request.state().trim();
        String gstin = request.gstin() == null || request.gstin().isBlank()
                ? null : request.gstin().trim().toUpperCase(Locale.ROOT);
        if (gstin != null && (!gstin.matches(GSTIN_PATTERN) || !Pricing.gstinChecksumValid(gstin))) {
            throw bad("GSTIN must be a valid 15-character GSTIN with a valid checksum");
        }
        String billingEmail = request.billingEmail() == null || request.billingEmail().isBlank()
                ? null : request.billingEmail().trim().toLowerCase(Locale.ROOT);
        if (billingEmail != null && !billingEmail.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw bad("Billing email is invalid");
        }
        return tenantTx.executeInTenant(tenantId, () -> {
            String stateCode = requireStateCode(state);
            Map<String, Object> existing = queryOne("""
                    SELECT billing_profile_id FROM polar_billing.billing_profiles
                    WHERE tenant_id = ? AND is_deleted = FALSE FOR UPDATE
                    """, tenantId);
            if (existing == null) {
                jdbc.update("""
                        INSERT INTO polar_billing.billing_profiles
                            (tenant_id, legal_name, address, state, state_code, gstin, billing_email,
                             created_by, updated_by)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, tenantId, legalName, address, state, stateCode, gstin, billingEmail,
                        actorId, actorId);
            } else {
                jdbc.update("""
                        UPDATE polar_billing.billing_profiles
                        SET legal_name = ?, address = ?, state = ?, state_code = ?, gstin = ?,
                            billing_email = ?, updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                            row_version = row_version + 1
                        WHERE tenant_id = ? AND is_deleted = FALSE
                        """, legalName, address, state, stateCode, gstin, billingEmail, actorId, tenantId);
            }
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("state", state);
            meta.put("gstinProvided", gstin != null);
            audit(tenantId, actorId, "BILLING_PROFILE_UPDATED", tenantId, meta);
            return loadProfile(tenantId);
        });
    }

    private BillingProfileResponse loadProfile(UUID tenantId) {
        Map<String, Object> row = queryOne("""
                SELECT billing_profile_id, tenant_id, legal_name, address, state, state_code,
                       gstin, billing_email, updated_at
                FROM polar_billing.billing_profiles
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, tenantId);
        if (row == null) {
            return null;
        }
        return new BillingProfileResponse(
                uuid(row.get("billing_profile_id")),
                uuid(row.get("tenant_id")),
                str(row.get("legal_name")),
                str(row.get("address")),
                str(row.get("state")),
                str(row.get("state_code")),
                str(row.get("gstin")),
                str(row.get("billing_email")),
                instant(row.get("updated_at")));
    }

    private String requireStateCode(String state) {
        if (state == null || state.isBlank()) {
            throw bad("State is required");
        }
        List<String> codes = jdbc.query(
                "SELECT state_code FROM polar_sys.sys_gst_states WHERE lower(state_name) = lower(?)",
                (rs, rowNum) -> rs.getString(1), state.trim());
        if (codes.isEmpty()) {
            throw bad("State must be an Indian state or union territory name");
        }
        return codes.get(0);
    }

    // ------------------------------------------------------------------
    // Quotes and orders
    // ------------------------------------------------------------------

    public QuoteResponse quote(UUID tenantId, QuoteRequest request) {
        return tenantTx.executeInTenant(tenantId,
                () -> toQuoteResponse(computeQuote(tenantId, request.planCode(), request.billingCycle())));
    }

    public OrderResponse createOrder(UUID tenantId, CreateOrderRequest request, UUID actorId) {
        return tenantTx.executeInTenant(tenantId, () -> {
            String idemKey = request.idempotencyKey() == null || request.idempotencyKey().isBlank()
                    ? null : request.idempotencyKey().trim();
            if (idemKey != null) {
                Map<String, Object> existing = queryOne("""
                        SELECT * FROM polar_billing.billing_orders
                        WHERE tenant_id = ? AND idempotency_key = ? AND is_deleted = FALSE
                        """, tenantId, idemKey);
                if (existing != null) {
                    audit(tenantId, actorId, "BILLING_ORDER_IDEMPOTENT_REPLAY",
                            uuid(existing.get("order_id")),
                            Map.of("orderId", uuid(existing.get("order_id")).toString()));
                    return toOrderResponse(existing);
                }
            }
            Quote quote = computeQuoteAt(tenantId, request.planCode(), request.billingCycle(),
                    LocalDate.now(Pricing.IST));
            if (request.amountPaise() != null && request.amountPaise() != quote.totalPaise()) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "AMOUNT_MISMATCH",
                        "The amount sent does not match the server-calculated amount");
            }
            if (quote.downgradeScheduled()) {
                List<TenantSubscription> live = subscriptionRepository
                        .findLiveForUpdate(tenantId, LIVE_STATUSES);
                if (live.isEmpty()) {
                    throw new BusinessException(HttpStatus.CONFLICT, "SUBSCRIPTION_NOT_FOUND",
                            "No paid subscription is active to change");
                }
                TenantSubscription subscription = live.get(0);
                subscription.schedulePlanChange(quote.planId(), quote.billingCycle(),
                        quote.effectiveDate(), actorId);
                subscriptionRepository.saveAndFlush(subscription);
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("tenantId", tenantId.toString());
                meta.put("planCode", quote.planCode());
                meta.put("billingCycle", quote.billingCycle());
                meta.put("effectiveDate", quote.effectiveDate().toString());
                audit(tenantId, actorId,
                        "CYCLE_CHANGE".equals(quote.orderKind())
                                ? "BILLING_PLAN_CYCLE_CHANGE_SCHEDULED"
                                : "BILLING_PLAN_DOWNGRADE_SCHEDULED",
                        tenantId, meta);
                autopayService.revokeInCurrentTx(tenantId, "PLAN_CHANGED", actorId,
                        "AUTOPAY_REVOKED_PLAN_CHANGE");
                return new OrderResponse(null, tenantId, quote.planCode(), quote.planName(),
                        quote.billingCycle(), quote.orderKind(), quote.periodStart(), quote.periodEnd(),
                        quote.baseAmountPaise(), quote.prorationCreditPaise(), quote.taxablePaise(),
                        quote.taxRateBp(), quote.cgstPaise(), quote.sgstPaise(), quote.igstPaise(),
                        quote.totalPaise(), quote.taxApplied(), quote.currency(), "SCHEDULED",
                        "NONE", null, null, true, quote.effectiveDate(), Instant.now(), false);
            }
            BillingSettings settings = quote.settings();
            String gateway = settings.gatewayMode();
            if ("NONE".equals(gateway)) {
                if (BillingSettingsService.MODE_LIVE.equals(settings.mode())) {
                    throw new BusinessException(HttpStatus.CONFLICT, "LIVE_MODE_NOT_READY",
                            "LIVE billing is refused until the owner switch is on, real legal fields "
                                    + "are confirmed and dummy values are removed");
                }
                throw new BusinessException(HttpStatus.CONFLICT, "ONLINE_PAYMENT_UNAVAILABLE",
                        "Online payment is not available. Pay by bank transfer; the platform owner "
                                + "records the offline payment.");
            }
            boolean testMode = "RAZORPAY".equals(gateway) && settings.testMode();
            if ("RAZORPAY".equals(gateway) && !testMode && !properties.liveConfigured()) {
                throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "GATEWAY_NOT_CONFIGURED",
                        "Live payment gateway keys are not configured");
            }
            if ("RAZORPAY".equals(gateway) && testMode && !properties.testModeConfigured()) {
                throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "GATEWAY_NOT_CONFIGURED",
                        "Test payment gateway keys are not configured");
            }
            String bookMode = settings.mode();
            UUID orderId = UUID.randomUUID();
            String gatewayOrderId = "order_" + orderId.toString().replace("-", "");
            Timestamp expiresAt = Timestamp.from(Instant.now().plus(7, ChronoUnit.DAYS));
            int inserted = jdbc.update("""
                    INSERT INTO polar_billing.billing_orders
                        (order_id, tenant_id, plan_id, plan_code, plan_name, billing_cycle,
                         order_kind, period_start, period_end, base_amount_paise,
                         proration_credit_paise, taxable_paise, tax_rate_bp, cgst_paise,
                         sgst_paise, igst_paise, total_paise, currency, place_of_supply_state,
                         tax_applied, order_status, gateway, gateway_order_id, test_mode,
                         book_mode, gateway_mode, idempotency_key, expires_at, list_price_paise,
                         created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING',
                            ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (tenant_id, idempotency_key)
                        WHERE idempotency_key IS NOT NULL AND is_deleted = FALSE
                    DO NOTHING
                    """, orderId, tenantId, quote.planId(), quote.planCode(), quote.planName(),
                    quote.billingCycle(), quote.orderKind(), quote.periodStart(), quote.periodEnd(),
                    quote.baseAmountPaise(), quote.prorationCreditPaise(), quote.taxablePaise(),
                    quote.taxRateBp(), quote.cgstPaise(), quote.sgstPaise(), quote.igstPaise(),
                    quote.totalPaise(), "INR", quote.recipientState(), quote.taxApplied(),
                    gateway, "RAZORPAY".equals(gateway) ? null : gatewayOrderId, testMode,
                    bookMode, bookMode, idemKey, expiresAt, quote.listPricePaise(),
                    actorId, actorId);
            if (inserted == 0 && idemKey != null) {
                Map<String, Object> concurrent = queryOne("""
                        SELECT * FROM polar_billing.billing_orders
                        WHERE tenant_id = ? AND idempotency_key = ? AND is_deleted = FALSE
                        """, tenantId, idemKey);
                if (concurrent != null) {
                    audit(tenantId, actorId, "BILLING_ORDER_IDEMPOTENT_REPLAY",
                            uuid(concurrent.get("order_id")),
                            Map.of("orderId", uuid(concurrent.get("order_id")).toString()));
                    return toOrderResponse(concurrent);
                }
            }
            if ("RAZORPAY".equals(gateway)) {
                try {
                    gatewayOrderId = razorpay.createOrder(orderId, quote.totalPaise(), quote.planCode(), bookMode);
                } catch (RuntimeException ex) {
                    jdbc.update("""
                            UPDATE polar_billing.billing_orders
                            SET order_status = 'CANCELLED', updated_by = ?,
                                updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                            WHERE order_id = ?
                            """, actorId, orderId);
                    audit(tenantId, actorId, "BILLING_ORDER_CANCELLED", orderId,
                            Map.of("orderId", orderId.toString(), "reason", "GATEWAY_ORDER_FAILED"));
                    throw ex;
                }
                jdbc.update("""
                        UPDATE polar_billing.billing_orders
                        SET gateway_order_id = ?, updated_at = CURRENT_TIMESTAMP,
                            row_version = row_version + 1
                        WHERE order_id = ?
                        """, gatewayOrderId, orderId);
            }
            if ("UPGRADE".equals(quote.orderKind())) {
                autopayService.revokeInCurrentTx(tenantId, "PLAN_CHANGED", actorId,
                        "AUTOPAY_REVOKED_PLAN_CHANGE");
            }
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("tenantId", tenantId.toString());
            meta.put("orderId", orderId.toString());
            meta.put("planCode", quote.planCode());
            meta.put("totalPaise", quote.totalPaise());
            meta.put("gateway", gateway);
            audit(tenantId, actorId, "BILLING_ORDER_CREATED", orderId, meta);
            return toOrderResponse(lockOrder(orderId));
        });
    }

    private OrderResponse toOrderResponse(Map<String, Object> row) {
        String gateway = str(row.get("gateway"));
        boolean razorpay = "RAZORPAY".equals(gateway);
        return new OrderResponse(
                uuid(row.get("order_id")), uuid(row.get("tenant_id")),
                str(row.get("plan_code")), str(row.get("plan_name")),
                str(row.get("billing_cycle")), str(row.get("order_kind")),
                date(row.get("period_start")), date(row.get("period_end")),
                longValue(row.get("base_amount_paise")), longValue(row.get("proration_credit_paise")),
                longValue(row.get("taxable_paise")), (int) longValue(row.get("tax_rate_bp")),
                longValue(row.get("cgst_paise")), longValue(row.get("sgst_paise")),
                longValue(row.get("igst_paise")), longValue(row.get("total_paise")),
                Boolean.TRUE.equals(row.get("tax_applied")), str(row.get("currency")),
                str(row.get("order_status")), gateway, str(row.get("gateway_order_id")),
                razorpay ? properties.getRazorpayKeyId() : null, false, null,
                instant(row.get("created_at")), Boolean.TRUE.equals(row.get("test_mode")));
    }

    private Quote computeQuote(UUID tenantId, String planCode, String billingCycleRaw) {
        return computeQuoteAt(tenantId, planCode, billingCycleRaw, LocalDate.now(Pricing.IST));
    }

    /**
     * Approved pricing rules:
     *  - upgrade: immediate, same billing cycle, positive difference for the
     *    remaining days (never zero for a paid plan);
     *  - downgrade and cycle change: scheduled at period end, activated only
     *    after payment (or an audited comp);
     *  - renewal: starts at the current period end when still inside a paid
     *    period, otherwise today.
     */
    private Quote computeQuoteAt(UUID tenantId, String planCode, String billingCycleRaw,
                                 LocalDate today) {
        String code = normalizeCode(planCode);
        String cycle = normalizeCycle(billingCycleRaw);
        SysSubscriptionPlan target = planRepository.findByCodeAndIsDeletedFalse(code)
                .orElseThrow(() -> bad("Unknown plan code"));
        if (!target.isActive() || !target.isPublicPlan()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "PLAN_NOT_AVAILABLE",
                    "This plan is not available for subscription");
        }
        if ("FREE".equalsIgnoreCase(code) || (target.getMonthlyPrice().signum() <= 0
                && target.getAnnualPrice().signum() <= 0)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "PLAN_NOT_SUBSCRIBEABLE",
                    "The Free plan is trial only and cannot be chosen after expiry");
        }
        BillingSettings settings = settingsService.load();
        BillingProfileResponse profile = loadProfile(tenantId);
        if (profile == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "BILLING_PROFILE_REQUIRED",
                    "Save the billing profile before choosing a paid plan");
        }
        if (profile.gstin() != null && (!profile.gstin().matches(GSTIN_PATTERN)
                || !Pricing.gstinChecksumValid(profile.gstin()))) {
            throw bad("The billing profile GSTIN is invalid");
        }
        LocalDate periodStart = today;
        LocalDate periodEnd = Pricing.cycleEnd(today, cycle);
        String orderKind = "NEW";
        long baseAmount = priceFor(target, cycle, today);
        long listPrice = baseAmount;
        long credit = 0;
        boolean scheduled = false;
        LocalDate effectiveDate = null;
        long targetPriceNow = baseAmount;

        TenantSubscription live = subscriptionRepository
                .findFirstByTenantIdAndSubscriptionStatusInAndIsDeletedFalseOrderByCreatedAtDesc(
                        tenantId, LIVE_STATUSES).orElse(null);
        boolean inPaidPeriod = live != null
                && TenantSubscription.STATUS_ACTIVE.equals(live.getSubscriptionStatus())
                && today.isBefore(live.getCurrentPeriodEnd());
        if (inPaidPeriod) {
            SysSubscriptionPlan currentPlan = planRepository.findById(live.getPlanId()).orElse(null);
            String currentCycle = live.getBillingCycle() == null ? "MONTHLY" : live.getBillingCycle();
            if (currentPlan != null && currentPlan.getPlanId().equals(target.getPlanId())) {
                if (cycle.equals(currentCycle)) {
                    orderKind = "RENEWAL";
                    periodStart = live.getCurrentPeriodEnd();
                    periodEnd = Pricing.cycleEnd(periodStart, cycle);
                    baseAmount = priceFor(target, cycle, periodStart);
                    listPrice = baseAmount;
                } else {
                    orderKind = "CYCLE_CHANGE";
                    scheduled = true;
                    effectiveDate = live.getCurrentPeriodEnd();
                    periodStart = effectiveDate;
                    periodEnd = Pricing.cycleEnd(periodStart, cycle);
                    baseAmount = 0;
                    listPrice = 0;
                }
            } else if (currentPlan != null) {
                boolean upgrade = isUpgrade(currentPlan, target, today);
                if (upgrade && cycle.equals(currentCycle)) {
                    orderKind = "UPGRADE";
                    long currentFull = Math.max(1, Pricing.periodDays(
                            live.getCurrentPeriodStart(), live.getCurrentPeriodEnd()));
                    long remaining = Math.min(currentFull, Math.max(1,
                            ChronoUnit.DAYS.between(today, live.getCurrentPeriodEnd())));
                    // Both the charge and the credit use the same remaining window
                    // and the actual length of the running period. Using today's
                    // month length overcharges or undercharges at month end.
                    long targetPrice = priceFor(target, cycle, today);
                    long currentPrice = live.getSubscriptionPricePaise() != null
                            ? live.getSubscriptionPricePaise()
                            : priceFor(currentPlan, currentCycle, live.getCurrentPeriodStart());
                    periodStart = today;
                    periodEnd = live.getCurrentPeriodEnd();
                    baseAmount = Pricing.prorate(targetPrice, remaining, currentFull);
                    credit = Pricing.prorate(currentPrice, remaining, currentFull);
                    // Paid upgrades must never total zero or less.
                    if (credit >= baseAmount) {
                        if (baseAmount > 0) {
                            credit = baseAmount - 1;
                        } else {
                            baseAmount = 1;
                            credit = 0;
                        }
                    }
                    listPrice = targetPrice;
                } else {
                    if (!upgrade) {
                        requireFits(tenantId, target);
                    }
                    orderKind = upgrade ? "CYCLE_CHANGE" : "DOWNGRADE";
                    scheduled = true;
                    effectiveDate = live.getCurrentPeriodEnd();
                    periodStart = effectiveDate;
                    periodEnd = Pricing.cycleEnd(periodStart, cycle);
                    baseAmount = 0;
                    credit = 0;
                    listPrice = 0;
                }
            }
        } else if (live != null && !TenantSubscription.STATUS_TRIAL.equals(live.getSubscriptionStatus())) {
            SysSubscriptionPlan currentPlan = planRepository.findById(live.getPlanId()).orElse(null);
            if (currentPlan != null && !isUpgrade(currentPlan, target, today)) {
                requireFits(tenantId, target);
            }
            orderKind = "RENEWAL";
            periodStart = today;
            periodEnd = Pricing.cycleEnd(today, cycle);
            baseAmount = priceFor(target, cycle, today);
            listPrice = baseAmount;
        }
        long taxable = scheduled ? 0 : Math.max(0, baseAmount - credit);
        TaxBreakup tax = Pricing.tax(
                taxable,
                settings.supplierHasGstin(),
                settings.gstRatePercent(),
                settings.supplierState(),
                profile.state());
        String documentTitle = settings.isDemo()
                ? "DEMO - NOT A TAX INVOICE"
                : (tax.taxApplied() ? "Tax Invoice" : "Invoice");
        return new Quote(
                target.getPlanId(), target.getCode(), target.getName(), cycle, orderKind,
                scheduled, effectiveDate, periodStart, periodEnd, baseAmount, credit,
                tax.taxablePaise(), tax.taxRateBp(), tax.cgstPaise(), tax.sgstPaise(),
                tax.igstPaise(), tax.totalPaise(), tax.taxApplied(), tax.interState(),
                documentTitle, "INR", profile.state(), settings, target, listPrice);
    }

    private QuoteResponse toQuoteResponse(Quote q) {
        return new QuoteResponse(
                q.planCode(), q.planName(), q.billingCycle(), q.orderKind(),
                q.downgradeScheduled(), q.effectiveDate(), q.periodStart(), q.periodEnd(),
                q.baseAmountPaise(), q.prorationCreditPaise(), q.taxablePaise(), q.taxRateBp(),
                q.cgstPaise(), q.sgstPaise(), q.igstPaise(), q.totalPaise(), q.taxApplied(),
                q.interState(), q.documentTitle(), q.currency(),
                q.settings().livePaymentsEnabled(), properties.razorpayConfigured(),
                q.settings().gatewayMode(), q.settings().testMode());
    }

    private long fullCycleDays(LocalDate start, String cycle) {
        return Math.max(1, Pricing.periodDays(start, Pricing.cycleEnd(start, cycle)));
    }

    private boolean isUpgrade(SysSubscriptionPlan current, SysSubscriptionPlan target, LocalDate today) {
        long currentMonthly = priceFor(current, "MONTHLY", today);
        long targetMonthly = priceFor(target, "MONTHLY", today);
        if (currentMonthly > 0 || targetMonthly > 0) {
            return targetMonthly > currentMonthly;
        }
        return priceFor(target, "ANNUAL", today) > priceFor(current, "ANNUAL", today);
    }

    private long priceFor(SysSubscriptionPlan plan, String cycle, LocalDate date) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT monthly_price, annual_price FROM polar_sys.sys_plan_price_versions
                WHERE plan_id = ? AND effective_from <= ?
                ORDER BY effective_from DESC LIMIT 1
                """, plan.getPlanId(), java.sql.Date.valueOf(date));
        if (!rows.isEmpty()) {
            Map<String, Object> row = rows.get(0);
            Object monthly = "ANNUAL".equals(cycle) ? row.get("annual_price") : row.get("monthly_price");
            if (monthly instanceof BigDecimal value) {
                return Pricing.toPaise(value);
            }
        }
        return Pricing.toPaise("ANNUAL".equals(cycle)
                ? plan.getAnnualPrice() : plan.getMonthlyPrice());
    }

    private void requireFits(UUID tenantId, SysSubscriptionPlan target) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT f.feature_code, pf.limit_value
                FROM polar_sys.sys_plan_features pf
                JOIN polar_sys.sys_features f ON f.feature_id = pf.feature_id
                WHERE pf.plan_id = ? AND f.is_active = TRUE AND pf.limit_value IS NOT NULL
                """, target.getPlanId());
        for (Map<String, Object> row : rows) {
            String featureCode = str(row.get("feature_code"));
            if (!"MAX_EMPLOYEES".equals(featureCode) && !"MAX_BRANCHES".equals(featureCode)) {
                continue;
            }
            long limit = longValue(row.get("limit_value"));
            long usage = subscriptionService.countForFeature(tenantId, featureCode);
            if (usage > limit) {
                throw new BusinessException(HttpStatus.CONFLICT, "PLAN_DOWNGRADE_BLOCKED",
                        "Current usage of " + featureCode + " (" + usage
                                + ") exceeds the target plan limit of " + limit
                                + ". Reduce usage before changing to this plan.");
            }
        }
    }

    // ------------------------------------------------------------------
    // Payment verification and webhooks
    // ------------------------------------------------------------------

    public PaymentResultResponse simulatePayment(UUID tenantId, UUID orderId, UUID actorId) {
        if (!properties.isSimulationEnabled()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "SIMULATION_DISABLED",
                    "Simulated payments are disabled. Pay by bank transfer or use Razorpay test keys.");
        }
        return tenantTx.executeInTenant(tenantId, () -> {
            Map<String, Object> order = lockOrder(orderId);
            requireOrderTenant(order, tenantId);
            BillingSettings settings = settingsService.load();
            if (settings.livePaymentsEnabled()) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "LIVE_PAYMENTS_ENABLED",
                        "Simulated payments are disabled while live payments are enabled");
            }
            if (!"SIMULATED".equals(str(order.get("gateway")))) {
                throw new BusinessException(HttpStatus.CONFLICT, "GATEWAY_MISMATCH",
                        "This order is not a simulated order");
            }
            String paymentId = "pay_sim_" + UUID.randomUUID().toString().replace("-", "");
            String signature = hmacHex(order.get("gateway_order_id") + "|" + paymentId,
                    properties.getSimulatedSecret());
            return completePayment(order, paymentId, "SIMULATED", actorId, signature, false);
        });
    }

    public PaymentResultResponse verifyPayment(
            UUID tenantId, UUID orderId, VerifyPaymentRequest request, UUID actorId) {
        return tenantTx.executeInTenant(tenantId, () -> {
            Map<String, Object> order = lockOrder(orderId);
            requireOrderTenant(order, tenantId);
            String gateway = str(order.get("gateway"));
            String gatewayOrderId = str(order.get("gateway_order_id"));
            if ("SIMULATED".equals(gateway) && !properties.isSimulationEnabled()) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "SIMULATION_DISABLED",
                        "Simulated payments are disabled. Pay by bank transfer or use Razorpay test keys.");
            }
            if (request.razorpayOrderId() != null && !request.razorpayOrderId().isBlank()
                    && !request.razorpayOrderId().equals(gatewayOrderId)) {
                failPayment(tenantId, orderId, "ORDER_ID_MISMATCH");
                throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_SIGNATURE",
                        "The payment signature does not match this order");
            }
            String secret;
            if ("SIMULATED".equals(gateway)) {
                secret = properties.getSimulatedSecret();
                if (secret == null || secret.isBlank()) {
                    throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE,
                            "SIMULATION_SECRET_MISSING",
                            "The simulated payment secret is not configured");
                }
            } else {
                if (!properties.razorpayConfigured()) {
                    throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "GATEWAY_NOT_CONFIGURED",
                            "Payment gateway keys are not configured");
                }
                secret = properties.getRazorpayKeySecret();
            }
            String expected = hmacHex(gatewayOrderId + "|" + request.razorpayPaymentId(), secret);
            if (!constantTimeEquals(expected, request.razorpaySignature())) {
                failPayment(tenantId, orderId, "INVALID_SIGNATURE");
                throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_SIGNATURE",
                        "The payment signature does not match this order");
            }
            if ("RAZORPAY".equals(gateway)) {
                Map<String, Object> remote = razorpay.fetchPayment(request.razorpayPaymentId());
                if (!gatewayOrderId.equals(str(remote.get("order_id")))
                        || !"captured".equalsIgnoreCase(str(remote.get("status")))
                        || RazorpayClient.asPaise(remote.get("amount")) != longValue(order.get("total_paise"))) {
                    failPayment(tenantId, orderId, "GATEWAY_VERIFICATION_FAILED");
                    throw new BusinessException(HttpStatus.BAD_REQUEST, "PAYMENT_VERIFICATION_FAILED",
                            "The gateway payment does not match this order");
                }
            }
            return completePayment(order, request.razorpayPaymentId(), gateway, actorId,
                    request.razorpaySignature(), false);
        });
    }

    public WebhookResult handleWebhook(byte[] rawBody, String signature, String headerEventId) {
        if (rawBody != null && rawBody.length > 256 * 1024) {
            platformTx.execute(() -> {
                auditService.recordPlatformSystemEvent("BILLING_WEBHOOK_TOO_LARGE", "BILLING_WEBHOOK",
                        null, Map.of("bytes", String.valueOf(rawBody.length)));
                eventService.raiseAlert("WEBHOOK_TOO_LARGE", "WARNING", null,
                        "Rejected a Razorpay webhook larger than 256 KB",
                        Map.of("bytes", rawBody.length));
                return null;
            });
            throw new BusinessException(HttpStatus.PAYLOAD_TOO_LARGE, "WEBHOOK_TOO_LARGE",
                    "Webhook body is too large");
        }
        if (!properties.webhookConfigured()) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "WEBHOOK_NOT_CONFIGURED",
                    "The payment webhook secret is not configured");
        }
        String expected = hmacHex(rawBody, properties.getRazorpayWebhookSecret());
        if (signature == null || !constantTimeEquals(expected, signature)) {
            platformTx.execute(() -> {
                auditService.recordPlatformSystemEvent("BILLING_WEBHOOK_REJECTED", "BILLING_WEBHOOK",
                        null, Map.of("reason", "INVALID_SIGNATURE"));
                jdbc.update("""
                        INSERT INTO polar_sys.billing_events
                            (event_key, event_type, tenant_id, payload, book_mode, event_status,
                             processed_at)
                        VALUES (?, 'WEBHOOK_INVALID_SIGNATURE', NULL, '{}'::jsonb, 'DEMO', 'DONE',
                                CURRENT_TIMESTAMP)
                        ON CONFLICT (event_key) DO NOTHING
                        """, "WEBHOOK_INVALID_SIGNATURE:" + UUID.randomUUID());
                Long recent = jdbc.queryForObject("""
                        SELECT count(*) FROM polar_sys.billing_events
                        WHERE event_type = 'WEBHOOK_INVALID_SIGNATURE'
                          AND created_at > CURRENT_TIMESTAMP - INTERVAL '5 minutes'
                        """, Long.class);
                if (recent != null && recent >= 5
                        && !eventService.alertExistsOpen("INVALID_WEBHOOK_SIGNATURE_BURST")) {
                    eventService.raiseAlert("INVALID_WEBHOOK_SIGNATURE_BURST", "ERROR", null,
                            "Repeated invalid Razorpay webhook signatures detected",
                            Map.of("recentRejections", recent));
                }
                return null;
            });
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_SIGNATURE",
                    "The webhook signature is invalid");
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(new String(rawBody, StandardCharsets.UTF_8));
        } catch (RuntimeException ex) {
            throw bad("Webhook body is not valid JSON");
        }
        // G-18: reject a webhook whose book mode does not match the current mode.
        String incomingBook = textOrNull(root.path("payload").path("payment").path("entity")
                .path("notes").path("book_mode"));
        if (incomingBook == null) {
            incomingBook = textOrNull(root.path("payload").path("order").path("entity")
                    .path("notes").path("book_mode"));
        }
        if (incomingBook != null) {
            String currentMode = settingsService.load().mode();
            if (!currentMode.equalsIgnoreCase(incomingBook)) {
                final String mismatch = incomingBook;
                platformTx.execute(() -> {
                    auditService.recordPlatformSystemEvent("BILLING_WEBHOOK_MODE_REJECTED",
                            "BILLING_WEBHOOK", null,
                            Map.of("incomingMode", mismatch, "currentMode", currentMode));
                    eventService.raiseAlert("WEBHOOK_MODE_MISMATCH", "ERROR", null,
                            "Rejected webhook for book " + mismatch + " while mode is " + currentMode,
                            Map.of("incomingMode", mismatch, "currentMode", currentMode));
                    return null;
                });
                throw new BusinessException(HttpStatus.BAD_REQUEST, "WEBHOOK_MODE_REJECTED",
                        "Webhook book mode does not match the current billing mode");
            }
        }
        String eventId = root.hasNonNull("id") ? root.get("id").asString() : headerEventId;
        if (eventId == null || eventId.isBlank()) {
            eventId = "evt_" + sha256Hex(rawBody);
        }
        final String stableEventId = eventId.length() > 120 ? eventId.substring(0, 120) : eventId;
        String eventType = root.hasNonNull("event") ? root.get("event").asString() : "unknown";
        String payloadHash = sha256Hex(rawBody);
        // G-18: a webhook without notes must still match the order's book and
        // the current billing mode. Check the order before recording the event.
        Map<String, Object> orderBookRow = platformTx.execute(() -> queryOne("""
                SELECT book_mode FROM polar_billing.billing_orders
                WHERE gateway_order_id = ? AND is_deleted = FALSE
                """, textOrNull(root.path("payload").path("payment").path("entity").path("order_id"))
                        == null
                        ? textOrNull(root.path("payload").path("order").path("entity").path("id"))
                        : textOrNull(root.path("payload").path("payment").path("entity").path("order_id"))));
        if (orderBookRow != null) {
            String orderBook = str(orderBookRow.get("book_mode"));
            String currentMode = settingsService.load().mode();
            if (orderBook == null || "UNCLASSIFIED".equals(orderBook)) {
                orderBook = currentMode;
            }
            if (!currentMode.equalsIgnoreCase(orderBook)
                    || (incomingBook != null && !incomingBook.equalsIgnoreCase(orderBook))) {
                final String mismatch = incomingBook == null ? orderBook : incomingBook;
                final String orderBookValue = orderBook;
                platformTx.execute(() -> {
                    auditService.recordPlatformSystemEvent("BILLING_WEBHOOK_MODE_REJECTED",
                            "BILLING_WEBHOOK", null,
                            Map.of("incomingMode", mismatch, "orderBookMode", orderBookValue,
                                    "currentMode", currentMode));
                    eventService.raiseAlert("WEBHOOK_MODE_MISMATCH", "ERROR", null,
                            "Rejected webhook for book " + mismatch + " while order book is "
                                    + orderBookValue + " and mode is " + currentMode,
                            Map.of("incomingMode", mismatch, "orderBookMode", orderBookValue,
                                    "currentMode", currentMode));
                    return null;
                });
                throw new BusinessException(HttpStatus.BAD_REQUEST, "WEBHOOK_MODE_REJECTED",
                        "Webhook book mode does not match the order or current billing mode");
            }
        }

        return platformTx.execute(() -> {
            int inserted = jdbc.update("""
                    INSERT INTO polar_sys.billing_webhook_events
                        (event_id, gateway, event_type, payload_sha256, process_status)
                    VALUES (?, 'RAZORPAY', ?, ?, 'IGNORED')
                    ON CONFLICT (gateway, event_id) DO NOTHING
                    """, stableEventId, eventType, payloadHash);
            if (inserted == 0) {
                return new WebhookResult("DUPLICATE", eventType, null);
            }
            if (eventType.startsWith("refund.")) {
                return processRefundWebhook(root, stableEventId, eventType);
            }
            if (eventType.startsWith("token.")) {
                return autopayService.handleTokenWebhook(root, stableEventId, eventType);
            }
            boolean captureEvent = "payment.captured".equals(eventType)
                    || "order.paid".equals(eventType);
            boolean failedEvent = "payment.failed".equals(eventType);
            if (!captureEvent && !failedEvent) {
                markEvent(stableEventId, "IGNORED", "Unsupported event type");
                return new WebhookResult("IGNORED", eventType, null);
            }
            JsonNode payment = root.path("payload").path("payment").path("entity");
            JsonNode orderEntity = root.path("payload").path("order").path("entity");
            String paymentId = textOrNull(payment.path("id"));
            String gatewayOrderId;
            long amount;
            if ("order.paid".equals(eventType)) {
                gatewayOrderId = textOrNull(orderEntity.path("id"));
                if (gatewayOrderId == null) {
                    gatewayOrderId = textOrNull(payment.path("order_id"));
                }
                if (paymentId == null) {
                    if (gatewayOrderId == null) {
                        markEvent(stableEventId, "IGNORED", "Missing order id");
                        return new WebhookResult("IGNORED", eventType, null);
                    }
                    paymentId = "orderpaid_" + sha256Hex(
                            gatewayOrderId.getBytes(StandardCharsets.UTF_8)).substring(0, 32);
                }
                amount = payment.has("amount") ? payment.get("amount").asLong()
                        : (orderEntity.has("amount") ? orderEntity.get("amount").asLong() : -1L);
            } else {
                gatewayOrderId = textOrNull(payment.path("order_id"));
                amount = payment.has("amount") ? payment.get("amount").asLong() : -1L;
            }
            if (gatewayOrderId == null || paymentId == null) {
                markEvent(stableEventId, "IGNORED", "Missing payment or order id");
                return new WebhookResult("IGNORED", eventType, null);
            }
            final String eventPaymentId = paymentId;
            final String eventGatewayOrderId = gatewayOrderId;
            final long eventAmount = amount;
            Map<String, Object> orderRow = queryOne("""
                    SELECT tenant_id FROM polar_billing.billing_orders
                    WHERE gateway_order_id = ? AND is_deleted = FALSE
                    """, eventGatewayOrderId);
            if (orderRow == null) {
                jdbc.update("""
                        UPDATE polar_sys.billing_webhook_events
                        SET process_status = 'IGNORED', error_message = 'Unknown order',
                            processed_at = CURRENT_TIMESTAMP
                        WHERE gateway = 'RAZORPAY' AND event_id = ?
                        """, stableEventId);
                return new WebhookResult("IGNORED", eventType, null);
            }
            UUID tenantId = uuid(orderRow.get("tenant_id"));
            try {
                return tenantTx.executeInTenant(tenantId, () -> {
                    Map<String, Object> order = queryOne("""
                            SELECT * FROM polar_billing.billing_orders
                            WHERE gateway_order_id = ? AND is_deleted = FALSE FOR UPDATE
                            """, eventGatewayOrderId);
                    UUID orderId = uuid(order.get("order_id"));
                    String orderStatus = str(order.get("order_status"));
                    if ("PAID".equals(orderStatus)) {
                        markEvent(stableEventId, "IGNORED", "Order already paid");
                        return new WebhookResult("IGNORED", eventType, orderId);
                    }
                    if (failedEvent) {
                        Map<String, Object> meta = new LinkedHashMap<>();
                        meta.put("orderId", orderId.toString());
                        meta.put("gatewayPaymentId", eventPaymentId);
                        recordPaymentFailure(tenantId, orderId, eventPaymentId,
                                "PAYMENT_FAILED_WEBHOOK");
                        autopayService.onOrderFailed(order, eventPaymentId,
                                "PAYMENT_FAILED_WEBHOOK");
                        eventService.enqueue("PAYMENT_FAILED",
                                "PAYMENT_FAILED:" + stableEventId, tenantId, orderId, meta,
                                str(order.get("book_mode")));
                        markEvent(stableEventId, "IGNORED", "Payment failed event");
                        return new WebhookResult("IGNORED", eventType, orderId);
                    }
                    if (!"PENDING".equals(orderStatus)) {
                        markEvent(stableEventId, "IGNORED", "Order not payable");
                        return new WebhookResult("IGNORED", eventType, orderId);
                    }
                    if (eventAmount != longValue(order.get("total_paise"))) {
                        failPayment(tenantId, orderId, "WEBHOOK_AMOUNT_MISMATCH");
                        eventService.enqueue("PAYMENT_FAILED",
                                "PAYMENT_MISMATCH:" + stableEventId, tenantId, orderId,
                                Map.of("orderId", orderId.toString(), "reason", "AMOUNT_MISMATCH"),
                                str(order.get("book_mode")));
                        markEvent(stableEventId, "FAILED", "Amount mismatch");
                        return new WebhookResult("FAILED", eventType, orderId);
                    }
                    PaymentResultResponse completed = completePayment(order, eventPaymentId,
                            "RAZORPAY", SYSTEM_ACTOR, null, false);
                    eventService.enqueue("PAYMENT_CAPTURED",
                            "PAYMENT_CAPTURED:" + completed.payment().paymentId(), tenantId,
                            completed.payment().paymentId(),
                            Map.of("orderId", orderId.toString(),
                                    "paymentId", completed.payment().paymentId().toString(),
                                    "amountPaise", completed.payment().amountPaise()),
                            str(order.get("book_mode")));
                    markEvent(stableEventId, "PROCESSED", null);
                    return new WebhookResult("PROCESSED", eventType, orderId);
                });
            } catch (RuntimeException ex) {
                markEvent(stableEventId, "FAILED", ex.getClass().getSimpleName());
                throw ex;
            }
        });
    }

    private WebhookResult processRefundWebhook(JsonNode root, String stableEventId,
                                               String eventType) {
        JsonNode refund = root.path("payload").path("refund").path("entity");
        String refundId = textOrNull(refund.path("id"));
        String gatewayPaymentId = textOrNull(refund.path("payment_id"));
        long amount = refund.has("amount") ? refund.get("amount").asLong() : -1L;
        if (refundId == null || gatewayPaymentId == null || amount <= 0) {
            markEvent(stableEventId, "IGNORED", "Missing refund fields");
            return new WebhookResult("IGNORED", eventType, null);
        }
        Map<String, Object> paymentLookup = queryOne("""
                SELECT tenant_id, payment_id FROM polar_billing.billing_payments
                WHERE gateway_payment_id = ? AND gateway = 'RAZORPAY' AND is_deleted = FALSE
                """, gatewayPaymentId);
        if (paymentLookup == null) {
            markEvent(stableEventId, "IGNORED", "Unknown payment");
            return new WebhookResult("IGNORED", eventType, null);
        }
        UUID tenantId = uuid(paymentLookup.get("tenant_id"));
        UUID paymentId = uuid(paymentLookup.get("payment_id"));
        return tenantTx.executeInTenant(tenantId, () -> {
            Map<String, Object> existing = queryOne("""
                    SELECT credit_note_id FROM polar_billing.billing_credit_notes
                    WHERE tenant_id = ? AND gateway_refund_id = ?
                    """, tenantId, refundId);
            if (existing != null) {
                // Credit notes are append-only; the refund is already recorded.
                markEvent(stableEventId, "PROCESSED", null);
                return new WebhookResult("PROCESSED", eventType, null);
            }
            Map<String, Object> payment = queryOne("""
                    SELECT * FROM polar_billing.billing_payments
                    WHERE payment_id = ? AND is_deleted = FALSE FOR UPDATE
                    """, paymentId);
            // Re-check after the payment lock: two different event ids for the
            // same gateway refund can race past the first lookup.
            Map<String, Object> existingAfterLock = queryOne("""
                    SELECT credit_note_id FROM polar_billing.billing_credit_notes
                    WHERE tenant_id = ? AND gateway_refund_id = ?
                    """, tenantId, refundId);
            if (existingAfterLock != null) {
                markEvent(stableEventId, "PROCESSED", null);
                return new WebhookResult("PROCESSED", eventType, null);
            }
            long refundable = longValue(payment.get("amount_paise"))
                    - longValue(payment.get("refunded_paise"));
            if (amount > refundable) {
                markEvent(stableEventId, "FAILED", "Refund exceeds refundable balance");
                return new WebhookResult("FAILED", eventType, null);
            }
            Map<String, Object> invoice = queryOne("""
                    SELECT * FROM polar_billing.billing_invoices WHERE payment_id = ?
                    """, paymentId);
            if (invoice == null) {
                markEvent(stableEventId, "IGNORED", "Invoice not found");
                return new WebhookResult("IGNORED", eventType, null);
            }
            long refundedAfter = longValue(payment.get("refunded_paise")) + amount;
            TaxReversal reversal = reversalFor(invoice, refundedAfter);
            long taxableReversal = reversal.taxable();
            long cgst = reversal.cgst();
            long sgst = reversal.sgst();
            long igst = reversal.igst();
            BillingSettings settings = settingsService.load();
            LocalDate today = LocalDate.now(Pricing.IST);
            String fy = Pricing.financialYear(today);
            String bookMode = str(invoice.get("book_mode"));
            if (bookMode == null || "UNCLASSIFIED".equals(bookMode)) {
                bookMode = settings.mode();
            }
            boolean demo = settings.isDemo() || "DEMO".equals(bookMode);
            String docType = demo ? "DEMO_CREDIT_NOTE" : "CREDIT_NOTE";
            String prefix = settings.creditNotePrefix();
            long serial = nextSerial(docType, fy, prefix);
            String creditNumber = Pricing.serial(prefix, today, serial);
            String documentTitle = demo ? "DEMO - NOT A TAX INVOICE" : "Credit Note";
            String newStatus = refundedAfter >= longValue(payment.get("amount_paise"))
                    ? "REFUNDED" : "PARTIALLY_REFUNDED";
            jdbc.update("""
                    UPDATE polar_billing.billing_payments
                    SET refunded_paise = ?, payment_status = ?, updated_at = CURRENT_TIMESTAMP,
                        row_version = row_version + 1
                    WHERE payment_id = ?
                    """, refundedAfter, newStatus, paymentId);
            UUID creditId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO polar_billing.billing_credit_notes
                        (credit_note_id, tenant_id, invoice_id, payment_id, credit_note_number,
                         financial_year, credit_note_date, document_title, reason, amount_paise,
                         taxable_reversal_paise, cgst_paise, sgst_paise, igst_paise,
                         total_paise, currency, test_mode, book_mode, gateway_refund_id,
                         gateway_status, created_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, creditId, tenantId, uuid(invoice.get("invoice_id")), paymentId,
                    creditNumber, fy, today, documentTitle,
                    "Gateway refund synced: " + refundId, amount, taxableReversal, cgst, sgst,
                    igst, amount, str(invoice.get("currency")),
                    Boolean.TRUE.equals(invoice.get("test_mode")), bookMode, refundId,
                    "PROCESSED", SYSTEM_ACTOR);
            Map<String, Object> creditRow = queryOne("""
                    SELECT * FROM polar_billing.billing_credit_notes WHERE credit_note_id = ?
                    """, creditId);
            ledgerService.postCreditNote(tenantId, bookMode, creditRow, SYSTEM_ACTOR);
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("tenantId", tenantId.toString());
            meta.put("paymentId", paymentId.toString());
            meta.put("amountPaise", amount);
            meta.put("gatewayRefundId", refundId);
            meta.put("creditNoteNumber", creditNumber);
            audit(tenantId, SYSTEM_ACTOR, "BILLING_REFUND_SYNCED", paymentId, meta);
            eventService.enqueue("REFUND_SYNCED", "REFUND_SYNCED:" + refundId, tenantId, creditId,
                    meta, bookMode);
            markEvent(stableEventId, "PROCESSED", null);
            return new WebhookResult("PROCESSED", eventType, null);
        });
    }

    private void markEvent(String eventId, String status, String error) {
        jdbc.update("""
                UPDATE polar_sys.billing_webhook_events
                SET process_status = ?, error_message = ?, processed_at = CURRENT_TIMESTAMP
                WHERE gateway = 'RAZORPAY' AND event_id = ?
                """, status, error == null ? null : error.substring(0, Math.min(500, error.length())),
                eventId);
    }

    private void failPayment(UUID tenantId, UUID orderId, String reason) {
        recordPaymentFailure(tenantId, orderId, null, reason);
    }

    private PaymentResultResponse completePayment(
            Map<String, Object> order,
            String gatewayPaymentId,
            String gateway,
            UUID actorId,
            String signature,
            boolean reconciled) {
        UUID tenantId = uuid(order.get("tenant_id"));
        UUID orderId = uuid(order.get("order_id"));
        String orderStatus = str(order.get("order_status"));
        if ("PAID".equals(orderStatus)) {
            Map<String, Object> paymentRow = queryOne("""
                    SELECT * FROM polar_billing.billing_payments
                    WHERE order_id = ? AND payment_status <> 'FAILED' AND is_deleted = FALSE
                    """, orderId);
            Map<String, Object> invoiceRow = queryOne("""
                    SELECT * FROM polar_billing.billing_invoices WHERE order_id = ?
                    """, orderId);
            return new PaymentResultResponse(
                    mapPayment(paymentRow), mapInvoice(invoiceRow), false,
                    "ACTIVE", str(order.get("plan_code")));
        }
        if (!"PENDING".equals(orderStatus)) {
            throw new BusinessException(HttpStatus.CONFLICT, "ORDER_NOT_PAYABLE",
                    "This order is not payable");
        }
        long totalPaise = longValue(order.get("total_paise"));
        UUID paymentId = UUID.randomUUID();
        String orderBookMode = str(order.get("book_mode"));
        if (orderBookMode == null || "UNCLASSIFIED".equals(orderBookMode)) {
            orderBookMode = settingsService.load().mode();
        }
        jdbc.update("""
                INSERT INTO polar_billing.billing_payments
                    (payment_id, tenant_id, order_id, amount_paise, tds_paise, gross_paise,
                     currency, payment_status, gateway, gateway_payment_id, paid_at,
                     book_mode, created_by, updated_by)
                VALUES (?, ?, ?, ?, 0, ?, ?, 'CAPTURED', ?, ?, CURRENT_TIMESTAMP, ?, ?, ?)
                """, paymentId, tenantId, orderId, totalPaise, totalPaise,
                str(order.get("currency")), gateway, gatewayPaymentId, orderBookMode,
                actorId, actorId);
        jdbc.update("""
                UPDATE polar_billing.billing_orders
                SET order_status = 'PAID', updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                    row_version = row_version + 1
                WHERE order_id = ?
                """, actorId, orderId);
        Map<String, Object> paymentRow = queryOne("""
                SELECT * FROM polar_billing.billing_payments WHERE payment_id = ?
                """, paymentId);
        Map<String, Object> invoiceRow = issueInvoice(order, paymentId, actorId);
        activateSubscription(order, actorId, gatewayPaymentId, gateway, reconciled);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("tenantId", tenantId.toString());
        meta.put("orderId", orderId.toString());
        meta.put("paymentId", paymentId.toString());
        meta.put("amountPaise", totalPaise);
        meta.put("gateway", gateway);
        if (gatewayPaymentId != null) {
            meta.put("gatewayPaymentId", gatewayPaymentId);
        }
        audit(tenantId, actorId, "BILLING_PAYMENT_CAPTURED", paymentId, meta);
        Map<String, Object> invoiceMeta = new LinkedHashMap<>();
        invoiceMeta.put("tenantId", tenantId.toString());
        invoiceMeta.put("invoiceId", uuid(invoiceRow.get("invoice_id")).toString());
        invoiceMeta.put("invoiceNumber", str(invoiceRow.get("invoice_number")));
        invoiceMeta.put("totalPaise", longValue(invoiceRow.get("total_paise")));
        invoiceMeta.put("documentTitle", str(invoiceRow.get("document_title")));
        audit(tenantId, actorId, "BILLING_INVOICE_ISSUED",
                uuid(invoiceRow.get("invoice_id")), invoiceMeta);
        eventService.enqueue("PAYMENT_CAPTURED", "PAYMENT_CAPTURED:" + paymentId, tenantId,
                paymentId, meta, orderBookMode);
        autopayService.onOrderPaid(order, paymentRow);
        return new PaymentResultResponse(
                mapPayment(paymentRow), mapInvoice(invoiceRow), true, "ACTIVE",
                str(order.get("plan_code")));
    }

    private Map<String, Object> issueInvoice(
            Map<String, Object> order, UUID paymentId, UUID actorId) {
        UUID tenantId = uuid(order.get("tenant_id"));
        UUID orderId = uuid(order.get("order_id"));
        BillingSettings settings = settingsService.load();
        Map<String, Object> profile = queryOne("""
                SELECT legal_name, address, state, state_code, gstin, billing_email
                FROM polar_billing.billing_profiles
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, tenantId);
        if (profile == null) {
            throw new BusinessException(HttpStatus.CONFLICT, "BILLING_PROFILE_REQUIRED",
                    "The tenant billing profile is missing");
        }
        LocalDate invoiceDate = LocalDate.now(Pricing.IST);
        String fy = Pricing.financialYear(invoiceDate);
        boolean demo = settings.isDemo();
        String bookMode = str(order.get("book_mode"));
        if (bookMode == null || "UNCLASSIFIED".equals(bookMode)) {
            bookMode = settings.mode();
        }
        if ("DEMO".equals(bookMode)) {
            demo = true;
        }
        boolean testMode = Boolean.TRUE.equals(order.get("test_mode"));
        String docType = demo ? "DEMO_INVOICE" : (testMode ? "TEST_INVOICE" : "INVOICE");
        String prefix = demo ? settings.invoicePrefix() : (testMode ? "TEST" : settings.invoicePrefix());
        long serial = nextSerial(docType, fy, prefix);
        String invoiceNumber = Pricing.serial(prefix, invoiceDate, serial);
        boolean taxApplied = Boolean.TRUE.equals(order.get("tax_applied"));
        String documentTitle = demo ? "DEMO - NOT A TAX INVOICE"
                : (testMode ? (taxApplied ? "TEST Tax Invoice" : "TEST Invoice")
                : (taxApplied ? "Tax Invoice" : "Invoice"));
        String supplierStateCode = settings.supplierState() == null
                || settings.supplierState().isBlank()
                ? null : requireStateCode(settings.supplierState());
        String recipientStateCode = profile.get("state_code") == null
                ? requireStateCode(str(profile.get("state")))
                : str(profile.get("state_code"));
        UUID invoiceId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO polar_billing.billing_invoices
                    (invoice_id, tenant_id, order_id, payment_id, invoice_number, financial_year,
                     document_title, invoice_date, supplier_legal_name, supplier_address,
                     supplier_state, supplier_gstin, supplier_cin, supplier_state_code,
                     recipient_legal_name, recipient_address, recipient_state,
                     recipient_state_code, recipient_gstin, recipient_billing_email,
                     place_of_supply_state, place_of_supply_state_code, sac_code,
                     plan_code, plan_name, billing_cycle, period_start, period_end,
                     base_amount_paise, proration_credit_paise, taxable_paise, tax_rate_bp,
                     cgst_paise, sgst_paise, igst_paise, total_paise, currency, tax_applied,
                     test_mode, book_mode, authorised_signatory, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,
                        ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, invoiceId, tenantId, orderId, paymentId, invoiceNumber, fy,
                documentTitle, invoiceDate, settings.supplierLegalName(), settings.supplierAddress(),
                settings.supplierState(),
                settings.supplierHasGstin() ? settings.supplierGstin() : null,
                settings.supplierCin(), supplierStateCode,
                str(profile.get("legal_name")), str(profile.get("address")),
                str(profile.get("state")), recipientStateCode,
                profile.get("gstin") == null ? null : str(profile.get("gstin")),
                str(profile.get("billing_email")),
                str(order.get("place_of_supply_state")), recipientStateCode,
                settings.sacCode().isBlank() ? null : settings.sacCode(),
                str(order.get("plan_code")), str(order.get("plan_name")),
                str(order.get("billing_cycle")), order.get("period_start"), order.get("period_end"),
                longValue(order.get("base_amount_paise")), longValue(order.get("proration_credit_paise")),
                longValue(order.get("taxable_paise")), (int) longValue(order.get("tax_rate_bp")),
                longValue(order.get("cgst_paise")), longValue(order.get("sgst_paise")),
                longValue(order.get("igst_paise")), longValue(order.get("total_paise")),
                str(order.get("currency")), taxApplied, testMode, bookMode,
                "Authorised Signatory", actorId);
        Map<String, Object> row = queryOne(
                "SELECT * FROM polar_billing.billing_invoices WHERE invoice_id = ?", invoiceId);
        byte[] pdf = InvoicePdfRenderer.render(mapInvoice(row));
        String sha = sha256Hex(pdf);
        jdbc.update("""
                INSERT INTO polar_billing.billing_invoice_pdfs
                    (invoice_id, sha256, byte_size, pdf_bytes)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (invoice_id) DO NOTHING
                """, invoiceId, sha, pdf.length, pdf);
        ledgerService.postInvoice(tenantId, bookMode, row, actorId);
        return row;
    }

    private long nextSerial(String docType, String financialYear, String prefix) {
        jdbc.update("""
                INSERT INTO polar_sys.billing_document_sequences
                    (doc_type, financial_year, prefix)
                VALUES (?, ?, ?)
                ON CONFLICT (doc_type, financial_year) DO NOTHING
                """, docType, financialYear, prefix);
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT next_serial FROM polar_sys.billing_document_sequences
                WHERE doc_type = ? AND financial_year = ? FOR UPDATE
                """, docType, financialYear);
        long serial = ((Number) row.get("next_serial")).longValue();
        jdbc.update("""
                UPDATE polar_sys.billing_document_sequences
                SET next_serial = ?, updated_at = CURRENT_TIMESTAMP
                WHERE doc_type = ? AND financial_year = ?
                """, serial + 1, docType, financialYear);
        return serial;
    }

    private TenantSubscription activateSubscription(
            Map<String, Object> order, UUID actorId, String gatewayPaymentId,
            String gateway, boolean reconciled) {
        return activateSubscription(order, actorId, gatewayPaymentId, gateway, reconciled, null);
    }

    private TenantSubscription activateSubscription(
            Map<String, Object> order, UUID actorId, String gatewayPaymentId,
            String gateway, boolean reconciled, String reasonOverride) {
        UUID tenantId = uuid(order.get("tenant_id"));
        UUID planId = uuid(order.get("plan_id"));
        String planCode = str(order.get("plan_code"));
        String planName = str(order.get("plan_name"));
        String cycle = str(order.get("billing_cycle"));
        LocalDate periodStart = date(order.get("period_start"));
        LocalDate periodEnd = date(order.get("period_end"));
        String kind = str(order.get("order_kind"));
        List<TenantSubscription> live = subscriptionRepository
                .findLiveForUpdate(tenantId, LIVE_STATUSES);
        String previousStatus = null;
        UUID previousPlanId = null;
        String previousPlanCode = null;
        boolean testMode = Boolean.TRUE.equals(order.get("test_mode"));
        long listPrice = longValue(order.get("list_price_paise"));
        TenantSubscription subscription;
        if (live.isEmpty()) {
            subscription = new TenantSubscription(tenantId, planId, TenantSubscription.STATUS_ACTIVE,
                    periodStart, periodEnd, null, actorId);
            subscription.setBillingCycle(cycle);
            subscription.setTestMode(testMode);
            subscription.setSubscriptionPricePaise(listPrice);
            subscriptionRepository.saveAndFlush(subscription);
        } else {
            subscription = live.get(0);
            previousStatus = subscription.getSubscriptionStatus();
            SysSubscriptionPlan previousPlan = planRepository
                    .findById(subscription.getPlanId()).orElse(null);
            if (previousPlan != null) {
                previousPlanId = previousPlan.getPlanId();
                previousPlanCode = previousPlan.getCode();
            }
            subscription.markActive(planId, periodStart, periodEnd, actorId);
            subscription.setBillingCycle(cycle);
            subscription.setTestMode(testMode);
            subscription.setSubscriptionPricePaise(listPrice);
            subscriptionRepository.saveAndFlush(subscription);
        }
        subscriptionService.syncUsage(tenantId, planId, actorId);
        String reason = reasonOverride != null && !reasonOverride.isBlank()
                ? reasonOverride.trim()
                : "UPGRADE".equals(kind) ? "Pro-rata plan upgrade paid"
                : "COMP".equals(gateway) ? "Audited comp grant"
                : "OFFLINE".equals(gateway) ? "Offline bank transfer"
                : "AUTOPAY".equals(kind) ? "Auto-pay renewal paid"
                : "RENEWAL".equals(kind) ? "Plan renewal paid" : "Paid plan activated";
        jdbc.update("""
                INSERT INTO polar_tenant.tenant_subscription_history
                    (history_id, tenant_id, subscription_id, from_plan_id, from_plan_code,
                     from_status, to_plan_id, to_plan_code, to_status, change_type,
                     reason, effective_date, changed_by)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?, ?, ?)
                """, tenantId, subscription.getSubscriptionId(), previousPlanId, previousPlanCode,
                previousStatus, planId, planCode,
                previousPlanId == null ? "ASSIGNMENT" : "PLAN_CHANGE",
                reason, periodStart, actorId);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("tenantId", tenantId.toString());
        meta.put("subscriptionId", subscription.getSubscriptionId().toString());
        meta.put("planCode", planCode);
        meta.put("billingCycle", cycle);
        meta.put("periodStart", periodStart.toString());
        meta.put("periodEnd", periodEnd.toString());
        meta.put("gateway", gateway);
        if (gatewayPaymentId != null) {
            meta.put("gatewayPaymentId", gatewayPaymentId);
        }
        if (reconciled) {
            meta.put("reconciled", true);
        }
        audit(tenantId, actorId, "SUBSCRIPTION_ACTIVATED", tenantId, meta);
        notifyAdmins(tenantId, "SUBSCRIPTION_ACTIVATED", "Subscription activated",
                "Your " + planName + " plan is active until " + periodEnd + ".",
                "/dashboard/settings/subscription");
        return subscription;
    }

    /**
     * Approved rule 7: free/manual plan assignment only with a reason, actor,
     * end date, audit and ledger memo entry. A comp creates no revenue and no
     * tax invoice. Must run inside the tenant transaction.
     */
    public UUID grantCompActivation(UUID tenantId, SysSubscriptionPlan plan, String billingCycle,
                                    LocalDate periodStart, LocalDate periodEnd,
                                    String reason, UUID actorId) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "COMP_REASON_REQUIRED",
                    "A reason is required for a manual or comp plan assignment");
        }
        if (periodEnd == null || !periodEnd.isAfter(periodStart)) {
            throw bad("Comp end date must be after the start date");
        }
        String cycle = normalizeCycle(billingCycle);
        BillingSettings settings = settingsService.load();
        String bookMode = settings.mode();
        String state = null;
        Map<String, Object> profile = queryOne("""
                SELECT state FROM polar_billing.billing_profiles
                WHERE tenant_id = ? AND is_deleted = FALSE
                """, tenantId);
        if (profile != null) {
            state = str(profile.get("state"));
        }
        UUID orderId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO polar_billing.billing_orders
                    (order_id, tenant_id, plan_id, plan_code, plan_name, billing_cycle,
                     order_kind, period_start, period_end, base_amount_paise,
                     proration_credit_paise, taxable_paise, tax_rate_bp, cgst_paise,
                     sgst_paise, igst_paise, total_paise, currency, place_of_supply_state,
                     tax_applied, order_status, gateway, gateway_order_id, test_mode,
                     book_mode, gateway_mode, list_price_paise, comp_reason, comp_approved_by,
                     comp_end_date, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, 'COMP', ?, ?, 0, 0, 0, 0, 0, 0, 0, 0, 'INR', ?, FALSE,
                        'PAID', 'COMP', NULL, FALSE, ?, ?, 0, ?, ?, ?, ?, ?)
                """, orderId, tenantId, plan.getPlanId(), plan.getCode(), plan.getName(),
                cycle, periodStart, periodEnd, state, bookMode, bookMode,
                reason.trim(), actorId, periodEnd, actorId, actorId);
        jdbc.update("""
                INSERT INTO polar_gl.gl_journals
                    (book_mode, journal_date, source_type, source_id, source_key, tenant_id,
                     memo, created_by)
                VALUES (?, ?, 'COMP', ?, ?, ?, ?, ?)
                ON CONFLICT (book_mode, source_key) DO NOTHING
                """, bookMode, LocalDate.now(Pricing.IST), orderId, "COMP:" + orderId, tenantId,
                "Comp grant (no revenue): " + reason.trim(), actorId);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("tenantId", tenantId.toString());
        meta.put("orderId", orderId.toString());
        meta.put("planCode", plan.getCode());
        meta.put("billingCycle", cycle);
        meta.put("reason", reason.trim());
        meta.put("endDate", periodEnd.toString());
        meta.put("actor", actorId.toString());
        audit(tenantId, actorId, "BILLING_COMP_GRANTED", orderId, meta);
        TenantSubscription subscription = activateSubscription(lockOrder(orderId), actorId,
                null, "COMP", false, reason.trim());
        return subscription.getSubscriptionId();
    }

    // ------------------------------------------------------------------
    // Platform: offline payments, refunds, lists, GST register, reconcile
    // ------------------------------------------------------------------

    public PaymentResultResponse recordOfflinePayment(OfflinePaymentRequest request, UUID actorId) {
        return platformTx.execute(() -> {
            requireTenant(request.tenantId());
            return tenantTx.executeInTenant(request.tenantId(), () -> {
                LocalDate paidOn = request.paidOn();
                Quote quote = computeQuoteAt(request.tenantId(), request.planCode(),
                        request.billingCycle(), paidOn);
                if (quote.downgradeScheduled()) {
                    throw new BusinessException(HttpStatus.CONFLICT, "DOWNGRADE_SCHEDULE_REQUIRED",
                            "This plan/cycle change applies at period end. Schedule it first; "
                                    + "record the offline payment when the new period starts.");
                }
                BillingSettings settings = quote.settings();
                String existingRef = null;
                List<Map<String, Object>> dup = jdbc.queryForList("""
                        SELECT payment_id FROM polar_billing.billing_payments
                        WHERE tenant_id = ? AND gateway = 'OFFLINE' AND payment_reference = ?
                          AND is_deleted = FALSE
                        """, request.tenantId(), request.reference().trim());
                if (!dup.isEmpty()) {
                    throw new BusinessException(HttpStatus.CONFLICT, "DUPLICATE_REFERENCE",
                            "This offline payment reference is already recorded");
                }
                long gross = quote.totalPaise();
                long tds = request.tdsPaise() == null ? 0 : request.tdsPaise();
                if (tds < 0 || tds > gross) {
                    throw bad("TDS cannot be negative or greater than the invoice total");
                }
                long expectedNet = gross - tds;
                if (request.amountPaise() != null && request.amountPaise() != expectedNet) {
                    throw new BusinessException(HttpStatus.BAD_REQUEST, "AMOUNT_MISMATCH",
                            "The recorded amount plus TDS does not match the server-calculated total");
                }
                SysSubscriptionPlan plan = quote.plan();
                UUID orderId = UUID.randomUUID();
                String bookMode = settings.mode();
                jdbc.update("""
                        INSERT INTO polar_billing.billing_orders
                            (order_id, tenant_id, plan_id, plan_code, plan_name, billing_cycle,
                             order_kind, period_start, period_end, base_amount_paise,
                             proration_credit_paise, taxable_paise, tax_rate_bp, cgst_paise,
                             sgst_paise, igst_paise, total_paise, currency, place_of_supply_state,
                             tax_applied, order_status, gateway, gateway_order_id, test_mode,
                             book_mode, gateway_mode, list_price_paise, created_by, updated_by)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'INR', ?, ?, 'PAID',
                                'OFFLINE', NULL, FALSE, ?, ?, ?, ?, ?)
                        """, orderId, request.tenantId(), plan.getPlanId(), plan.getCode(),
                        plan.getName(), quote.billingCycle(), quote.orderKind(),
                        quote.periodStart(), quote.periodEnd(), quote.baseAmountPaise(),
                        quote.prorationCreditPaise(), quote.taxablePaise(), quote.taxRateBp(),
                        quote.cgstPaise(), quote.sgstPaise(), quote.igstPaise(), gross,
                        quote.recipientState(), quote.taxApplied(), bookMode, bookMode,
                        quote.listPricePaise(), actorId, actorId);
                Map<String, Object> order = lockOrder(orderId);
                UUID paymentId = UUID.randomUUID();
                jdbc.update("""
                        INSERT INTO polar_billing.billing_payments
                            (payment_id, tenant_id, order_id, amount_paise, tds_paise, gross_paise,
                             currency, payment_status, gateway, payment_reference, payment_date,
                             paid_at, notes, book_mode, created_by, updated_by)
                        VALUES (?, ?, ?, ?, ?, ?, 'INR', 'CAPTURED', 'OFFLINE', ?, ?, CURRENT_TIMESTAMP,
                                ?, ?, ?, ?)
                        """, paymentId, request.tenantId(), orderId, expectedNet, tds, gross,
                        request.reference().trim(), paidOn, request.notes(), bookMode,
                        actorId, actorId);
                Map<String, Object> invoiceRow = issueInvoice(order, paymentId, actorId);
                activateSubscription(order, actorId, null, "OFFLINE", false);
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("tenantId", request.tenantId().toString());
                meta.put("orderId", orderId.toString());
                meta.put("paymentId", paymentId.toString());
                meta.put("planCode", plan.getCode());
                meta.put("reference", request.reference().trim());
                meta.put("paidOn", paidOn.toString());
                meta.put("amountPaise", expectedNet);
                meta.put("tdsPaise", tds);
                meta.put("grossPaise", gross);
                audit(request.tenantId(), actorId, "BILLING_OFFLINE_PAYMENT_RECORDED", paymentId, meta);
                Map<String, Object> invoiceMeta = new LinkedHashMap<>();
                invoiceMeta.put("tenantId", request.tenantId().toString());
                invoiceMeta.put("invoiceId", uuid(invoiceRow.get("invoice_id")).toString());
                invoiceMeta.put("invoiceNumber", str(invoiceRow.get("invoice_number")));
                invoiceMeta.put("totalPaise", longValue(invoiceRow.get("total_paise")));
                audit(request.tenantId(), actorId, "BILLING_INVOICE_ISSUED",
                        uuid(invoiceRow.get("invoice_id")), invoiceMeta);
                eventService.enqueue("PAYMENT_CAPTURED", "PAYMENT_CAPTURED:" + paymentId,
                        request.tenantId(), paymentId, meta, bookMode);
                return new PaymentResultResponse(
                        mapPayment(queryOne("SELECT * FROM polar_billing.billing_payments WHERE payment_id = ?",
                                paymentId)),
                        mapInvoice(invoiceRow), true, "ACTIVE", plan.getCode());
            });
        });
    }

    public RefundResponse refund(RefundRequest request, UUID actorId) {
        return platformTx.execute(() -> {
            Map<String, Object> paymentLookup = queryOne("""
                    SELECT p.tenant_id, i.invoice_id, p.gateway, p.gateway_payment_id,
                           p.payment_status
                    FROM polar_billing.billing_payments p
                    JOIN polar_billing.billing_invoices i ON i.payment_id = p.payment_id
                    WHERE p.payment_id = ? AND p.is_deleted = FALSE
                    """, request.paymentId());
            if (paymentLookup == null) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND",
                        "Payment was not found");
            }
            UUID tenantId = uuid(paymentLookup.get("tenant_id"));
            return tenantTx.executeInTenant(tenantId, () -> {
                String idemKey = request.idempotencyKey() == null || request.idempotencyKey().isBlank()
                        ? null : request.idempotencyKey().trim();
                if (idemKey != null) {
                    Map<String, Object> existing = queryOne("""
                            SELECT * FROM polar_billing.billing_credit_notes
                            WHERE tenant_id = ? AND idempotency_key = ?
                            """, tenantId, idemKey);
                    if (existing != null) {
                        Map<String, Object> existingPayment = queryOne(
                                "SELECT * FROM polar_billing.billing_payments WHERE payment_id = ?",
                                request.paymentId());
                        return new RefundResponse(mapPayment(existingPayment),
                                mapCreditNote(existing), false);
                    }
                }
                Map<String, Object> payment = queryOne("""
                        SELECT * FROM polar_billing.billing_payments
                        WHERE payment_id = ? AND is_deleted = FALSE FOR UPDATE
                        """, request.paymentId());
                if (payment == null) {
                    throw new BusinessException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND",
                            "Payment was not found");
                }
                if ("REFUNDED".equals(str(payment.get("payment_status")))) {
                    throw new BusinessException(HttpStatus.CONFLICT, "PAYMENT_ALREADY_REFUNDED",
                            "This payment is already fully refunded");
                }
                if (idemKey != null) {
                    Map<String, Object> concurrent = queryOne("""
                            SELECT * FROM polar_billing.billing_credit_notes
                            WHERE tenant_id = ? AND idempotency_key = ?
                            """, tenantId, idemKey);
                    if (concurrent != null) {
                        return new RefundResponse(mapPayment(payment), mapCreditNote(concurrent), false);
                    }
                }
                long amount = request.amountPaise();
                long refundable = longValue(payment.get("amount_paise")) - longValue(payment.get("refunded_paise"));
                if (amount <= 0 || amount > refundable) {
                    throw bad("Refund amount must be positive and not more than the refundable balance");
                }
                Map<String, Object> invoice = queryOne("""
                        SELECT * FROM polar_billing.billing_invoices WHERE payment_id = ?
                        """, request.paymentId());
                if (invoice == null) {
                    throw new BusinessException(HttpStatus.CONFLICT, "INVOICE_NOT_FOUND",
                            "The invoice for this payment was not found");
                }
                BillingSettings settings = settingsService.load();
                LocalDate today = LocalDate.now(Pricing.IST);
                LocalDate invoiceDate = date(invoice.get("invoice_date"));
                int windowMonths = settings.creditNoteWindowMonths();
                if (invoiceDate != null && today.isAfter(invoiceDate.plusMonths(windowMonths))) {
                    audit(tenantId, actorId, "BILLING_CREDIT_NOTE_WINDOW_REJECTED",
                            request.paymentId(),
                            Map.of("paymentId", request.paymentId().toString(),
                                    "invoiceDate", invoiceDate.toString(),
                                    "windowMonths", String.valueOf(windowMonths)));
                    throw new BusinessException(HttpStatus.CONFLICT, "CREDIT_NOTE_WINDOW_EXCEEDED",
                            "The credit note window of " + windowMonths
                                    + " months from the invoice date has passed. Confirm the legal "
                                    + "position with a CA before issuing a credit note.");
                }
                long refundedAfter = longValue(payment.get("refunded_paise")) + amount;
                // Deterministic gateway idempotency key: a retry after a timeout
                // (with the same or a new API key) maps to the same cumulative
                // refund target, so Razorpay returns the original refund id.
                String gatewayIdemKey = sha256Hex((request.paymentId()
                        + (idemKey != null ? ":key:" + idemKey
                                : ":cumulative:" + refundedAfter))
                        .getBytes(StandardCharsets.UTF_8)).substring(0, 32);
                String gatewayRefundId = null;
                if ("RAZORPAY".equals(str(payment.get("gateway")))
                        && payment.get("gateway_payment_id") != null
                        && properties.razorpayConfigured()) {
                    gatewayRefundId = razorpay.refundPayment(
                            str(payment.get("gateway_payment_id")), amount, gatewayIdemKey);
                }
                if (gatewayRefundId != null) {
                    // The gateway may have succeeded before a timeout, and a
                    // webhook may have recorded that gateway refund meanwhile.
                    // Return the existing credit note instead of failing or
                    // inserting a duplicate.
                    Map<String, Object> existingByGateway = queryOne("""
                            SELECT * FROM polar_billing.billing_credit_notes
                            WHERE tenant_id = ? AND gateway_refund_id = ?
                            """, tenantId, gatewayRefundId);
                    if (existingByGateway != null) {
                        Map<String, Object> refreshedPayment = queryOne(
                                "SELECT * FROM polar_billing.billing_payments WHERE payment_id = ?",
                                request.paymentId());
                        return new RefundResponse(mapPayment(refreshedPayment),
                                mapCreditNote(existingByGateway), false);
                    }
                }
                String newStatus = refundedAfter >= longValue(payment.get("amount_paise"))
                        ? "REFUNDED" : "PARTIALLY_REFUNDED";
                jdbc.update("""
                        UPDATE polar_billing.billing_payments
                        SET refunded_paise = ?, payment_status = ?, updated_by = ?,
                            updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                        WHERE payment_id = ?
                        """, refundedAfter, newStatus, actorId, request.paymentId());
                String fy = Pricing.financialYear(today);
                boolean testMode = Boolean.TRUE.equals(invoice.get("test_mode"));
                String bookMode = str(invoice.get("book_mode"));
                boolean demo = settings.isDemo() || "DEMO".equals(bookMode);
                String docType = demo ? "DEMO_CREDIT_NOTE"
                        : (testMode ? "TEST_CREDIT_NOTE" : "CREDIT_NOTE");
                String prefix = demo ? settings.creditNotePrefix()
                        : (testMode ? "TEST" : settings.creditNotePrefix());
                long serial = nextSerial(docType, fy, prefix);
                String creditNoteNumber = Pricing.serial(prefix, today, serial);
                String documentTitle = demo ? "DEMO - NOT A TAX INVOICE" : "Credit Note";
                TaxReversal reversal = reversalFor(invoice, refundedAfter);
                long taxableReversal = reversal.taxable();
                long cgst = reversal.cgst();
                long sgst = reversal.sgst();
                long igst = reversal.igst();
                UUID creditNoteId = UUID.randomUUID();
                jdbc.update("""
                        INSERT INTO polar_billing.billing_credit_notes
                            (credit_note_id, tenant_id, invoice_id, payment_id, credit_note_number,
                             financial_year, credit_note_date, document_title, reason, amount_paise,
                             taxable_reversal_paise, cgst_paise, sgst_paise, igst_paise,
                             total_paise, currency, test_mode, book_mode, gateway_refund_id,
                             gateway_status, idempotency_key, created_by)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, creditNoteId, tenantId, uuid(invoice.get("invoice_id")),
                        request.paymentId(), creditNoteNumber, fy, today, documentTitle,
                        request.reason().trim(), amount, taxableReversal, cgst, sgst, igst, amount,
                        str(invoice.get("currency")), testMode, bookMode, gatewayRefundId,
                        "RAZORPAY".equals(str(payment.get("gateway")))
                                ? (gatewayRefundId == null ? "RECORDED" : "PROCESSED") : "RECORDED",
                        idemKey, actorId);
                Map<String, Object> creditRow = queryOne("""
                        SELECT * FROM polar_billing.billing_credit_notes WHERE credit_note_id = ?
                        """, creditNoteId);
                Map<String, Object> refundMeta = new LinkedHashMap<>();
                refundMeta.put("tenantId", tenantId.toString());
                refundMeta.put("paymentId", request.paymentId().toString());
                refundMeta.put("amountPaise", amount);
                refundMeta.put("reason", request.reason().trim());
                refundMeta.put("creditNoteNumber", creditNoteNumber);
                if (gatewayRefundId != null) {
                    refundMeta.put("gatewayRefundId", gatewayRefundId);
                }
                ledgerService.postCreditNote(tenantId, bookMode, creditRow, actorId);
                audit(tenantId, actorId, "BILLING_REFUND_PROCESSED", request.paymentId(), refundMeta);
                audit(tenantId, actorId, "BILLING_CREDIT_NOTE_ISSUED", creditNoteId, refundMeta);
                eventService.enqueue("REFUND_ISSUED", "REFUND_ISSUED:" + creditNoteId, tenantId,
                        creditNoteId, refundMeta, bookMode);
                Map<String, Object> refreshed = queryOne("""
                        SELECT * FROM polar_billing.billing_payments WHERE payment_id = ?
                        """, request.paymentId());
                return new RefundResponse(mapPayment(refreshed), mapCreditNote(creditRow), false);
            });
        });
    }

    public List<PaymentResponse> listPayments(UUID tenantId) {
        return platformTx.execute(() -> {
            String sql = "SELECT * FROM polar_billing.billing_payments WHERE is_deleted = FALSE"
                    + (tenantId == null ? "" : " AND tenant_id = ?")
                    + " ORDER BY paid_at DESC LIMIT 500";
            Object[] args = tenantId == null ? new Object[0] : new Object[]{tenantId};
            return jdbc.query(sql, (rs, rowNum) -> mapPaymentRow(rs), args).stream().toList();
        });
    }

    public List<InvoiceResponse> listInvoices(UUID tenantId) {
        return platformTx.execute(() -> {
            String sql = "SELECT * FROM polar_billing.billing_invoices"
                    + (tenantId == null ? "" : " WHERE tenant_id = ?")
                    + " ORDER BY created_at DESC LIMIT 500";
            Object[] args = tenantId == null ? new Object[0] : new Object[]{tenantId};
            return jdbc.query(sql, (rs, rowNum) -> mapInvoiceRow(rs), args).stream().toList();
        });
    }

    public List<CreditNoteResponse> listCreditNotes(UUID tenantId) {
        return platformTx.execute(() -> {
            String sql = "SELECT * FROM polar_billing.billing_credit_notes"
                    + (tenantId == null ? "" : " WHERE tenant_id = ?")
                    + " ORDER BY created_at DESC LIMIT 500";
            Object[] args = tenantId == null ? new Object[0] : new Object[]{tenantId};
            return jdbc.query(sql, (rs, rowNum) -> mapCreditNoteRow(rs), args).stream().toList();
        });
    }

    public List<PaymentResponse> listTenantPayments(UUID tenantId) {
        return tenantTx.executeInTenant(tenantId, () -> jdbc.query("""
                SELECT * FROM polar_billing.billing_payments
                WHERE tenant_id = ? AND is_deleted = FALSE ORDER BY paid_at DESC LIMIT 500
                """, (rs, rowNum) -> mapPaymentRow(rs), tenantId));
    }

    public List<InvoiceResponse> listTenantInvoices(UUID tenantId) {
        return tenantTx.executeInTenant(tenantId, () -> jdbc.query("""
                SELECT * FROM polar_billing.billing_invoices
                WHERE tenant_id = ? ORDER BY created_at DESC LIMIT 500
                """, (rs, rowNum) -> mapInvoiceRow(rs), tenantId));
    }

    public List<CreditNoteResponse> listTenantCreditNotes(UUID tenantId) {
        return tenantTx.executeInTenant(tenantId, () -> jdbc.query("""
                SELECT * FROM polar_billing.billing_credit_notes
                WHERE tenant_id = ? ORDER BY created_at DESC LIMIT 500
                """, (rs, rowNum) -> mapCreditNoteRow(rs), tenantId));
    }

    public InvoiceResponse getTenantInvoice(UUID tenantId, UUID invoiceId) {
        return tenantTx.executeInTenant(tenantId, () -> {
            Map<String, Object> row = queryOne("""
                    SELECT * FROM polar_billing.billing_invoices
                    WHERE invoice_id = ? AND tenant_id = ?
                    """, invoiceId, tenantId);
            if (row == null) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND",
                        "Invoice was not found");
            }
            return mapInvoice(row);
        });
    }

    public byte[] getTenantInvoicePdf(UUID tenantId, UUID invoiceId) {
        InvoiceResponse invoice = getTenantInvoice(tenantId, invoiceId);
        return tenantTx.executeInTenant(tenantId, () -> {
            Map<String, Object> stored = queryOne("""
                    SELECT pdf_bytes FROM polar_billing.billing_invoice_pdfs WHERE invoice_id = ?
                    """, invoiceId);
            if (stored != null && stored.get("pdf_bytes") != null) {
                return (byte[]) stored.get("pdf_bytes");
            }
            byte[] pdf = InvoicePdfRenderer.render(invoice);
            jdbc.update("""
                    INSERT INTO polar_billing.billing_invoice_pdfs
                        (invoice_id, sha256, byte_size, pdf_bytes)
                    VALUES (?, ?, ?, ?) ON CONFLICT (invoice_id) DO NOTHING
                    """, invoiceId, sha256Hex(pdf), pdf.length, pdf);
            return pdf;
        });
    }

    public List<OverdueTenantResponse> listOverdueTenants() {
        return platformTx.execute(() -> {
            LocalDate today = LocalDate.now(Pricing.IST);
            return jdbc.query("""
                    SELECT s.tenant_id, t.display_name, t.slug, p.code AS plan_code,
                           s.subscription_status, s.current_period_end
                    FROM polar_tenant.tenant_subscriptions s
                    JOIN polar_tenant.tenant_tenants t ON t.tenant_id = s.tenant_id
                    JOIN polar_sys.sys_subscription_plans p ON p.plan_id = s.plan_id
                    WHERE s.is_deleted = FALSE AND t.is_deleted = FALSE
                      AND s.subscription_status IN ('ACTIVE', 'PAST_DUE')
                      AND s.current_period_end <= ?
                    ORDER BY s.current_period_end
                    """, (rs, rowNum) -> {
                LocalDate periodEnd = rs.getDate("current_period_end").toLocalDate();
                long daysOverdue = Math.max(0, ChronoUnit.DAYS.between(periodEnd, today));
                boolean locked = !today.isBefore(periodEnd.plusDays(TenantSubscriptionService.GRACE_DAYS));
                return new OverdueTenantResponse(
                        rs.getObject("tenant_id", UUID.class),
                        rs.getString("display_name"),
                        rs.getString("slug"),
                        rs.getString("plan_code"),
                        rs.getString("subscription_status"),
                        periodEnd,
                        daysOverdue,
                        locked);
            }, java.sql.Date.valueOf(today));
        });
    }

    public String exportGstRegister(LocalDate from, LocalDate to) {
        return exportGstRegister(from, to, null);
    }

    public String exportGstRegister(LocalDate from, LocalDate to, String bookMode) {
        return platformTx.execute(() -> {
            LocalDate start = from == null ? LocalDate.now(Pricing.IST).withMonth(1).withDayOfMonth(1) : from;
            LocalDate end = to == null ? LocalDate.now(Pricing.IST) : to;
            String mode = resolveBookMode(bookMode);
            boolean demo = BillingSettingsService.MODE_DEMO.equals(mode);
            StringBuilder csv = new StringBuilder();
            if (demo) {
                csv.append("DEMO - NOT A TAX INVOICE\n");
            }
            csv.append("documentType,documentNumber,documentDate,financialYear,recipientGstin,")
                    .append("recipientLegalName,recipientState,placeOfSupply,sacCode,taxablePaise,")
                    .append("taxRatePercent,cgstPaise,sgstPaise,igstPaise,totalPaise,currency\n");
            jdbc.query("""
                    SELECT * FROM polar_billing.billing_invoices
                    WHERE invoice_date BETWEEN ? AND ? AND test_mode = FALSE AND book_mode = ?
                    ORDER BY invoice_date, invoice_number
                    """, rs -> {
                csv.append("INVOICE,")
                        .append(csvCell(rs.getString("invoice_number"))).append(',')
                        .append(rs.getDate("invoice_date").toLocalDate()).append(',')
                        .append(csvCell(rs.getString("financial_year"))).append(',')
                        .append(csvCell(rs.getString("recipient_gstin"))).append(',')
                        .append(csvCell(rs.getString("recipient_legal_name"))).append(',')
                        .append(csvCell(rs.getString("recipient_state"))).append(',')
                        .append(csvCell(rs.getString("place_of_supply_state"))).append(',')
                        .append(csvCell(rs.getString("sac_code"))).append(',')
                        .append(rs.getLong("taxable_paise")).append(',')
                        .append(BigDecimal.valueOf(rs.getInt("tax_rate_bp"))
                                .movePointLeft(2).stripTrailingZeros().toPlainString()).append(',')
                        .append(rs.getLong("cgst_paise")).append(',')
                        .append(rs.getLong("sgst_paise")).append(',')
                        .append(rs.getLong("igst_paise")).append(',')
                        .append(rs.getLong("total_paise")).append(',')
                        .append(csvCell(rs.getString("currency"))).append('\n');
            }, java.sql.Date.valueOf(start), java.sql.Date.valueOf(end), mode);
            jdbc.query("""
                    SELECT c.*, i.recipient_gstin, i.recipient_legal_name, i.recipient_state,
                           i.place_of_supply_state, i.sac_code, i.tax_rate_bp, i.currency
                    FROM polar_billing.billing_credit_notes c
                    JOIN polar_billing.billing_invoices i ON i.invoice_id = c.invoice_id
                    WHERE c.credit_note_date BETWEEN ? AND ? AND c.test_mode = FALSE
                      AND c.book_mode = ?
                    ORDER BY c.credit_note_date, c.credit_note_number
                    """, rs -> {
                csv.append("CREDIT_NOTE,")
                        .append(csvCell(rs.getString("credit_note_number"))).append(',')
                        .append(rs.getDate("credit_note_date").toLocalDate()).append(',')
                        .append(csvCell(rs.getString("financial_year"))).append(',')
                        .append(csvCell(rs.getString("recipient_gstin"))).append(',')
                        .append(csvCell(rs.getString("recipient_legal_name"))).append(',')
                        .append(csvCell(rs.getString("recipient_state"))).append(',')
                        .append(csvCell(rs.getString("place_of_supply_state"))).append(',')
                        .append(csvCell(rs.getString("sac_code"))).append(',')
                        .append(rs.getLong("taxable_reversal_paise")).append(',')
                        .append(BigDecimal.valueOf(rs.getInt("tax_rate_bp"))
                                .movePointLeft(2).stripTrailingZeros().toPlainString()).append(',')
                        .append(rs.getLong("cgst_paise")).append(',')
                        .append(rs.getLong("sgst_paise")).append(',')
                        .append(rs.getLong("igst_paise")).append(',')
                        .append(rs.getLong("total_paise")).append(',')
                        .append(csvCell(rs.getString("currency"))).append('\n');
            }, java.sql.Date.valueOf(start), java.sql.Date.valueOf(end), mode);
            if (demo) {
                csv.append("DEMO - NOT A TAX INVOICE\n");
            }
            return csv.toString();
        });
    }

    private String resolveBookMode(String bookMode) {
        String mode = bookMode == null || bookMode.isBlank()
                ? settingsService.load().mode() : bookMode.trim().toUpperCase(Locale.ROOT);
        if (!BillingSettingsService.MODE_DEMO.equals(mode)
                && !BillingSettingsService.MODE_LIVE.equals(mode)) {
            throw bad("bookMode must be DEMO or LIVE");
        }
        return mode;
    }

    /** GSTR-1 summary (B2B invoices and credit notes) in paise, marked DEMO outside LIVE. */
    public String exportGstr1(LocalDate from, LocalDate to, String bookMode) {
        return platformTx.execute(() -> {
            LocalDate start = from == null ? LocalDate.now(Pricing.IST).withMonth(1).withDayOfMonth(1) : from;
            LocalDate end = to == null ? LocalDate.now(Pricing.IST) : to;
            String mode = resolveBookMode(bookMode);
            boolean demo = BillingSettingsService.MODE_DEMO.equals(mode);
            StringBuilder csv = new StringBuilder();
            if (demo) {
                csv.append("DEMO - NOT A TAX INVOICE\n");
            }
            csv.append("GSTR-1 SUMMARY").append(demo ? " (DEMO - NOT A TAX INVOICE)" : "").append('\n');
            csv.append("section,documentNumber,documentDate,recipientGstin,recipientLegalName,")
                    .append("placeOfSupplyState,placeOfSupplyCode,ratePercent,taxablePaise,")
                    .append("cgstPaise,sgstPaise,igstPaise,totalPaise,currency\n");
            long[] inv = {0, 0, 0, 0, 0};
            jdbc.query("""
                    SELECT * FROM polar_billing.billing_invoices
                    WHERE invoice_date BETWEEN ? AND ? AND test_mode = FALSE AND book_mode = ?
                    ORDER BY invoice_date, invoice_number
                    """, rs -> {
                long taxable = rs.getLong("taxable_paise");
                long cgst = rs.getLong("cgst_paise");
                long sgst = rs.getLong("sgst_paise");
                long igst = rs.getLong("igst_paise");
                long total = rs.getLong("total_paise");
                inv[0] += taxable; inv[1] += cgst; inv[2] += sgst; inv[3] += igst; inv[4] += total;
                csv.append("B2B_INVOICE,")
                        .append(csvCell(rs.getString("invoice_number"))).append(',')
                        .append(rs.getDate("invoice_date").toLocalDate()).append(',')
                        .append(csvCell(rs.getString("recipient_gstin"))).append(',')
                        .append(csvCell(rs.getString("recipient_legal_name"))).append(',')
                        .append(csvCell(rs.getString("place_of_supply_state"))).append(',')
                        .append(csvCell(rs.getString("place_of_supply_state_code"))).append(',')
                        .append(BigDecimal.valueOf(rs.getInt("tax_rate_bp"))
                                .movePointLeft(2).stripTrailingZeros().toPlainString()).append(',')
                        .append(taxable).append(',').append(cgst).append(',').append(sgst).append(',')
                        .append(igst).append(',').append(total).append(',')
                        .append(csvCell(rs.getString("currency"))).append('\n');
            }, java.sql.Date.valueOf(start), java.sql.Date.valueOf(end), mode);
            long[] cn = {0, 0, 0, 0, 0};
            jdbc.query("""
                    SELECT c.*, i.recipient_gstin, i.recipient_legal_name,
                           i.place_of_supply_state, i.place_of_supply_state_code, i.tax_rate_bp,
                           i.currency
                    FROM polar_billing.billing_credit_notes c
                    JOIN polar_billing.billing_invoices i ON i.invoice_id = c.invoice_id
                    WHERE c.credit_note_date BETWEEN ? AND ? AND c.test_mode = FALSE
                      AND c.book_mode = ?
                    ORDER BY c.credit_note_date, c.credit_note_number
                    """, rs -> {
                long taxable = rs.getLong("taxable_reversal_paise");
                long cgst = rs.getLong("cgst_paise");
                long sgst = rs.getLong("sgst_paise");
                long igst = rs.getLong("igst_paise");
                long total = rs.getLong("total_paise");
                cn[0] += taxable; cn[1] += cgst; cn[2] += sgst; cn[3] += igst; cn[4] += total;
                csv.append("B2B_CREDIT_NOTE,")
                        .append(csvCell(rs.getString("credit_note_number"))).append(',')
                        .append(rs.getDate("credit_note_date").toLocalDate()).append(',')
                        .append(csvCell(rs.getString("recipient_gstin"))).append(',')
                        .append(csvCell(rs.getString("recipient_legal_name"))).append(',')
                        .append(csvCell(rs.getString("place_of_supply_state"))).append(',')
                        .append(csvCell(rs.getString("place_of_supply_state_code"))).append(',')
                        .append(BigDecimal.valueOf(rs.getInt("tax_rate_bp"))
                                .movePointLeft(2).stripTrailingZeros().toPlainString()).append(',')
                        .append(taxable).append(',').append(cgst).append(',').append(sgst).append(',')
                        .append(igst).append(',').append(total).append(',')
                        .append(csvCell(rs.getString("currency"))).append('\n');
            }, java.sql.Date.valueOf(start), java.sql.Date.valueOf(end), mode);
            csv.append("TOTAL_INVOICES,,,,,,,").append(inv[0]).append(',').append(inv[1])
                    .append(',').append(inv[2]).append(',').append(inv[3]).append(',')
                    .append(inv[4]).append(",INR\n");
            csv.append("TOTAL_CREDIT_NOTES,,,,,,,").append(cn[0]).append(',').append(cn[1])
                    .append(',').append(cn[2]).append(',').append(cn[3]).append(',')
                    .append(cn[4]).append(",INR\n");
            if (demo) {
                csv.append("DEMO - NOT A TAX INVOICE\n");
            }
            return csv.toString();
        });
    }

    /** GSTR-3B summary (outward supplies net of credit notes) in paise. */
    public String exportGstr3b(LocalDate from, LocalDate to, String bookMode) {
        return platformTx.execute(() -> {
            LocalDate start = from == null ? LocalDate.now(Pricing.IST).withMonth(1).withDayOfMonth(1) : from;
            LocalDate end = to == null ? LocalDate.now(Pricing.IST) : to;
            String mode = resolveBookMode(bookMode);
            boolean demo = BillingSettingsService.MODE_DEMO.equals(mode);
            Map<String, Object> inv = jdbc.queryForMap("""
                    SELECT COALESCE(SUM(taxable_paise), 0) AS taxable,
                           COALESCE(SUM(cgst_paise), 0) AS cgst,
                           COALESCE(SUM(sgst_paise), 0) AS sgst,
                           COALESCE(SUM(igst_paise), 0) AS igst,
                           COALESCE(SUM(total_paise), 0) AS total
                    FROM polar_billing.billing_invoices
                    WHERE invoice_date BETWEEN ? AND ? AND test_mode = FALSE AND book_mode = ?
                    """, java.sql.Date.valueOf(start), java.sql.Date.valueOf(end), mode);
            Map<String, Object> cn = jdbc.queryForMap("""
                    SELECT COALESCE(SUM(taxable_reversal_paise), 0) AS taxable,
                           COALESCE(SUM(cgst_paise), 0) AS cgst,
                           COALESCE(SUM(sgst_paise), 0) AS sgst,
                           COALESCE(SUM(igst_paise), 0) AS igst,
                           COALESCE(SUM(total_paise), 0) AS total
                    FROM polar_billing.billing_credit_notes
                    WHERE credit_note_date BETWEEN ? AND ? AND test_mode = FALSE AND book_mode = ?
                    """, java.sql.Date.valueOf(start), java.sql.Date.valueOf(end), mode);
            long it = longValue(inv.get("taxable")), ic = longValue(inv.get("cgst"));
            long is = longValue(inv.get("sgst")), ii = longValue(inv.get("igst"));
            long total = longValue(inv.get("total"));
            long ct = longValue(cn.get("taxable")), cc = longValue(cn.get("cgst"));
            long cs = longValue(cn.get("sgst")), ci = longValue(cn.get("igst"));
            long ctotal = longValue(cn.get("total"));
            StringBuilder csv = new StringBuilder();
            if (demo) {
                csv.append("DEMO - NOT A TAX INVOICE\n");
            }
            csv.append("GSTR-3B SUMMARY").append(demo ? " (DEMO - NOT A TAX INVOICE)" : "").append('\n');
            csv.append("section,description,taxablePaise,cgstPaise,sgstPaise,igstPaise,totalPaise\n");
            csv.append("3.1(a),Outward taxable supplies (other than zero rated, nil rated and exempted),")
                    .append(it).append(',').append(ic).append(',').append(is).append(',')
                    .append(ii).append(',').append(total).append('\n');
            csv.append("3.1(a)-CN,Credit notes issued,")
                    .append(ct).append(',').append(cc).append(',').append(cs).append(',')
                    .append(ci).append(',').append(ctotal).append('\n');
            csv.append("3.1(a)-NET,Net outward taxable supplies,")
                    .append(it - ct).append(',').append(ic - cc).append(',').append(is - cs).append(',')
                    .append(ii - ci).append(',').append(total - ctotal).append('\n');
            csv.append("4,Input tax credit (not tracked in this release),0,0,0,0,0\n");
            csv.append("NET_PAYABLE,Net GST payable (before ITC and RCM),0,")
                    .append(ic - cc).append(',').append(is - cs).append(',').append(ii - ci)
                    .append(',').append((ic - cc) + (is - cs) + (ii - ci)).append('\n');
            if (demo) {
                csv.append("DEMO - NOT A TAX INVOICE\n");
            }
            return csv.toString();
        });
    }

    public Map<String, Object> emailTenantInvoice(UUID tenantId, UUID invoiceId, UUID actorId) {
        return tenantTx.executeInTenant(tenantId, () -> sendInvoiceEmail(tenantId, invoiceId, actorId));
    }

    public Map<String, Object> emailInvoiceForPlatform(UUID invoiceId, UUID actorId) {
        UUID tenantId = platformTx.execute(() -> {
            Map<String, Object> row = queryOne(
                    "SELECT tenant_id FROM polar_billing.billing_invoices WHERE invoice_id = ?",
                    invoiceId);
            if (row == null) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND",
                        "Invoice was not found");
            }
            return uuid(row.get("tenant_id"));
        });
        return tenantTx.executeInTenant(tenantId, () -> sendInvoiceEmail(tenantId, invoiceId, actorId));
    }

    private Map<String, Object> sendInvoiceEmail(UUID tenantId, UUID invoiceId, UUID actorId) {
        Map<String, Object> row = queryOne("""
                SELECT * FROM polar_billing.billing_invoices
                WHERE invoice_id = ? AND tenant_id = ?
                """, invoiceId, tenantId);
        if (row == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND",
                    "Invoice was not found");
        }
        InvoiceResponse invoice = mapInvoice(row);
        String email = invoice.recipientBillingEmail();
        if (email == null || email.isBlank()) {
            Map<String, Object> profile = queryOne("""
                    SELECT billing_email FROM polar_billing.billing_profiles
                    WHERE tenant_id = ? AND is_deleted = FALSE
                    """, tenantId);
            email = profile == null ? null : str(profile.get("billing_email"));
        }
        if (email == null || email.isBlank()) {
            throw bad("Add a billing email to the billing profile before emailing the invoice");
        }
        boolean demo = invoice.documentTitle() != null && invoice.documentTitle().contains("DEMO");
        String marker = "DEMO - NOT A TAX INVOICE";
        String subject = (demo ? marker + " - " : "") + "Invoice " + invoice.invoiceNumber();
        StringBuilder body = new StringBuilder();
        if (demo) {
            body.append(marker).append('\n');
        }
        body.append("Hello,\n\n")
                .append("Invoice ").append(invoice.invoiceNumber())
                .append(" dated ").append(invoice.invoiceDate())
                .append(" for ").append(invoice.planName()).append(" (")
                .append(invoice.billingCycle()).append(") is available in your billing console.\n")
                .append("Total: ").append(invoice.totalPaise()).append(" paise (")
                .append(invoice.currency()).append(")\n")
                .append("Taxable: ").append(invoice.taxablePaise()).append(" paise; CGST ")
                .append(invoice.cgstPaise()).append(", SGST ").append(invoice.sgstPaise())
                .append(", IGST ").append(invoice.igstPaise()).append(" paise\n\n")
                .append("Sign in to POLAR HRMS > Billing to download the PDF.\n");
        if (demo) {
            body.append(marker).append('\n');
        }
        try {
            emailService.sendWorkflowEmail(tenantId, email, "BILLING_INVOICE", subject, body.toString());
        } catch (RuntimeException ex) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "EMAIL_FAILED",
                    "Invoice email could not be sent");
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("invoiceId", invoiceId.toString());
        meta.put("invoiceNumber", invoice.invoiceNumber());
        meta.put("recipient", email);
        meta.put("demo", demo);
        audit(tenantId, actorId, "BILLING_INVOICE_EMAILED", invoiceId, meta);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("invoiceId", invoiceId);
        result.put("invoiceNumber", invoice.invoiceNumber());
        result.put("recipient", email);
        result.put("status", "SENT");
        result.put("demo", demo);
        return result;
    }

    /**
     * Reconciles pending Razorpay orders for one tenant. Called by the
     * 15-minute billing job inside the tenant transaction.
     */
    public int reconcileTenantPending(UUID tenantId) {
        if (!properties.razorpayConfigured()) {
            return 0;
        }
        List<Map<String, Object>> orders = jdbc.queryForList("""
                SELECT * FROM polar_billing.billing_orders
                WHERE tenant_id = ? AND order_status = 'PENDING' AND gateway = 'RAZORPAY'
                  AND gateway_order_id IS NOT NULL AND is_deleted = FALSE
                """, tenantId);
        int activated = 0;
        for (Map<String, Object> order : orders) {
            String gatewayOrderId = str(order.get("gateway_order_id"));
            List<Map<String, Object>> payments;
            try {
                payments = razorpay.fetchOrderPayments(gatewayOrderId);
            } catch (RuntimeException ex) {
                eventService.raiseAlert("RECONCILE_FAILED", "WARNING", tenantId,
                        "Could not fetch Razorpay payments for order " + gatewayOrderId,
                        Map.of("gatewayOrderId", gatewayOrderId,
                                "orderId", uuid(order.get("order_id")).toString()));
                continue;
            }
            for (Map<String, Object> payment : payments) {
                String status = str(payment.get("status"));
                                        if (!"captured".equalsIgnoreCase(status)) {
                            continue;
                        }
                Object amountObj = payment.get("amount");
                long amount = amountObj instanceof Number n ? n.longValue() : -1L;
                if (amount != longValue(order.get("total_paise"))) {
                    continue;
                }
                String paymentId = str(payment.get("id"));
                UUID orderId = uuid(order.get("order_id"));
                Map<String, Object> fresh = queryOne("""
                        SELECT * FROM polar_billing.billing_orders
                        WHERE order_id = ? AND is_deleted = FALSE FOR UPDATE
                        """, orderId);
                if (fresh == null || !"PENDING".equals(str(fresh.get("order_status")))) {
                    continue;
                }
                completePayment(fresh, paymentId, "RAZORPAY", SYSTEM_ACTOR, null, true);
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("orderId", orderId.toString());
                meta.put("gatewayPaymentId", paymentId);
                meta.put("reconciled", true);
                audit(tenantId, SYSTEM_ACTOR, "BILLING_RECONCILED", orderId, meta);
                activated++;
                break;
            }
        }
        return activated;
    }

    /**
     * Scheduled recovery of refunds that happened at the gateway but whose
     * webhook was missed. Idempotent by gateway refund id.
     */
    public int reconcileTenantRefunds(UUID tenantId) {
        if (!properties.razorpayConfigured()) {
            return 0;
        }
        List<Map<String, Object>> payments = jdbc.queryForList("""
                SELECT payment_id, gateway_payment_id FROM polar_billing.billing_payments
                WHERE tenant_id = ? AND gateway = 'RAZORPAY'
                  AND gateway_payment_id IS NOT NULL AND is_deleted = FALSE
                  AND payment_status IN ('CAPTURED', 'PARTIALLY_REFUNDED')
                ORDER BY paid_at DESC LIMIT 100
                """, tenantId);
        int synced = 0;
        for (Map<String, Object> row : payments) {
            UUID paymentId = uuid(row.get("payment_id"));
            String gatewayPaymentId = str(row.get("gateway_payment_id"));
            List<Map<String, Object>> refunds;
            try {
                refunds = razorpay.fetchPaymentRefunds(gatewayPaymentId);
            } catch (RuntimeException ex) {
                eventService.raiseAlert("RECONCILE_REFUND_FAILED", "WARNING", tenantId,
                        "Could not fetch Razorpay refunds for payment " + gatewayPaymentId,
                        Map.of("gatewayPaymentId", gatewayPaymentId));
                continue;
            }
            for (Map<String, Object> refund : refunds) {
                String refundId = str(refund.get("id"));
                long amount = RazorpayClient.asPaise(refund.get("amount"));
                String status = str(refund.get("status"));
                if (refundId == null || refundId.isBlank() || amount <= 0) {
                    continue;
                }
                if (status != null && !status.isBlank()
                        && !"processed".equalsIgnoreCase(status)) {
                    continue;
                }
                Map<String, Object> existing = queryOne("""
                        SELECT credit_note_id FROM polar_billing.billing_credit_notes
                        WHERE tenant_id = ? AND gateway_refund_id = ?
                        """, tenantId, refundId);
                if (existing != null) {
                    continue;
                }
                Map<String, Object> payment = queryOne("""
                        SELECT * FROM polar_billing.billing_payments
                        WHERE payment_id = ? AND is_deleted = FALSE FOR UPDATE
                        """, paymentId);
                if (payment == null) {
                    continue;
                }
                existing = queryOne("""
                        SELECT credit_note_id FROM polar_billing.billing_credit_notes
                        WHERE tenant_id = ? AND gateway_refund_id = ?
                        """, tenantId, refundId);
                if (existing != null) {
                    continue;
                }
                long refundable = longValue(payment.get("amount_paise"))
                        - longValue(payment.get("refunded_paise"));
                if (amount > refundable) {
                    eventService.raiseAlert("RECONCILE_REFUND_MISMATCH", "WARNING", tenantId,
                            "Gateway refund " + refundId + " exceeds the refundable balance",
                            Map.of("gatewayRefundId", refundId, "paymentId", paymentId.toString()));
                    continue;
                }
                Map<String, Object> invoice = queryOne("""
                        SELECT * FROM polar_billing.billing_invoices WHERE payment_id = ?
                        """, paymentId);
                if (invoice == null) {
                    continue;
                }
                long refundedAfter = longValue(payment.get("refunded_paise")) + amount;
                TaxReversal reversal = reversalFor(invoice, refundedAfter);
                long taxableReversal = reversal.taxable();
                long cgst = reversal.cgst();
                long sgst = reversal.sgst();
                long igst = reversal.igst();
                BillingSettings settings = settingsService.load();
                LocalDate today = LocalDate.now(Pricing.IST);
                String fy = Pricing.financialYear(today);
                String bookMode = str(invoice.get("book_mode"));
                if (bookMode == null || "UNCLASSIFIED".equals(bookMode)) {
                    bookMode = settings.mode();
                }
                boolean demo = settings.isDemo() || "DEMO".equals(bookMode);
                String docType = demo ? "DEMO_CREDIT_NOTE" : "CREDIT_NOTE";
                String prefix = settings.creditNotePrefix();
                long serial = nextSerial(docType, fy, prefix);
                String creditNumber = Pricing.serial(prefix, today, serial);
                String documentTitle = demo ? "DEMO - NOT A TAX INVOICE" : "Credit Note";
                String newStatus = refundedAfter >= longValue(payment.get("amount_paise"))
                        ? "REFUNDED" : "PARTIALLY_REFUNDED";
                jdbc.update("""
                        UPDATE polar_billing.billing_payments
                        SET refunded_paise = ?, payment_status = ?,
                            updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                        WHERE payment_id = ?
                        """, refundedAfter, newStatus, paymentId);
                UUID creditId = UUID.randomUUID();
                jdbc.update("""
                        INSERT INTO polar_billing.billing_credit_notes
                            (credit_note_id, tenant_id, invoice_id, payment_id, credit_note_number,
                             financial_year, credit_note_date, document_title, reason, amount_paise,
                             taxable_reversal_paise, cgst_paise, sgst_paise, igst_paise,
                             total_paise, currency, test_mode, book_mode, gateway_refund_id,
                             gateway_status, created_by)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, creditId, tenantId, uuid(invoice.get("invoice_id")), paymentId,
                        creditNumber, fy, today, documentTitle,
                        "Gateway refund reconciled: " + refundId, amount, taxableReversal,
                        cgst, sgst, igst, amount, str(invoice.get("currency")),
                        Boolean.TRUE.equals(invoice.get("test_mode")), bookMode, refundId,
                        "PROCESSED", SYSTEM_ACTOR);
                Map<String, Object> creditRow = queryOne("""
                        SELECT * FROM polar_billing.billing_credit_notes WHERE credit_note_id = ?
                        """, creditId);
                ledgerService.postCreditNote(tenantId, bookMode, creditRow, SYSTEM_ACTOR);
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("tenantId", tenantId.toString());
                meta.put("paymentId", paymentId.toString());
                meta.put("amountPaise", amount);
                meta.put("gatewayRefundId", refundId);
                meta.put("creditNoteNumber", creditNumber);
                meta.put("reconciled", true);
                audit(tenantId, SYSTEM_ACTOR, "BILLING_REFUND_SYNCED", paymentId, meta);
                eventService.enqueue("REFUND_SYNCED", "REFUND_SYNCED:" + refundId, tenantId,
                        creditId, meta, bookMode);
                synced++;
            }
        }
        return synced;
    }

    /**
     * Scheduled import of Razorpay settlements (last 30 days, first 100).
     * Idempotent by gateway settlement id through the ledger import.
     */
    public int reconcileGatewaySettlements() {
        if (!properties.razorpayConfigured()) {
            return 0;
        }
        long from = Instant.now().minus(30, ChronoUnit.DAYS).getEpochSecond();
        long to = Instant.now().plus(1, ChronoUnit.DAYS).getEpochSecond();
        List<Map<String, Object>> settlements;
        try {
            settlements = razorpay.fetchSettlements(from, to);
        } catch (RuntimeException ex) {
            eventService.raiseAlert("RECONCILE_SETTLEMENT_FAILED", "WARNING", null,
                    "Could not fetch Razorpay settlements", Map.of());
            return 0;
        }
        String bookMode = settingsService.load().mode();
        int imported = 0;
        for (Map<String, Object> settlement : settlements) {
            String id = str(settlement.get("id"));
            if (id == null || id.isBlank()) {
                continue;
            }
            String status = str(settlement.get("status"));
            if ("failed".equalsIgnoreCase(status)) {
                continue;
            }
            long net = RazorpayClient.asPaise(settlement.get("amount"));
            long fees = RazorpayClient.asPaise(settlement.get("fees"))
                    + RazorpayClient.asPaise(settlement.get("tax"));
            long gross = settlement.get("gross_amount") != null
                    || settlement.get("grossPaise") != null
                    ? RazorpayClient.asPaise(settlement.get("gross_amount") != null
                            ? settlement.get("gross_amount") : settlement.get("grossPaise"))
                    : net + fees;
            LocalDate settlementDate = LocalDate.now(Pricing.IST);
            Object createdAt = settlement.get("created_at");
            long epoch = RazorpayClient.asPaise(createdAt);
            if (epoch > 0) {
                settlementDate = Instant.ofEpochSecond(epoch)
                        .atZone(Pricing.IST).toLocalDate();
            }
            List<Map<String, Object>> items = new ArrayList<>();
            if (settlement.get("items") instanceof List<?> rawItems) {
                for (Object raw : rawItems) {
                    if (!(raw instanceof Map<?, ?> map)) {
                        continue;
                    }
                    String gatewayPaymentId = str(map.get("gatewayPaymentId"));
                    if (gatewayPaymentId == null) {
                        gatewayPaymentId = str(map.get("payment_id"));
                    }
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("gatewayPaymentId", gatewayPaymentId);
                    item.put("amountPaise", map.get("amountPaise") != null
                            ? RazorpayClient.asPaise(map.get("amountPaise"))
                            : RazorpayClient.asPaise(map.get("amount")));
                    item.put("feePaise", map.get("feePaise") != null
                            ? RazorpayClient.asPaise(map.get("feePaise"))
                            : RazorpayClient.asPaise(map.get("fees")));
                    items.add(item);
                }
            }
            Map<String, Object> request = new LinkedHashMap<>();
            request.put("gateway", "RAZORPAY");
            request.put("gatewaySettlementId", id);
            request.put("settlementDate", settlementDate.toString());
            request.put("grossPaise", gross);
            request.put("feePaise", fees);
            request.put("netPaise", net);
            request.put("bookMode", bookMode);
            request.put("items", items);
            try {
                Map<String, Object> result = ledgerService.importSettlement(request, null);
                if (!Boolean.TRUE.equals(result.get("duplicate"))) {
                    imported++;
                }
            } catch (RuntimeException ex) {
                eventService.raiseAlert("RECONCILE_SETTLEMENT_FAILED", "WARNING", null,
                        "Could not import Razorpay settlement " + id,
                        Map.of("gatewaySettlementId", id));
            }
        }
        return imported;
    }

    public ReconcileResponse reconcile(ReconcileRequest request) {
        return platformTx.execute(() -> {
            if (!properties.razorpayConfigured()) {
                return new ReconcileResponse(false, 0, 0, 0,
                        "Razorpay keys are not configured; no gateway reconciliation was possible");
            }
            String sql = """
                    SELECT order_id, tenant_id, gateway_order_id, total_paise
                    FROM polar_billing.billing_orders
                    WHERE order_status = 'PENDING' AND gateway = 'RAZORPAY'
                      AND gateway_order_id IS NOT NULL AND is_deleted = FALSE
                    """ + (request != null && request.orderId() != null ? " AND order_id = ?" : "")
                    + " ORDER BY created_at LIMIT 100";
            Object[] args = request != null && request.orderId() != null
                    ? new Object[]{request.orderId()} : new Object[0];
            List<Map<String, Object>> orders = jdbc.queryForList(sql, args);
            int checked = 0;
            int activated = 0;
            int failed = 0;
            for (Map<String, Object> pending : orders) {
                UUID orderId = uuid(pending.get("order_id"));
                UUID tenantId = uuid(pending.get("tenant_id"));
                String gatewayOrderId = str(pending.get("gateway_order_id"));
                checked++;
                try {
                    List<Map<String, Object>> payments = razorpay.fetchOrderPayments(gatewayOrderId);
                    Map<String, Object> captured = null;
                    long expectedPaise = longValue(pending.get("total_paise"));
                    for (Map<String, Object> payment : payments) {
                        if ("captured".equalsIgnoreCase(str(payment.get("status")))
                                && gatewayOrderId.equals(str(payment.get("order_id")))
                                && RazorpayClient.asPaise(payment.get("amount")) == expectedPaise) {
                            captured = payment;
                            break;
                        }
                    }
                    if (captured == null) {
                        continue;
                    }
                    String paymentId = str(captured.get("id"));
                    tenantTx.executeInTenant(tenantId, () -> {
                        Map<String, Object> order = lockOrder(orderId);
                        completePayment(order, paymentId, "RAZORPAY", SYSTEM_ACTOR, null, true);
                        Map<String, Object> meta = new LinkedHashMap<>();
                        meta.put("orderId", orderId.toString());
                        meta.put("tenantId", tenantId.toString());
                        meta.put("paymentId", paymentId);
                        audit(tenantId, SYSTEM_ACTOR, "BILLING_RECONCILED", orderId, meta);
                        return null;
                    });
                    activated++;
                } catch (RuntimeException ex) {
                    failed++;
                }
            }
            return new ReconcileResponse(true, checked, activated, failed,
                    "Reconciled " + checked + " pending orders");
        });
    }

    // ------------------------------------------------------------------
    // Mapping helpers
    // ------------------------------------------------------------------

    private Map<String, Object> lockOrder(UUID orderId) {
        Map<String, Object> order = queryOne("""
                SELECT * FROM polar_billing.billing_orders
                WHERE order_id = ? AND is_deleted = FALSE FOR UPDATE
                """, orderId);
        if (order == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND",
                    "Billing order was not found");
        }
        return order;
    }

    private void requireOrderTenant(Map<String, Object> order, UUID tenantId) {
        if (!tenantId.equals(uuid(order.get("tenant_id")))) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND",
                    "Billing order was not found");
        }
    }

    private void requireTenant(UUID tenantId) {
        Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
        if (tenant == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "TENANT_NOT_FOUND",
                    "Tenant was not found");
        }
    }

    private Map<String, Object> queryOne(String sql, Object... args) {
        List<Map<String, Object>> rows = jdbc.queryForList(sql, args);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** G-12: cancellation at period end, no automatic refund. */
    public TenantSubscriptionResponse cancelSubscription(UUID tenantId, String reason, UUID actorId) {
        if (reason == null || reason.isBlank()) {
            throw bad("A cancellation reason is required");
        }
        String cleanReason = reason.trim();
        return tenantTx.executeInTenant(tenantId, () -> {
            List<TenantSubscription> live = subscriptionRepository
                    .findLiveForUpdate(tenantId, LIVE_STATUSES);
            if (live.isEmpty()) {
                throw new BusinessException(HttpStatus.CONFLICT, "SUBSCRIPTION_NOT_FOUND",
                        "No live subscription is available to cancel");
            }
            TenantSubscription subscription = live.get(0);
            if (subscription.isCancelAtPeriodEnd()) {
                return subscriptionService.getSubscription(tenantId);
            }
            LocalDate today = LocalDate.now(Pricing.IST);
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("tenantId", tenantId.toString());
            meta.put("reason", cleanReason);
            meta.put("periodEnd", subscription.getCurrentPeriodEnd().toString());
            if (!today.isBefore(subscription.getCurrentPeriodEnd())) {
                subscription.cancel(cleanReason, Instant.now(), actorId);
                subscriptionRepository.saveAndFlush(subscription);
                audit(tenantId, actorId, "SUBSCRIPTION_CANCELLED", tenantId, meta);
            } else {
                subscription.requestCancellation(cleanReason, actorId);
                subscriptionRepository.saveAndFlush(subscription);
                audit(tenantId, actorId, "SUBSCRIPTION_CANCELLATION_SCHEDULED", tenantId, meta);
                notifyAdmins(tenantId, "SUBSCRIPTION_CANCELLED", "Subscription cancellation scheduled",
                        "Your subscription will end on " + subscription.getCurrentPeriodEnd()
                                + ". No automatic refund applies.",
                        "/dashboard/settings/subscription");
            }
            autopayService.revokeInCurrentTx(tenantId, "SUBSCRIPTION_CANCELLED", actorId,
                    "AUTOPAY_REVOKED_CANCELLATION");
            return subscriptionService.getSubscription(tenantId);
        });
    }

    public List<Map<String, Object>> listPaymentAttempts(UUID tenantId) {
        return tenantTx.executeInTenant(tenantId, () -> jdbc.query("""
                SELECT attempt_id, order_id, gateway_payment_id, reason, attempt_status,
                       created_at
                FROM polar_billing.billing_payment_attempts
                WHERE tenant_id = ? ORDER BY created_at DESC LIMIT 200
                """, (rs, rowNum) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("attemptId", rs.getObject("attempt_id", UUID.class));
            row.put("orderId", rs.getObject("order_id", UUID.class));
            row.put("gatewayPaymentId", rs.getString("gateway_payment_id"));
            row.put("reason", rs.getString("reason"));
            row.put("status", rs.getString("attempt_status"));
            row.put("createdAt", rs.getTimestamp("created_at").toInstant());
            return row;
        }, tenantId));
    }

    public List<Map<String, Object>> listPaymentAttemptsForPlatform(UUID tenantId) {
        return platformTx.execute(() -> {
            List<Map<String, Object>> rows = jdbc.query("""
                    SELECT a.attempt_id, a.tenant_id, a.order_id, a.gateway_payment_id, a.reason,
                           a.attempt_status, a.created_at
                    FROM polar_billing.billing_payment_attempts a
                    WHERE (?::uuid IS NULL OR a.tenant_id = ?::uuid)
                    ORDER BY a.created_at DESC LIMIT 200
                    """, (rs, rowNum) -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("attemptId", rs.getObject("attempt_id", UUID.class));
                row.put("tenantId", rs.getObject("tenant_id", UUID.class));
                row.put("orderId", rs.getObject("order_id", UUID.class));
                row.put("gatewayPaymentId", rs.getString("gateway_payment_id"));
                row.put("reason", rs.getString("reason"));
                row.put("status", rs.getString("attempt_status"));
                row.put("createdAt", rs.getTimestamp("created_at").toInstant());
                return row;
            }, tenantId, tenantId);
            return rows;
        });
    }

    private record TaxReversal(long taxable, long cgst, long sgst, long igst) {
    }

    /**
     * Cumulative credit-note reversal: every partial refund computes the target
     * reversal from the invoice totals and subtracts what was already credited,
     * so a series of partial refunds reconciles to the paise.
     */
    private TaxReversal reversalFor(Map<String, Object> invoice, long refundedAfter) {
        Map<String, Object> already = queryOne("""
                SELECT COALESCE(SUM(taxable_reversal_paise), 0) AS taxable,
                       COALESCE(SUM(cgst_paise), 0) AS cgst,
                       COALESCE(SUM(sgst_paise), 0) AS sgst,
                       COALESCE(SUM(igst_paise), 0) AS igst
                FROM polar_billing.billing_credit_notes WHERE invoice_id = ?
                """, uuid(invoice.get("invoice_id")));
        long alreadyTaxable = longValue(already.get("taxable"));
        long alreadyCgst = longValue(already.get("cgst"));
        long alreadySgst = longValue(already.get("sgst"));
        long alreadyIgst = longValue(already.get("igst"));
        long invoiceTotal = Math.max(1, longValue(invoice.get("total_paise")));
        long invoiceTaxable = longValue(invoice.get("taxable_paise"));
        long invoiceTax = longValue(invoice.get("cgst_paise"))
                + longValue(invoice.get("sgst_paise")) + longValue(invoice.get("igst_paise"));
        long cumTaxable = BigDecimal.valueOf(invoiceTaxable)
                .multiply(BigDecimal.valueOf(refundedAfter))
                .divide(BigDecimal.valueOf(invoiceTotal), 0, RoundingMode.HALF_UP)
                .longValueExact();
        long cumulativeTax = refundedAfter - cumTaxable;
        long cumCgst = 0;
        long cumIgst = 0;
        if (invoiceTax > 0) {
            cumCgst = BigDecimal.valueOf(longValue(invoice.get("cgst_paise")))
                    .multiply(BigDecimal.valueOf(cumulativeTax))
                    .divide(BigDecimal.valueOf(invoiceTax), 0, RoundingMode.HALF_UP)
                    .longValueExact();
            cumIgst = BigDecimal.valueOf(longValue(invoice.get("igst_paise")))
                    .multiply(BigDecimal.valueOf(cumulativeTax))
                    .divide(BigDecimal.valueOf(invoiceTax), 0, RoundingMode.HALF_UP)
                    .longValueExact();
            if (cumCgst + cumIgst > cumulativeTax) {
                long excess = cumCgst + cumIgst - cumulativeTax;
                if (cumIgst >= excess) {
                    cumIgst -= excess;
                } else {
                    cumCgst -= excess - cumIgst;
                    cumIgst = 0;
                }
            }
        }
        long taxable = Math.max(0, cumTaxable - alreadyTaxable);
        long alreadyTax = alreadyCgst + alreadySgst + alreadyIgst;
        long deltaTax = Math.max(0, cumulativeTax - alreadyTax);
        long cgst = Math.max(0, Math.min(deltaTax, cumCgst - alreadyCgst));
        long igst = Math.max(0, Math.min(deltaTax - cgst, cumIgst - alreadyIgst));
        long sgst = Math.max(0, deltaTax - cgst - igst);
        return new TaxReversal(taxable, cgst, sgst, igst);
    }

    private void recordPaymentFailure(UUID tenantId, UUID orderId, String gatewayPaymentId,
                                      String reason) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("orderId", orderId.toString());
        meta.put("reason", reason);
        if (gatewayPaymentId != null) {
            meta.put("gatewayPaymentId", gatewayPaymentId);
        }
        audit(tenantId, SYSTEM_ACTOR, "BILLING_PAYMENT_FAILED", orderId, meta);
        jdbc.update("""
                INSERT INTO polar_billing.billing_payment_attempts
                    (tenant_id, order_id, gateway_payment_id, reason, attempt_status)
                VALUES (?, ?, ?, ?, 'FAILED')
                """, tenantId, orderId, gatewayPaymentId, reason);
        notifyAdmins(tenantId, "BILLING_PAYMENT_FAILED", "Payment failed",
                "Your payment attempt failed: " + reason + ". You can retry from Billing.",
                "/dashboard/settings/subscription");
    }

    private void audit(UUID tenantId, UUID actorId, String action, UUID entityId,
                       Map<String, Object> metadata) {
        Map<String, Object> meta = new LinkedHashMap<>(metadata);
        meta.put("tenantId", tenantId.toString());
        auditService.recordSystem(tenantId, action, entityTypeFor(action), entityId, meta);
        if (actorId != null && !SYSTEM_ACTOR.equals(actorId) && isPlatformActor(actorId)) {
            auditService.recordPlatformEvent(actorId, action, entityTypeFor(action), entityId, meta);
        } else {
            auditService.recordPlatformSystemEvent(action, entityTypeFor(action), entityId, meta);
        }
    }

    private boolean isPlatformActor(UUID actorId) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM polar_sys.sys_platform_users
                WHERE platform_user_id = ? AND is_deleted = FALSE
                """, Integer.class, actorId);
        return count != null && count > 0;
    }

    private String entityTypeFor(String action) {
        if (action.startsWith("BILLING_PROFILE")) {
            return "BILLING_PROFILE";
        }
        if (action.startsWith("BILLING_INVOICE")) {
            return "BILLING_INVOICE";
        }
        if (action.startsWith("BILLING_CREDIT_NOTE")) {
            return "BILLING_CREDIT_NOTE";
        }
        if (action.startsWith("BILLING_ORDER") || action.startsWith("BILLING_PAYMENT")) {
            return "BILLING_PAYMENT";
        }
        return "BILLING";
    }

    private void notifyAdmins(UUID tenantId, String templateCode, String title, String body,
                              String actionUrl) {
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
                    """, tenantId, adminId, templateCode, title, body, tenantId, actionUrl);
        }
    }

    private PaymentResponse mapPayment(Map<String, Object> row) {
        if (row == null) {
            return null;
        }
        return new PaymentResponse(
                uuid(row.get("payment_id")), uuid(row.get("tenant_id")), uuid(row.get("order_id")),
                longValue(row.get("amount_paise")), longValue(row.get("tds_paise")),
                longValue(row.get("gross_paise")), longValue(row.get("refunded_paise")),
                str(row.get("currency")), str(row.get("payment_status")), str(row.get("gateway")),
                str(row.get("gateway_payment_id")), str(row.get("payment_reference")),
                dateOrNull(row.get("payment_date")), instant(row.get("paid_at")),
                str(row.get("notes")));
    }

    private PaymentResponse mapPaymentRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new PaymentResponse(
                rs.getObject("payment_id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getObject("order_id", UUID.class), rs.getLong("amount_paise"),
                rs.getLong("tds_paise"), rs.getLong("gross_paise"), rs.getLong("refunded_paise"),
                rs.getString("currency"), rs.getString("payment_status"), rs.getString("gateway"),
                rs.getString("gateway_payment_id"), rs.getString("payment_reference"),
                rs.getDate("payment_date") == null ? null : rs.getDate("payment_date").toLocalDate(),
                rs.getTimestamp("paid_at").toInstant(), rs.getString("notes"));
    }

    private InvoiceResponse mapInvoice(Map<String, Object> row) {
        if (row == null) {
            return null;
        }
        UUID invoiceId = uuid(row.get("invoice_id"));
        Map<String, Object> pdf = queryOne(
                "SELECT sha256 FROM polar_billing.billing_invoice_pdfs WHERE invoice_id = ?", invoiceId);
        return new InvoiceResponse(
                invoiceId, uuid(row.get("tenant_id")), uuid(row.get("order_id")),
                uuid(row.get("payment_id")), str(row.get("invoice_number")),
                str(row.get("financial_year")), str(row.get("document_title")),
                date(row.get("invoice_date")), str(row.get("supplier_legal_name")),
                str(row.get("supplier_address")), str(row.get("supplier_state")),
                str(row.get("supplier_gstin")), str(row.get("supplier_cin")),
                str(row.get("supplier_state_code")), str(row.get("recipient_legal_name")),
                str(row.get("recipient_address")), str(row.get("recipient_state")),
                str(row.get("recipient_state_code")), str(row.get("recipient_gstin")),
                str(row.get("recipient_billing_email")), str(row.get("place_of_supply_state")),
                str(row.get("place_of_supply_state_code")), str(row.get("sac_code")),
                str(row.get("plan_code")), str(row.get("plan_name")),
                str(row.get("billing_cycle")), date(row.get("period_start")),
                date(row.get("period_end")), longValue(row.get("base_amount_paise")),
                longValue(row.get("proration_credit_paise")), longValue(row.get("taxable_paise")),
                (int) longValue(row.get("tax_rate_bp")), longValue(row.get("cgst_paise")),
                longValue(row.get("sgst_paise")), longValue(row.get("igst_paise")),
                longValue(row.get("total_paise")), str(row.get("currency")),
                Boolean.TRUE.equals(row.get("tax_applied")), str(row.get("authorised_signatory")),
                instant(row.get("created_at")), Boolean.TRUE.equals(row.get("test_mode")),
                str(row.get("book_mode")), pdf == null ? null : str(pdf.get("sha256")));
    }

    private InvoiceResponse mapInvoiceRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        UUID invoiceId = rs.getObject("invoice_id", UUID.class);
        return new InvoiceResponse(
                invoiceId, rs.getObject("tenant_id", UUID.class),
                rs.getObject("order_id", UUID.class), rs.getObject("payment_id", UUID.class),
                rs.getString("invoice_number"), rs.getString("financial_year"),
                rs.getString("document_title"), rs.getDate("invoice_date").toLocalDate(),
                rs.getString("supplier_legal_name"), rs.getString("supplier_address"),
                rs.getString("supplier_state"), rs.getString("supplier_gstin"),
                rs.getString("supplier_cin"), rs.getString("supplier_state_code"),
                rs.getString("recipient_legal_name"), rs.getString("recipient_address"),
                rs.getString("recipient_state"), rs.getString("recipient_state_code"),
                rs.getString("recipient_gstin"), rs.getString("recipient_billing_email"),
                rs.getString("place_of_supply_state"), rs.getString("place_of_supply_state_code"),
                rs.getString("sac_code"), rs.getString("plan_code"), rs.getString("plan_name"),
                rs.getString("billing_cycle"), rs.getDate("period_start").toLocalDate(),
                rs.getDate("period_end").toLocalDate(), rs.getLong("base_amount_paise"),
                rs.getLong("proration_credit_paise"), rs.getLong("taxable_paise"),
                rs.getInt("tax_rate_bp"), rs.getLong("cgst_paise"), rs.getLong("sgst_paise"),
                rs.getLong("igst_paise"), rs.getLong("total_paise"), rs.getString("currency"),
                rs.getBoolean("tax_applied"), rs.getString("authorised_signatory"),
                rs.getTimestamp("created_at").toInstant(), rs.getBoolean("test_mode"),
                rs.getString("book_mode"),
                queryOne("SELECT sha256 FROM polar_billing.billing_invoice_pdfs WHERE invoice_id = ?",
                        invoiceId) == null ? null
                        : str(queryOne("SELECT sha256 FROM polar_billing.billing_invoice_pdfs WHERE invoice_id = ?",
                        invoiceId).get("sha256")));
    }

    private CreditNoteResponse mapCreditNote(Map<String, Object> row) {
        if (row == null) {
            return null;
        }
        return new CreditNoteResponse(
                uuid(row.get("credit_note_id")), uuid(row.get("tenant_id")),
                uuid(row.get("invoice_id")), uuid(row.get("payment_id")),
                str(row.get("credit_note_number")), str(row.get("financial_year")),
                date(row.get("credit_note_date")), str(row.get("document_title")),
                str(row.get("reason")),
                longValue(row.get("amount_paise")), longValue(row.get("taxable_reversal_paise")),
                longValue(row.get("cgst_paise")), longValue(row.get("sgst_paise")),
                longValue(row.get("igst_paise")), longValue(row.get("total_paise")),
                str(row.get("currency")), instant(row.get("created_at")),
                Boolean.TRUE.equals(row.get("test_mode")), str(row.get("book_mode")),
                str(row.get("gateway_refund_id")), str(row.get("gateway_status")));
    }

    private CreditNoteResponse mapCreditNoteRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new CreditNoteResponse(
                rs.getObject("credit_note_id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getObject("invoice_id", UUID.class), rs.getObject("payment_id", UUID.class),
                rs.getString("credit_note_number"), rs.getString("financial_year"),
                rs.getDate("credit_note_date").toLocalDate(), rs.getString("document_title"),
                rs.getString("reason"),
                rs.getLong("amount_paise"), rs.getLong("taxable_reversal_paise"),
                rs.getLong("cgst_paise"), rs.getLong("sgst_paise"), rs.getLong("igst_paise"),
                rs.getLong("total_paise"), rs.getString("currency"),
                rs.getTimestamp("created_at").toInstant(), rs.getBoolean("test_mode"),
                rs.getString("book_mode"), rs.getString("gateway_refund_id"),
                rs.getString("gateway_status"));
    }

    public static String hmacHex(String data, String secret) {
        return hmacHex(data.getBytes(StandardCharsets.UTF_8), secret);
    }

    public static String hmacHex(byte[] data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data));
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to compute HMAC", ex);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to hash payload", ex);
        }
    }

    private static String csvCell(String value) {
        if (value == null) {
            return "";
        }
        String safe = value;
        if (!safe.isEmpty() && "=+-@".indexOf(safe.charAt(0)) >= 0) {
            safe = "'" + safe;
        }
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\n")) {
            safe = "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }

    private static String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
    }

    private static String normalizeCycle(String cycle) {
        String value = cycle == null || cycle.isBlank()
                ? "MONTHLY" : cycle.trim().toUpperCase(Locale.ROOT);
        if (!"MONTHLY".equals(value) && !"ANNUAL".equals(value)) {
            throw bad("Billing cycle must be MONTHLY or ANNUAL");
        }
        return value;
    }

    private static BusinessException bad(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }

    private static UUID uuid(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof UUID uuid) {
            return uuid;
        }
        return UUID.fromString(value.toString());
    }

    private static String str(Object value) {
        return value == null ? null : value.toString();
    }

    private static String textOrNull(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String value = node.asString(null);
        return value == null || value.isBlank() ? null : value;
    }

    private static long longValue(Object value) {
        return value == null ? 0L : ((Number) value).longValue();
    }

    private static LocalDate date(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDate local) {
            return local;
        }
        if (value instanceof java.sql.Date sqlDate) {
            return sqlDate.toLocalDate();
        }
        return LocalDate.parse(value.toString());
    }

    private static LocalDate dateOrNull(Object value) {
        return value == null ? null : date(value);
    }

    private static Instant instant(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value instanceof Timestamp ts) {
            return ts.toInstant();
        }
        return Instant.parse(value.toString());
    }

    private record Quote(
            UUID planId,
            String planCode,
            String planName,
            String billingCycle,
            String orderKind,
            boolean downgradeScheduled,
            LocalDate effectiveDate,
            LocalDate periodStart,
            LocalDate periodEnd,
            long baseAmountPaise,
            long prorationCreditPaise,
            long taxablePaise,
            int taxRateBp,
            long cgstPaise,
            long sgstPaise,
            long igstPaise,
            long totalPaise,
            boolean taxApplied,
            boolean interState,
            String documentTitle,
            String currency,
            String recipientState,
            BillingSettings settings,
            SysSubscriptionPlan plan,
            long listPricePaise) {
    }
}
