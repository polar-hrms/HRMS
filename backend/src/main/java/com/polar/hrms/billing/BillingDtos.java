package com.polar.hrms.billing;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Part A billing request and response shapes. All money is integer paise. */
public final class BillingDtos {

    private BillingDtos() {
    }

    public record BillingConfigResponse(
            boolean livePaymentsEnabled,
            boolean razorpayConfigured,
            boolean webhookConfigured,
            String gatewayMode,
            boolean simulationEnabled,
            boolean testMode,
            boolean taxEnabled,
            java.math.BigDecimal gstRatePercent,
            String sacCode,
            String supplierLegalName,
            String supplierAddress,
            String supplierState,
            String supplierGstin,
            String invoicePrefix,
            boolean settingsConfirmed,
            String mode,
            String supplierCin,
            String creditNotePrefix,
            boolean liveEnabledSwitch,
            boolean autopayEnabled) {
    }

    public record BillingProfileRequest(
            @NotBlank @Size(max = 200) String legalName,
            @NotBlank @Size(max = 500) String address,
            @NotBlank @Size(max = 100) String state,
            @Size(max = 15) String gstin,
            @Size(max = 200) String billingEmail) {
    }

    public record BillingProfileResponse(
            UUID billingProfileId,
            UUID tenantId,
            String legalName,
            String address,
            String state,
            String stateCode,
            String gstin,
            String billingEmail,
            Instant updatedAt) {
    }

    public record QuoteRequest(
            @NotBlank @Size(max = 40) String planCode,
            @Size(max = 10) String billingCycle) {
    }

    public record QuoteResponse(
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
            boolean livePaymentsEnabled,
            boolean razorpayConfigured,
            String gatewayMode,
            boolean testMode) {
    }

    public record CreateOrderRequest(
            @NotBlank @Size(max = 40) String planCode,
            @Size(max = 10) String billingCycle,
            Long amountPaise,
            @Size(max = 120) String idempotencyKey) {
    }

    public record OrderResponse(
            UUID orderId,
            UUID tenantId,
            String planCode,
            String planName,
            String billingCycle,
            String orderKind,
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
            String currency,
            String orderStatus,
            String gateway,
            String gatewayOrderId,
            String razorpayKeyId,
            boolean downgradeScheduled,
            LocalDate effectiveDate,
            Instant createdAt,
            boolean testMode) {
    }

    public record VerifyPaymentRequest(
            @NotBlank @Size(max = 120) String razorpayPaymentId,
            @NotBlank @Size(max = 512) String razorpaySignature,
            @Size(max = 120) String razorpayOrderId) {
    }

    public record PaymentResponse(
            UUID paymentId,
            UUID tenantId,
            UUID orderId,
            long amountPaise,
            long tdsPaise,
            long grossPaise,
            long refundedPaise,
            String currency,
            String paymentStatus,
            String gateway,
            String gatewayPaymentId,
            String paymentReference,
            LocalDate paymentDate,
            Instant paidAt,
            String notes) {
    }

    public record InvoiceResponse(
            UUID invoiceId,
            UUID tenantId,
            UUID orderId,
            UUID paymentId,
            String invoiceNumber,
            String financialYear,
            String documentTitle,
            LocalDate invoiceDate,
            String supplierLegalName,
            String supplierAddress,
            String supplierState,
            String supplierGstin,
            String supplierCin,
            String supplierStateCode,
            String recipientLegalName,
            String recipientAddress,
            String recipientState,
            String recipientStateCode,
            String recipientGstin,
            String recipientBillingEmail,
            String placeOfSupplyState,
            String placeOfSupplyStateCode,
            String sacCode,
            String planCode,
            String planName,
            String billingCycle,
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
            String currency,
            boolean taxApplied,
            String authorisedSignatory,
            Instant createdAt,
            boolean testMode,
            String bookMode,
            String pdfSha256) {
    }

    public record CreditNoteResponse(
            UUID creditNoteId,
            UUID tenantId,
            UUID invoiceId,
            UUID paymentId,
            String creditNoteNumber,
            String financialYear,
            LocalDate creditNoteDate,
            String documentTitle,
            String reason,
            long amountPaise,
            long taxableReversalPaise,
            long cgstPaise,
            long sgstPaise,
            long igstPaise,
            long totalPaise,
            String currency,
            Instant createdAt,
            boolean testMode,
            String bookMode,
            String gatewayRefundId,
            String gatewayStatus) {
    }

    public record PaymentResultResponse(
            PaymentResponse payment,
            InvoiceResponse invoice,
            boolean activated,
            String subscriptionStatus,
            String planCode) {
    }

    public record OfflinePaymentRequest(
            @NotNull UUID tenantId,
            @NotBlank @Size(max = 40) String planCode,
            @Size(max = 10) String billingCycle,
            @NotBlank @Size(max = 120) String reference,
            @NotNull LocalDate paidOn,
            Long amountPaise,
            Long tdsPaise,
            @Size(max = 500) String notes) {
    }

    public record RefundRequest(
            @NotNull UUID paymentId,
            @NotNull Long amountPaise,
            @NotBlank @Size(max = 500) String reason,
            @Size(max = 120) String idempotencyKey) {
    }

    public record CancelRequest(
            @NotBlank @Size(max = 500) String reason) {
    }

    public record LedgerReportResponse(
            Map<String, Object> trialBalance,
            Map<String, Object> deferredRevenue,
            List<Map<String, Object>> arAgeing,
            Map<String, Object> mrrMovement,
            Map<String, Object> cashPosition) {
    }

    public record RefundResponse(
            PaymentResponse payment,
            CreditNoteResponse creditNote,
            boolean activated) {
    }

    public record OverdueTenantResponse(
            UUID tenantId,
            String tenantName,
            String tenantSlug,
            String planCode,
            String status,
            LocalDate periodEnd,
            long daysOverdue,
            boolean locked) {
    }

    public record ReconcileRequest(
            UUID orderId) {
    }

    public record ReconcileResponse(
            boolean razorpayConfigured,
            int checked,
            int activated,
            int failed,
            String message) {
    }

    public record WebhookResult(String status, String eventType, UUID orderId) {
    }

    public record AutopayEnableRequest(
            @NotBlank @Size(max = 10) String method,
            @NotNull Boolean consent) {
    }

    public record AutopayCancelRequest(
            @Size(max = 300) String reason) {
    }

    public record AutopayStatusResponse(
            boolean enabled,
            boolean featureFlag,
            boolean testModeOnly,
            String message,
            java.util.Map<String, Object> mandate,
            java.util.Map<String, Object> nextDebit,
            java.util.List<java.util.Map<String, Object>> debits,
            String consentText,
            String cancelInstructions,
            long monthlyThresholdPaise,
            String frequency) {
    }

    public record AutopayEnableResponse(
            UUID mandateId,
            String mandateStatus,
            String method,
            long maxAmountPaise,
            String frequency,
            String razorpayKeyId,
            String gatewayCustomerId,
            String gatewayOrderId,
            String consentText,
            String cancelInstructions) {
    }
}
