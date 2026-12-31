package com.polar.hrms.billing;

import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Default e-invoicing provider: disabled. The billing flow keeps working and
 * documents stay marked as required; no IRN is generated.
 */
@Component
public class DisabledEInvoiceProvider implements EInvoiceProvider {

    @Override
    public boolean enabled() {
        return false;
    }

    @Override
    public Map<String, Object> status() {
        return Map.of(
                "enabled", false,
                "provider", "DISABLED",
                "reason", "E-invoicing is not implemented in this release");
    }

    @Override
    public EInvoiceResult generate(EInvoiceRequest request) {
        throw new UnsupportedOperationException(
                "E-invoicing is disabled; replace DisabledEInvoiceProvider with a GSP/IRP provider");
    }
}
