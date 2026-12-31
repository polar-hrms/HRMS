package com.polar.hrms.platform.service;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the PLATFORM defaults that new tenants inherit from
 * {@code polar_sys.sys_app_settings} (seeded by V40).
 *
 * <p>Values are stored as JSON scalars. Only the keys this service understands
 * are read, and every value falls back to the Indian-market default when the
 * setting is missing or malformed, so tenant provisioning never fails because
 * of a configuration gap.</p>
 */
@Service
public class PlatformDefaultsService {

    public static final String KEY_COUNTRY = "org.default.country";
    public static final String KEY_TIMEZONE = "org.default.timezone";
    public static final String KEY_DATE_FORMAT = "org.default.date_format";
    public static final String KEY_CURRENCY = "org.default.currency";
    public static final String KEY_WEEK_START = "org.default.week_start";
    public static final String KEY_FY_START_MONTH = "org.default.financial_year_start_month";
    public static final String KEY_WORKING_DAYS = "org.default.default_working_days";
    public static final String KEY_DEFAULT_PLAN = "subscription.default_plan_code";
    public static final String KEY_TRIAL_DAYS = "subscription.trial_days";

    private final EntityManager entityManager;

    public PlatformDefaultsService(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public record TenantDefaults(
            String country,
            String timezone,
            String dateFormat,
            String currency,
            int weekStart,
            int financialYearStartMonth,
            int defaultWorkingDays,
            String defaultPlanCode,
            int trialDays) {
    }

    @Transactional(readOnly = true)
    public TenantDefaults load() {
        Map<String, String> settings = loadSettings();
        return new TenantDefaults(
                text(settings, KEY_COUNTRY, "IN"),
                text(settings, KEY_TIMEZONE, "Asia/Kolkata"),
                text(settings, KEY_DATE_FORMAT, "DD-MM-YYYY"),
                text(settings, KEY_CURRENCY, "INR"),
                integer(settings, KEY_WEEK_START, 1),
                integer(settings, KEY_FY_START_MONTH, 4),
                integer(settings, KEY_WORKING_DAYS, 5),
                text(settings, KEY_DEFAULT_PLAN, "FREE"),
                integer(settings, KEY_TRIAL_DAYS, 14));
    }

    private Map<String, String> loadSettings() {
        List<?> rows = entityManager
                .createNativeQuery("""
                        SELECT setting_key, setting_value #>> '{}'
                        FROM polar_sys.sys_app_settings
                        WHERE is_deleted = FALSE
                        """)
                .getResultList();
        Map<String, String> settings = new HashMap<>();
        for (Object row : rows) {
            Object[] columns = (Object[]) row;
            if (columns[0] != null && columns[1] != null) {
                settings.put(columns[0].toString(), columns[1].toString());
            }
        }
        return settings;
    }

    private String text(Map<String, String> settings, String key, String fallback) {
        String value = settings.get(key);
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private int integer(Map<String, String> settings, String key, int fallback) {
        String value = settings.get(key);
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
