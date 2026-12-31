package com.polar.hrms.billing;

import java.util.Map;

/**
 * Extension point for GST e-invoicing (IRN/QR generation). E-invoicing is not
 * implemented in this release; the default provider is disabled. A future
 * provider (GSP/IRP integration) can replace the bean without changing the
 * billing service.
 */
public interface EInvoiceProvider {

    boolean enabled();

    /** Returns provider status for the platform console. */
    Map<String, Object> status();

    /**
     * Generates an IRN for an issued invoice. Must throw when disabled.
     */
    EInvoiceResult generate(EInvoiceRequest request);

    record EInvoiceRequest(
            String invoiceNumber,
            String invoiceDate,
            String supplierGstin,
            String recipientGstin,
            long totalPaise,
            String documentTitle) {
    }

    record EInvoiceResult(String irn, String ackNumber, String ackDate, String qrCode, String status) {
    }
}
