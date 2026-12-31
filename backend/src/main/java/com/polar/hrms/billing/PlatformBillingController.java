package com.polar.hrms.billing;

import com.polar.hrms.billing.BillingDtos.CancelRequest;
import com.polar.hrms.billing.BillingDtos.CreditNoteResponse;
import com.polar.hrms.billing.BillingDtos.InvoiceResponse;
import com.polar.hrms.billing.BillingDtos.OfflinePaymentRequest;
import com.polar.hrms.billing.BillingDtos.OverdueTenantResponse;
import com.polar.hrms.billing.BillingDtos.PaymentResponse;
import com.polar.hrms.billing.BillingDtos.PaymentResultResponse;
import com.polar.hrms.billing.BillingDtos.ReconcileRequest;
import com.polar.hrms.billing.BillingDtos.ReconcileResponse;
import com.polar.hrms.billing.BillingDtos.RefundRequest;
import com.polar.hrms.billing.BillingDtos.RefundResponse;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.TenantSubscriptionResponse;
import com.polar.hrms.platform.service.PlatformSubscriptionService;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.PlatformRoles;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Platform billing console: payments, offline bank transfer entry, invoices,
 * credit notes, refunds, overdue tenants, GST register export and MRR.
 */
@RestController
@RequestMapping("/api/v1/platform/billing")
@PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
public class PlatformBillingController {

    private final BillingService billingService;
    private final PlatformSubscriptionService subscriptionService;
    private final BillingLedgerService ledgerService;
    private final BillingEventService eventService;
    private final BillingAutopayService autopayService;

    public PlatformBillingController(
            BillingService billingService,
            PlatformSubscriptionService subscriptionService,
            BillingLedgerService ledgerService,
            BillingEventService eventService,
            BillingAutopayService autopayService) {
        this.billingService = billingService;
        this.subscriptionService = subscriptionService;
        this.ledgerService = ledgerService;
        this.eventService = eventService;
        this.autopayService = autopayService;
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        return subscriptionService.billingSummary();
    }

    @GetMapping("/payments")
    public List<PaymentResponse> payments(@RequestParam(required = false) UUID tenantId) {
        return billingService.listPayments(tenantId);
    }

    @GetMapping("/invoices")
    public List<InvoiceResponse> invoices(@RequestParam(required = false) UUID tenantId) {
        return billingService.listInvoices(tenantId);
    }

    @GetMapping("/credit-notes")
    public List<CreditNoteResponse> creditNotes(@RequestParam(required = false) UUID tenantId) {
        return billingService.listCreditNotes(tenantId);
    }

    @GetMapping("/overdue")
    public List<OverdueTenantResponse> overdue() {
        return billingService.listOverdueTenants();
    }

    @GetMapping("/payment-attempts")
    public List<Map<String, Object>> paymentAttempts(
            @RequestParam(required = false) UUID tenantId) {
        return billingService.listPaymentAttemptsForPlatform(tenantId);
    }

    @PostMapping("/tenants/{tenantId}/cancel")
    public TenantSubscriptionResponse cancelSubscription(
            @org.springframework.web.bind.annotation.PathVariable UUID tenantId,
            @Valid @RequestBody CancelRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.cancelSubscription(tenantId, request.reason(), principal.userId());
    }

    @PostMapping("/offline-payments")
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResultResponse recordOffline(
            @Valid @RequestBody OfflinePaymentRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.recordOfflinePayment(request, principal.userId());
    }

    @PostMapping("/refunds")
    public RefundResponse refund(
            @Valid @RequestBody RefundRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.refund(request, principal.userId());
    }

    @GetMapping("/mandates")
    public List<Map<String, Object>> mandates(@RequestParam(required = false) UUID tenantId) {
        return autopayService.listMandates(tenantId);
    }

    @GetMapping("/autopay-debits")
    public List<Map<String, Object>> autopayDebits(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID tenantId) {
        return autopayService.listDebits(status, tenantId);
    }

    @PostMapping("/autopay-debits/{debitId}/refund-late")
    public Map<String, Object> refundLateAutopayDebit(
            @org.springframework.web.bind.annotation.PathVariable UUID debitId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        Map<String, Object> debit = autopayService.requireLateSuccessDebit(debitId);
        Object paymentObject = debit.get("local_payment_id");
        if (paymentObject == null) {
            throw new com.polar.hrms.exception.BusinessException(HttpStatus.CONFLICT,
                    "AUTOPAY_LATE_PAYMENT_MISSING",
                    "The late auto-pay payment record was not found");
        }
        UUID paymentId = UUID.fromString(paymentObject.toString());
        long amount = ((Number) debit.get("paid_paise")).longValue();
        RefundResponse refund = billingService.refund(new RefundRequest(paymentId, amount,
                "Late auto-pay success after manual payment (owner reviewed)",
                "AUTOPAY-LATE-" + debitId), principal.userId());
        UUID tenantId = UUID.fromString(debit.get("tenant_id").toString());
        autopayService.markRefundedAfterReview(tenantId, debitId,
                refund.creditNote().creditNoteNumber(), principal.userId());
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("debitId", debitId.toString());
        result.put("payment", refund.payment());
        result.put("creditNote", refund.creditNote());
        return result;
    }

    @PostMapping("/reconcile")
    public ReconcileResponse reconcile(@RequestBody(required = false) ReconcileRequest request) {
        return billingService.reconcile(request);
    }

    @GetMapping("/ledger")
    public Map<String, Object> ledger(@RequestParam(required = false) String bookMode) {
        return ledgerService.ledgerReport(bookMode);
    }

    @GetMapping("/ledger/export")
    public ResponseEntity<String> ledgerExport(@RequestParam(required = false) String bookMode) {
        String csv = ledgerService.exportCsv(bookMode, null);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("ledger.csv").build().toString())
                .body(csv);
    }

    @PostMapping("/ledger/recognize")
    public Map<String, Object> recognizeRevenue(
            @RequestParam(required = false) String bookMode,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ledgerService.recognizeRevenue(bookMode, asOf, principal.userId());
    }

    @PostMapping("/ledger/period-close")
    public Map<String, Object> closePeriod(@RequestBody Map<String, Object> request,
                                           @AuthenticationPrincipal AuthenticatedUser principal) {
        LocalDate start = request.get("periodStart") == null ? null
                : LocalDate.parse(request.get("periodStart").toString());
        LocalDate end = request.get("periodEnd") == null ? null
                : LocalDate.parse(request.get("periodEnd").toString());
        return ledgerService.closePeriod(
                request.get("bookMode") == null ? null : request.get("bookMode").toString(),
                start, end, principal.userId());
    }

    @PostMapping("/ledger/backfill")
    public Map<String, Object> backfill() {
        return ledgerService.backfill();
    }

    @PostMapping("/settlements")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> importSettlement(@RequestBody Map<String, Object> request,
                                                @AuthenticationPrincipal AuthenticatedUser principal) {
        return ledgerService.importSettlement(request, principal.userId());
    }

    @PostMapping("/write-offs")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> writeOff(@RequestBody Map<String, Object> request,
                                        @AuthenticationPrincipal AuthenticatedUser principal) {
        UUID tenantId = UUID.fromString(request.get("tenantId").toString());
        UUID invoiceId = UUID.fromString(request.get("invoiceId").toString());
        long amount = request.get("amountPaise") instanceof Number n ? n.longValue()
                : Long.parseLong(request.get("amountPaise").toString());
        String reason = request.get("reason") == null ? null : request.get("reason").toString();
        return ledgerService.writeOff(tenantId, invoiceId, amount, reason, principal.userId());
    }

    @GetMapping("/events")
    public List<Map<String, Object>> events(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID tenantId) {
        return eventService.listEvents(status, tenantId);
    }

    @PostMapping("/events/{eventId}/replay")
    public Map<String, Object> replayEvent(@org.springframework.web.bind.annotation.PathVariable UUID eventId,
                                           @AuthenticationPrincipal AuthenticatedUser principal) {
        return eventService.replayEvent(eventId, principal.userId());
    }

    @PostMapping("/events/process")
    public Map<String, Object> processEvents(@RequestParam(required = false) UUID tenantId) {
        int processed = tenantId == null ? eventService.processAllDue()
                : eventService.processDueForTenant(tenantId);
        return Map.of("processed", processed);
    }

    @GetMapping("/alerts")
    public List<Map<String, Object>> alerts(
            @RequestParam(defaultValue = "false") boolean includeAcknowledged) {
        return eventService.listAlerts(includeAcknowledged);
    }

    @PostMapping("/alerts/{alertId}/ack")
    public Map<String, Object> acknowledgeAlert(
            @org.springframework.web.bind.annotation.PathVariable UUID alertId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return eventService.acknowledgeAlert(alertId, principal.userId());
    }

    @GetMapping("/gst-register")
    public ResponseEntity<String> gstRegister(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String bookMode) {
        String csv = billingService.exportGstRegister(from, to, bookMode);
        return csvResponse(csv, "gst-register.csv");
    }

    @GetMapping("/gstr-1")
    public ResponseEntity<String> gstr1(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String bookMode) {
        return csvResponse(billingService.exportGstr1(from, to, bookMode), "gstr-1-summary.csv");
    }

    @GetMapping("/gstr-3b")
    public ResponseEntity<String> gstr3b(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String bookMode) {
        return csvResponse(billingService.exportGstr3b(from, to, bookMode), "gstr-3b-summary.csv");
    }

    @GetMapping("/e-invoice/status")
    public Map<String, Object> eInvoiceStatus() {
        return billingService.eInvoiceStatus();
    }

    @PostMapping("/invoices/{invoiceId}/email")
    public Map<String, Object> emailInvoice(
            @org.springframework.web.bind.annotation.PathVariable UUID invoiceId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.emailInvoiceForPlatform(invoiceId, principal.userId());
    }

    private ResponseEntity<String> csvResponse(String csv, String filename) {
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .body(csv);
    }
}
