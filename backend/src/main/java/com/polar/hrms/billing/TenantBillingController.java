package com.polar.hrms.billing;

import com.polar.hrms.billing.BillingDtos.AutopayCancelRequest;
import com.polar.hrms.billing.BillingDtos.AutopayEnableRequest;
import com.polar.hrms.billing.BillingDtos.AutopayEnableResponse;
import com.polar.hrms.billing.BillingDtos.AutopayStatusResponse;
import com.polar.hrms.billing.BillingDtos.BillingConfigResponse;
import com.polar.hrms.billing.BillingDtos.BillingProfileRequest;
import com.polar.hrms.billing.BillingDtos.BillingProfileResponse;
import com.polar.hrms.billing.BillingDtos.CancelRequest;
import com.polar.hrms.billing.BillingDtos.CreateOrderRequest;
import com.polar.hrms.billing.BillingDtos.CreditNoteResponse;
import com.polar.hrms.billing.BillingDtos.InvoiceResponse;
import com.polar.hrms.billing.BillingDtos.OrderResponse;
import com.polar.hrms.billing.BillingDtos.PaymentResponse;
import com.polar.hrms.billing.BillingDtos.PaymentResultResponse;
import com.polar.hrms.billing.BillingDtos.QuoteRequest;
import com.polar.hrms.billing.BillingDtos.QuoteResponse;
import com.polar.hrms.billing.BillingDtos.VerifyPaymentRequest;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.TenantSubscriptionResponse;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tenant billing: plan/renewal quote, Razorpay order creation, server-side
 * payment verification, billing profile, payment history and invoices. The
 * tenant always comes from the JWT principal. A locked tenant can still reach
 * this controller and pay because the enforcement filter allows it.
 */
@RestController
@RequestMapping("/api/v1/tenant/billing")
public class TenantBillingController {

    private final BillingService billingService;
    private final AuditActor auditActor;
    private final BillingLedgerService ledgerService;
    private final BillingAutopayService autopayService;

    public TenantBillingController(BillingService billingService, AuditActor auditActor,
                                   BillingLedgerService ledgerService,
                                   BillingAutopayService autopayService) {
        this.billingService = billingService;
        this.auditActor = auditActor;
        this.ledgerService = ledgerService;
        this.autopayService = autopayService;
    }

    @GetMapping("/config")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public BillingConfigResponse config() {
        return billingService.getConfig();
    }

    @GetMapping("/profile")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public BillingProfileResponse getProfile(@AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.getProfile(auditActor.requireTenantId(principal));
    }

    @PutMapping("/profile")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public BillingProfileResponse updateProfile(
            @Valid @RequestBody BillingProfileRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.updateProfile(
                auditActor.requireTenantId(principal), request, principal.userId());
    }

    @PostMapping("/quote")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public QuoteResponse quote(
            @Valid @RequestBody QuoteRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.quote(auditActor.requireTenantId(principal), request);
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public OrderResponse createOrder(
            @Valid @RequestBody CreateOrderRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.createOrder(
                auditActor.requireTenantId(principal), request, principal.userId());
    }

    @PostMapping("/orders/{orderId}/verify")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public PaymentResultResponse verifyPayment(
            @PathVariable UUID orderId,
            @Valid @RequestBody VerifyPaymentRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.verifyPayment(
                auditActor.requireTenantId(principal), orderId, request, principal.userId());
    }

    @PostMapping("/orders/{orderId}/simulate")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public PaymentResultResponse simulatePayment(
            @PathVariable UUID orderId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.simulatePayment(
                auditActor.requireTenantId(principal), orderId, principal.userId());
    }

    @GetMapping("/payments")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public List<PaymentResponse> payments(@AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.listTenantPayments(auditActor.requireTenantId(principal));
    }

    @GetMapping("/invoices")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public List<InvoiceResponse> invoices(@AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.listTenantInvoices(auditActor.requireTenantId(principal));
    }

    @GetMapping("/credit-notes")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public List<CreditNoteResponse> creditNotes(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.listTenantCreditNotes(auditActor.requireTenantId(principal));
    }

    @GetMapping("/ledger")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public java.util.Map<String, Object> ledger(
            @org.springframework.web.bind.annotation.RequestParam(required = false) String bookMode,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ledgerService.tenantLedger(auditActor.requireTenantId(principal), bookMode);
    }

    @GetMapping("/ledger/export")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public ResponseEntity<String> ledgerExport(
            @org.springframework.web.bind.annotation.RequestParam(required = false) String bookMode,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String csv = ledgerService.exportCsv(bookMode, tenantId);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("ledger.csv").build().toString())
                .body(csv);
    }

    @GetMapping("/invoices/{invoiceId}")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public InvoiceResponse invoice(
            @PathVariable UUID invoiceId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.getTenantInvoice(auditActor.requireTenantId(principal), invoiceId);
    }

    @GetMapping("/invoices/{invoiceId}/pdf")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public ResponseEntity<byte[]> invoicePdf(
            @PathVariable UUID invoiceId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        InvoiceResponse invoice = billingService.getTenantInvoice(tenantId, invoiceId);
        byte[] pdf = billingService.getTenantInvoicePdf(tenantId, invoiceId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("invoice-" + invoice.invoiceNumber() + ".pdf",
                                StandardCharsets.UTF_8)
                        .build().toString())
                .body(pdf);
    }

    @PostMapping("/cancel")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public TenantSubscriptionResponse cancel(
            @Valid @RequestBody CancelRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.cancelSubscription(
                auditActor.requireTenantId(principal), request.reason(), principal.userId());
    }

    @GetMapping("/payment-attempts")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public List<Map<String, Object>> paymentAttempts(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.listPaymentAttempts(auditActor.requireTenantId(principal));
    }

    @GetMapping("/autopay")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public AutopayStatusResponse autopay(@AuthenticationPrincipal AuthenticatedUser principal) {
        return autopayService.status(auditActor.requireTenantId(principal));
    }

    @PostMapping("/autopay/enable")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public AutopayEnableResponse enableAutopay(
            @Valid @RequestBody AutopayEnableRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return autopayService.enable(auditActor.requireTenantId(principal), request,
                principal.userId());
    }

    @PostMapping("/autopay/cancel")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public Map<String, Object> cancelAutopay(
            @Valid @RequestBody AutopayCancelRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return autopayService.cancel(auditActor.requireTenantId(principal), request,
                principal.userId());
    }

    @PostMapping("/invoices/{invoiceId}/email")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public Map<String, Object> emailInvoice(
            @PathVariable UUID invoiceId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return billingService.emailTenantInvoice(
                auditActor.requireTenantId(principal), invoiceId, principal.userId());
    }
}
