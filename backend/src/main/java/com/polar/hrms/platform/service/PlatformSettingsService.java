package com.polar.hrms.platform.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.platform.dto.PlatformSettingsDtos.PlatformSettingsResponse;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * PADM-007: allow-listed platform settings backed by polar_sys.sys_app_settings.
 * Secrets stay environment-only and are reported only as configured/not configured.
 */
@Service
public class PlatformSettingsService {

    private static final Pattern COUNTRY = Pattern.compile("[A-Z]{2}");
    private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern PLAN = Pattern.compile("[A-Z0-9_]{2,40}");
    private static final List<String> KEYS = List.of(
            PlatformDefaultsService.KEY_COUNTRY,
            PlatformDefaultsService.KEY_TIMEZONE,
            PlatformDefaultsService.KEY_DATE_FORMAT,
            PlatformDefaultsService.KEY_CURRENCY,
            PlatformDefaultsService.KEY_WEEK_START,
            PlatformDefaultsService.KEY_FY_START_MONTH,
            PlatformDefaultsService.KEY_WORKING_DAYS,
            PlatformDefaultsService.KEY_DEFAULT_PLAN,
            PlatformDefaultsService.KEY_TRIAL_DAYS,
            "registration.open",
            "branding.platform_name",
            "branding.support_email",
            "support.sender_name",
            "maintenance.mode",
            "maintenance.banner",
            "compliance.breach_board_notification_hours",
            "compliance.breach_detailed_report_days",
            "compliance.log_retention_years",
            "compliance.clock_source",
            "security.ip_allowlist_enabled",
            "security.ip_allowlist",
            "billing.gst_rate_percent",
            "billing.sac_code",
            "billing.supplier_legal_name",
            "billing.supplier_address",
            "billing.supplier_state",
            "billing.supplier_gstin",
            "billing.invoice_prefix",
            "billing.settings_confirmed",
            "billing.mode",
            "billing.live_enabled",
            "billing.supplier_cin",
            "billing.credit_note_prefix",
            "billing.credit_note_window_months",
            "billing.price_notice_days",
            "billing.autopay_enabled");
    private static final Map<String, Object> DEFAULTS = defaultValues();
    private static final String LEGAL_NOTICE =
            "Compliance clocks are configuration defaults and are pending legal review. "
            + "Confirm CERT-In and DPDP duties with legal counsel before relying on them.";

    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;
    private final String smtpHost;
    private final String jwtSecret;

    public PlatformSettingsService(
            JdbcTemplate jdbcTemplate,
            AuditService auditService,
            @Value("${spring.mail.host:}") String smtpHost,
            @Value("${app.security.jwt.secret:}") String jwtSecret) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
        this.smtpHost = smtpHost;
        this.jwtSecret = jwtSecret;
    }

    private static Map<String, Object> defaultValues() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(PlatformDefaultsService.KEY_COUNTRY, "IN");
        values.put(PlatformDefaultsService.KEY_TIMEZONE, "Asia/Kolkata");
        values.put(PlatformDefaultsService.KEY_DATE_FORMAT, "DD-MM-YYYY");
        values.put(PlatformDefaultsService.KEY_CURRENCY, "INR");
        values.put(PlatformDefaultsService.KEY_WEEK_START, 1);
        values.put(PlatformDefaultsService.KEY_FY_START_MONTH, 4);
        values.put(PlatformDefaultsService.KEY_WORKING_DAYS, 5);
        values.put(PlatformDefaultsService.KEY_DEFAULT_PLAN, "FREE");
        values.put(PlatformDefaultsService.KEY_TRIAL_DAYS, 14);
        values.put("registration.open", true);
        values.put("branding.platform_name", "Polar HRMS");
        values.put("branding.support_email", "support@polar.local");
        values.put("support.sender_name", "Polar Support");
        values.put("maintenance.mode", false);
        values.put("maintenance.banner", "");
        values.put("compliance.breach_board_notification_hours", 0);
        values.put("compliance.breach_detailed_report_days", 3);
        values.put("compliance.log_retention_years", 1);
        values.put("compliance.clock_source", "OFFICIAL_SOURCES_VERIFIED_2026-12-28_PENDING_COUNSEL");
        values.put("security.ip_allowlist_enabled", false);
        values.put("security.ip_allowlist", "");
        values.put("billing.gst_rate_percent", 18);
        values.put("billing.sac_code", "");
        values.put("billing.supplier_legal_name", "");
        values.put("billing.supplier_address", "");
        values.put("billing.supplier_state", "");
        values.put("billing.supplier_gstin", "");
        values.put("billing.invoice_prefix", "INV");
        values.put("billing.settings_confirmed", false);
        values.put("billing.mode", "DEMO");
        values.put("billing.live_enabled", false);
        values.put("billing.supplier_cin", "U00000TG0000PTC000000");
        values.put("billing.credit_note_prefix", "CRN");
        values.put("billing.credit_note_window_months", 12);
        values.put("billing.price_notice_days", 30);
        values.put("billing.autopay_enabled", false);
        return values;
    }

    public PlatformSettingsResponse getSettings() {
        Map<String, Object> values = new LinkedHashMap<>(DEFAULTS);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT setting_key, setting_value::text AS v FROM polar_sys.sys_app_settings WHERE is_deleted = FALSE");
        for (Map<String, Object> row : rows) {
            String key = String.valueOf(row.get("setting_key"));
            if (KEYS.contains(key)) {
                values.put(key, parse(row.get("v")));
            }
        }
        Map<String, String> secrets = new LinkedHashMap<>();
        secrets.put("smtp", smtpHost == null || smtpHost.isBlank() ? "NOT_CONFIGURED" : "CONFIGURED");
        secrets.put("jwt", jwtSecret == null || jwtSecret.isBlank() ? "NOT_CONFIGURED" : "CONFIGURED");
        return new PlatformSettingsResponse(values, secrets, KEYS, LEGAL_NOTICE);
    }

    public PlatformSettingsResponse updateSettings(Map<String, Object> requested, AuthenticatedUser principal) {
        if (requested == null || requested.isEmpty()) {
            throw bad("At least one setting is required");
        }
        Map<String, Object> before = new LinkedHashMap<>();
        Map<String, Object> after = new LinkedHashMap<>();
        Map<String, Object> current = getSettings().values();
        for (Map.Entry<String, Object> entry : requested.entrySet()) {
            String key = entry.getKey();
            if (!KEYS.contains(key)) {
                throw bad("Unknown or read-only setting: " + key);
            }
            Object value = validate(key, entry.getValue());
            before.put(key, current.get(key));
            after.put(key, value);
        }
        UUID actorId = principal.userId();
        JsonMapper mapper = new JsonMapper();
        for (Map.Entry<String, Object> entry : after.entrySet()) {
            String json;
            try {
                json = mapper.writeValueAsString(entry.getValue());
            } catch (Exception ex) {
                throw bad("Invalid value for " + entry.getKey());
            }
            int updated = jdbcTemplate.update("""
                    UPDATE polar_sys.sys_app_settings
                       SET setting_value = CAST(? AS jsonb), updated_by = ?,
                           updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                     WHERE setting_key = ? AND is_deleted = FALSE
                    """, json, actorId, entry.getKey());
            if (updated == 0) {
                jdbcTemplate.update("""
                        INSERT INTO polar_sys.sys_app_settings
                            (setting_key, setting_value, description, created_by, updated_by)
                        VALUES (?, CAST(? AS jsonb), 'Platform settings', ?, ?)
                        """, entry.getKey(), json, actorId, actorId);
            }
        }
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("before", before);
        metadata.put("after", after);
        metadata.put("keys", new ArrayList<>(after.keySet()));
        auditService.recordPlatformEvent(actorId, "PLATFORM_SETTINGS_UPDATED",
                "PLATFORM_SETTING", null, metadata);
        return getSettings();
    }

    public boolean isRegistrationOpen() {
        Object value = getSettings().values().get("registration.open");
        return !(value instanceof Boolean b) || b;
    }

    private Object validate(String key, Object raw) {
        if (raw == null) {
            throw bad(key + " is required");
        }
        return switch (key) {
            case PlatformDefaultsService.KEY_COUNTRY -> {
                String v = raw.toString().trim().toUpperCase();
                if (!COUNTRY.matcher(v).matches()) throw bad("Country must be a 2-letter ISO code");
                yield v;
            }
            case PlatformDefaultsService.KEY_TIMEZONE -> {
                String v = raw.toString().trim();
                if (v.isEmpty() || v.length() > 60) throw bad("Timezone is invalid");
                yield v;
            }
            case PlatformDefaultsService.KEY_DATE_FORMAT -> {
                String v = raw.toString().trim().toUpperCase();
                if (!List.of("DD-MM-YYYY", "MM-DD-YYYY", "YYYY-MM-DD").contains(v)) {
                    throw bad("Date format must be DD-MM-YYYY, MM-DD-YYYY or YYYY-MM-DD");
                }
                yield v;
            }
            case PlatformDefaultsService.KEY_CURRENCY -> {
                String v = raw.toString().trim().toUpperCase();
                if (!CURRENCY.matcher(v).matches()) throw bad("Currency must be a 3-letter ISO code");
                yield v;
            }
            case PlatformDefaultsService.KEY_WEEK_START -> intRange(key, raw, 1, 7);
            case PlatformDefaultsService.KEY_FY_START_MONTH -> intRange(key, raw, 1, 12);
            case PlatformDefaultsService.KEY_WORKING_DAYS -> intRange(key, raw, 1, 7);
            case PlatformDefaultsService.KEY_TRIAL_DAYS -> intRange(key, raw, 0, 365);
            case PlatformDefaultsService.KEY_DEFAULT_PLAN -> {
                String v = raw.toString().trim().toUpperCase();
                if (!PLAN.matcher(v).matches()) throw bad("Default plan code is invalid");
                yield v;
            }
            case "registration.open", "maintenance.mode", "security.ip_allowlist_enabled",
                 "billing.live_enabled", "billing.settings_confirmed",
                 "billing.autopay_enabled" -> bool(key, raw);
            case "security.ip_allowlist" -> ipAllowlist(raw);
            case "branding.support_email" -> {
                String v = raw.toString().trim();
                if (v.length() > 200 || !EMAIL.matcher(v).matches()) throw bad("Support email is invalid");
                yield v;
            }
            case "branding.platform_name", "support.sender_name" -> text(key, raw, 2, 120);
            case "maintenance.banner" -> text(key, raw, 0, 500);
            case "compliance.breach_board_notification_hours" -> intRange(key, raw, 0, 168);
            case "compliance.breach_detailed_report_days" -> intRange(key, raw, 1, 90);
            case "compliance.log_retention_years" -> intRange(key, raw, 1, 20);
            case "compliance.clock_source" -> text(key, raw, 2, 80);
            case "billing.gst_rate_percent" -> gstRate(raw);
            case "billing.sac_code" -> sacCode(raw);
            case "billing.supplier_legal_name" -> text(key, raw, 0, 200);
            case "billing.supplier_address" -> text(key, raw, 0, 500);
            case "billing.supplier_state" -> supplierState(raw);
            case "billing.supplier_gstin" -> gstin(raw);
            case "billing.invoice_prefix" -> invoicePrefix(raw);
            case "billing.mode" -> {
                String v = raw.toString().trim().toUpperCase();
                if (!List.of("DEMO", "LIVE").contains(v)) {
                    throw bad("billing.mode must be DEMO or LIVE");
                }
                yield v;
            }
            case "billing.supplier_cin" -> cin(raw);
            case "billing.credit_note_prefix" -> invoicePrefix(raw);
            case "billing.credit_note_window_months" -> intRange(key, raw, 1, 120);
            case "billing.price_notice_days" -> intRange(key, raw, 0, 365);
            default -> throw bad("Unknown setting: " + key);
        };
    }

    private String ipAllowlist(Object raw) {
        String value = raw.toString().trim();
        if (value.length() > 2000) {
            throw bad("security.ip_allowlist must be at most 2000 characters");
        }
        if (value.isEmpty()) {
            return value;
        }
        for (String rawEntry : value.split(",")) {
            String entry = rawEntry.trim();
            if (entry.isEmpty()) continue;
            try {
                if (entry.contains("/")) {
                    String[] parts = entry.split("/", -1);
                    if (parts.length != 2) throw bad("security.ip_allowlist entry is invalid: " + entry);
                    java.net.InetAddress address = java.net.InetAddress.getByName(parts[0]);
                    int prefix = Integer.parseInt(parts[1]);
                    if (prefix < 0 || prefix > address.getAddress().length * 8) {
                        throw bad("security.ip_allowlist prefix is invalid: " + entry);
                    }
                } else {
                    java.net.InetAddress.getByName(entry);
                }
            } catch (BusinessException ex) {
                throw ex;
            } catch (Exception ex) {
                throw bad("security.ip_allowlist entry is invalid: " + entry);
            }
        }
        return value;
    }

    private java.math.BigDecimal gstRate(Object raw) {
        try {
            java.math.BigDecimal value = new java.math.BigDecimal(raw.toString().trim());
            if (value.signum() < 0 || value.compareTo(java.math.BigDecimal.valueOf(100)) > 0) {
                throw bad("billing.gst_rate_percent must be between 0 and 100");
            }
            if (value.scale() > 2) {
                throw bad("billing.gst_rate_percent must have at most 2 decimal places");
            }
            return value.stripTrailingZeros();
        } catch (NumberFormatException ex) {
            throw bad("billing.gst_rate_percent must be a number");
        }
    }

    private String gstin(Object raw) {
        String value = raw.toString().trim().toUpperCase();
        if (value.isEmpty()) {
            return value;
        }
        if (!value.matches("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][0-9A-Z]Z[0-9A-Z]$")) {
            throw bad("billing.supplier_gstin must be a valid 15-character GSTIN");
        }
        // The seeded DEMO supplier dummy skips the checksum; real GSTINs must pass it.
        if (!com.polar.hrms.billing.Pricing.isDummySupplierGstin(value)
                && !com.polar.hrms.billing.Pricing.gstinChecksumValid(value)) {
            throw bad("billing.supplier_gstin checksum is invalid");
        }
        return value;
    }

    private String sacCode(Object raw) {
        String value = raw.toString().trim();
        if (value.isEmpty()) {
            return value;
        }
        if (!value.matches("^[0-9]{6}$")) {
            throw bad("billing.sac_code must be a 6-digit SAC code");
        }
        return value;
    }

    private String supplierState(Object raw) {
        String value = raw.toString().trim();
        if (value.isEmpty()) {
            return value;
        }
        if (value.length() > 100) {
            throw bad("billing.supplier_state must be at most 100 characters");
        }
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM polar_sys.sys_gst_states WHERE lower(state_name) = lower(?)",
                Integer.class, value);
        if (count == null || count == 0) {
            throw bad("billing.supplier_state must be an Indian state or union territory name");
        }
        return value;
    }

    private String cin(Object raw) {
        String value = raw.toString().trim().toUpperCase();
        if (value.isEmpty()) {
            return value;
        }
        if (!value.matches("^[A-Z0-9]{21}$")) {
            throw bad("billing.supplier_cin must be 21 letters or digits");
        }
        return value;
    }

    private String invoicePrefix(Object raw) {
        String value = raw.toString().trim().toUpperCase();
        if (value.isEmpty() || value.length() > 4 || !value.matches("^[A-Z0-9]{1,4}$")) {
            throw bad("billing.invoice_prefix must be 1 to 4 letters or digits");
        }
        return value;
    }

    private int intRange(String key, Object raw, int min, int max) {
        try {
            int value = raw instanceof Number n ? n.intValue() : Integer.parseInt(raw.toString().trim());
            if (value < min || value > max) {
                throw bad(key + " must be between " + min + " and " + max);
            }
            return value;
        } catch (NumberFormatException ex) {
            throw bad(key + " must be a whole number");
        }
    }

    private boolean bool(String key, Object raw) {
        if (raw instanceof Boolean b) return b;
        String v = raw.toString().trim().toLowerCase();
        if ("true".equals(v) || "false".equals(v)) return Boolean.parseBoolean(v);
        throw bad(key + " must be true or false");
    }

    private String text(String key, Object raw, int min, int max) {
        String v = raw.toString().trim();
        if (v.length() < min || v.length() > max) {
            throw bad(key + " must be between " + min + " and " + max + " characters");
        }
        return v;
    }

    private Object parse(Object raw) {
        if (raw == null) return null;
        try {
            return new JsonMapper().readValue(raw.toString(), Object.class);
        } catch (Exception ex) {
            return raw.toString();
        }
    }

    private BusinessException bad(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
