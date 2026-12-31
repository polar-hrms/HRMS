package com.polar.hrms.billing;

import com.polar.hrms.billing.BillingDtos.BillingConfigResponse;
import com.polar.hrms.platform.service.PlatformSettingsService;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Map;

/**
 * Reads the billing settings from the allow-listed platform settings and
 * decides whether live payments are enabled. Live payments stay disabled
 * until the owner confirms all billing settings.
 */
@Service
public class BillingSettingsService {

    private final PlatformSettingsService platformSettings;
    private final BillingProperties properties;
    private final boolean prodProfile;

    public BillingSettingsService(
            PlatformSettingsService platformSettings,
            BillingProperties properties,
            Environment environment) {
        this.platformSettings = platformSettings;
        this.properties = properties;
        this.prodProfile = Arrays.asList(environment.getActiveProfiles()).contains("prod");
    }

    public static final String MODE_DEMO = "DEMO";
    public static final String MODE_LIVE = "LIVE";
    public static final String DEMO_LEGAL_NAME = "POLAR Demo (Unregistered Concept)";
    public static final String DEMO_ADDRESS = "Demo Address, Hyderabad, Telangana 500001";
    public static final String DEMO_SAC = "998314";

    public BillingSettings load() {
        Map<String, Object> values = platformSettings.getSettings().values();
        BigDecimal gstRate = decimal(values.get("billing.gst_rate_percent"), new BigDecimal("18"));
        String sac = text(values.get("billing.sac_code"));
        String legalName = text(values.get("billing.supplier_legal_name"));
        String address = text(values.get("billing.supplier_address"));
        String state = text(values.get("billing.supplier_state"));
        String gstin = text(values.get("billing.supplier_gstin")).toUpperCase();
        String prefix = text(values.get("billing.invoice_prefix"));
        String creditPrefix = text(values.get("billing.credit_note_prefix"));
        String cin = text(values.get("billing.supplier_cin"));
        String mode = text(values.get("billing.mode")).toUpperCase();
        if (!MODE_LIVE.equals(mode)) {
            mode = MODE_DEMO;
        }
        boolean ownerLiveSwitch = Boolean.TRUE.equals(values.get("billing.live_enabled"));
        boolean confirmed = Boolean.TRUE.equals(values.get("billing.settings_confirmed"));
        int windowMonths = intValue(values.get("billing.credit_note_window_months"), 12);
        int noticeDays = intValue(values.get("billing.price_notice_days"), 30);
        boolean supplierComplete = !legalName.isBlank() && !address.isBlank()
                && !state.isBlank() && !sac.isBlank();
        boolean gstinOk = !gstin.isBlank()
                && (Pricing.isDummySupplierGstin(gstin) || Pricing.gstinChecksumValid(gstin));
        boolean dummyAbsent = !DEMO_LEGAL_NAME.equalsIgnoreCase(legalName)
                && !DEMO_ADDRESS.equalsIgnoreCase(address)
                && !Pricing.isDummySupplierGstin(gstin)
                && !Pricing.DUMMY_SUPPLIER_CIN.equalsIgnoreCase(cin)
                && !DEMO_SAC.equals(sac);
        boolean liveReady = MODE_LIVE.equals(mode) && ownerLiveSwitch && confirmed
                && supplierComplete && gstinOk && dummyAbsent && properties.isLiveEnabled()
                && properties.liveConfigured() && prodProfile;
        // DEMO mode never uses live keys. Test keys or simulation are the only
        // online options and are refused in prod.
        boolean testMode = !MODE_LIVE.equals(mode) && properties.testModeConfigured() && !prodProfile;
        String gatewayMode;
        if (liveReady) {
            gatewayMode = "RAZORPAY";
        } else if (testMode) {
            gatewayMode = "RAZORPAY";
        } else if (!MODE_LIVE.equals(mode) && properties.isSimulationEnabled() && !prodProfile) {
            gatewayMode = "SIMULATED";
        } else {
            gatewayMode = "NONE";
        }
        boolean taxEnabled = !gstin.isBlank();
        boolean autopaySetting = Boolean.TRUE.equals(values.get("billing.autopay_enabled"));
        // Auto-pay is TEST-key only in this release. Live keys, live mode or
        // simulation never enable it.
        boolean autopayEnabled = autopaySetting && properties.isAutopayEnabled()
                && !liveReady && !MODE_LIVE.equals(mode) && properties.testModeConfigured()
                && !properties.liveConfigured();
        return new BillingSettings(confirmed, liveReady, supplierComplete, gstRate, sac,
                legalName, address, state, gstin, prefix.isBlank() ? "INV" : prefix,
                taxEnabled, gatewayMode, testMode, mode, ownerLiveSwitch, creditPrefix.isBlank() ? "CRN" : creditPrefix,
                cin, windowMonths, noticeDays, liveReady && properties.liveConfigured(), liveReady,
                autopayEnabled);
    }

    public BillingConfigResponse config() {
        BillingSettings s = load();
        return new BillingConfigResponse(
                s.livePaymentsEnabled(),
                properties.razorpayConfigured(),
                properties.webhookConfigured(),
                s.gatewayMode(),
                properties.isSimulationEnabled(),
                s.testMode(),
                s.taxEnabled(),
                s.gstRatePercent(),
                s.sacCode(),
                s.supplierLegalName(),
                s.supplierAddress(),
                s.supplierState(),
                s.supplierGstin(),
                s.invoicePrefix(),
                s.settingsConfirmed(),
                s.mode(),
                s.supplierCin(),
                s.creditNotePrefix(),
                s.ownerLiveSwitch(),
                s.autopayEnabled());
    }

    private static int intValue(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return value == null ? fallback : Integer.parseInt(value.toString().trim());
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private static String text(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    private static BigDecimal decimal(Object value, BigDecimal fallback) {
        if (value instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        try {
            return value == null ? fallback : new BigDecimal(value.toString().trim());
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    public record BillingSettings(
            boolean settingsConfirmed,
            boolean livePaymentsEnabled,
            boolean supplierComplete,
            BigDecimal gstRatePercent,
            String sacCode,
            String supplierLegalName,
            String supplierAddress,
            String supplierState,
            String supplierGstin,
            String invoicePrefix,
            boolean taxEnabled,
            String gatewayMode,
            boolean testMode,
            String mode,
            boolean ownerLiveSwitch,
            String creditNotePrefix,
            String supplierCin,
            int creditNoteWindowMonths,
            int priceNoticeDays,
            boolean liveKeysActive,
            boolean liveReady,
            boolean autopayEnabled) {

        public boolean supplierHasGstin() {
            return !supplierGstin.isBlank();
        }

        public boolean isDemo() {
            return MODE_DEMO.equals(mode);
        }
    }
}
