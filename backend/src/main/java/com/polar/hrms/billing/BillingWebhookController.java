package com.polar.hrms.billing;

import com.polar.hrms.billing.BillingDtos.WebhookResult;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Razorpay webhook receiver. The signature is checked over the raw body
 * before any JSON parsing (see {@link BillingService#handleWebhook}). The path
 * is public in SecurityConfig; the HMAC is the authentication.
 */
@RestController
@RequestMapping("/api/v1/billing/webhooks")
public class BillingWebhookController {

    private final BillingService billingService;

    public BillingWebhookController(BillingService billingService) {
        this.billingService = billingService;
    }

    @PostMapping("/razorpay")
    public ResponseEntity<WebhookResult> razorpay(
            @RequestBody byte[] rawBody,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
            @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventId) {
        return ResponseEntity.ok(billingService.handleWebhook(rawBody, signature, eventId));
    }
}
