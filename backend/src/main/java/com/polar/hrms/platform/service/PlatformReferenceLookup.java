package com.polar.hrms.platform.service;

import com.polar.hrms.exception.BusinessException;
import jakarta.persistence.EntityManager;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Validates and resolves tenant-entered reference values against the platform
 * masters in {@code polar_sys}. The global tables are small and indexed, so the
 * lookups are plain reads with no cache (Phase 14 decision).
 */
@Component
public class PlatformReferenceLookup {

    private final EntityManager entityManager;

    public PlatformReferenceLookup(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public UUID requireCountryById(UUID countryId) {
        UUID id = single("""
                SELECT country_id FROM polar_sys.sys_countries
                WHERE country_id = ?1 AND is_deleted = FALSE
                """, countryId);
        if (id == null) {
            throw invalid("Unknown country");
        }
        return id;
    }

    public String countryIsoById(UUID countryId) {
        List<?> rows = query("""
                SELECT iso_code FROM polar_sys.sys_countries
                WHERE country_id = ?1 AND is_deleted = FALSE
                """, countryId);
        if (rows.isEmpty() || rows.get(0) == null) {
            throw invalid("Unknown country");
        }
        return rows.get(0).toString();
    }

    public UUID requireStateForCountry(UUID countryId, UUID stateId) {
        UUID id = single("""
                SELECT state_id FROM polar_sys.sys_states
                WHERE state_id = ?1 AND country_id = ?2 AND is_deleted = FALSE
                """, stateId, countryId);
        if (id == null) {
            throw invalid("The selected state does not belong to the selected country");
        }
        return id;
    }

    public UUID requireCityForState(UUID stateId, UUID cityId) {
        UUID id = single("""
                SELECT city_id FROM polar_sys.sys_cities
                WHERE city_id = ?1 AND state_id = ?2 AND is_deleted = FALSE
                """, cityId, stateId);
        if (id == null) {
            throw invalid("The selected city does not belong to the selected state");
        }
        return id;
    }

    public UUID requireCountry(String isoCode) {
        String code = normalize(isoCode);
        UUID id = single("""
                SELECT country_id FROM polar_sys.sys_countries
                WHERE upper(iso_code) = ?1 AND is_deleted = FALSE
                """, code);
        if (id == null) {
            throw invalid("Unknown country code '" + isoCode + "'");
        }
        return id;
    }

    public UUID requireState(UUID countryId, String stateName) {
        String name = normalize(stateName);
        UUID id = single("""
                SELECT state_id FROM polar_sys.sys_states
                WHERE country_id = ?1 AND upper(name) = ?2 AND is_deleted = FALSE
                """, countryId, name);
        if (id == null) {
            throw invalid("Unknown state '" + stateName + "' for the selected country");
        }
        return id;
    }

    public UUID requireCity(UUID stateId, String cityName) {
        String name = normalize(cityName);
        UUID id = single("""
                SELECT city_id FROM polar_sys.sys_cities
                WHERE state_id = ?1 AND upper(name) = ?2 AND is_deleted = FALSE
                """, stateId, name);
        if (id == null) {
            throw invalid("Unknown city '" + cityName + "' for the selected state");
        }
        return id;
    }

    public void requireCurrency(String isoCode) {
        if (!exists("""
                SELECT 1 FROM polar_sys.sys_currencies
                WHERE upper(iso_code) = ?1 AND is_deleted = FALSE
                """, normalize(isoCode))) {
            throw invalid("Unknown currency '" + isoCode + "'");
        }
    }

    public void requireTimezone(String zoneName) {
        String zone = zoneName == null ? null : zoneName.trim();
        if (exists("""
                SELECT 1 FROM polar_sys.sys_timezones
                WHERE zone_name = ?1 AND is_deleted = FALSE
                """, zone)) {
            return;
        }
        // The platform list is the canonical picker, but a valid IANA zone is
        // still a usable tenant setting (for example a site in a zone the
        // platform list does not carry yet). Reject only malformed values.
        try {
            java.time.ZoneId.of(zone);
        } catch (RuntimeException exception) {
            throw invalid("Unknown timezone '" + zoneName + "'");
        }
    }

    public void requireDateFormat(String code) {
        if (!exists("""
                SELECT 1 FROM polar_sys.sys_date_formats
                WHERE upper(code) = ?1 AND is_deleted = FALSE
                """, normalize(code))) {
            throw invalid("Unknown date format '" + code + "'");
        }
    }

    private UUID single(String sql, Object... parameters) {
        List<?> rows = query(sql, parameters);
        return rows.isEmpty() ? null : toUuid(rows.get(0));
    }

    private boolean exists(String sql, Object parameter) {
        return !query(sql, parameter).isEmpty();
    }

    private List<?> query(String sql, Object... parameters) {
        var query = entityManager.createNativeQuery(sql);
        for (int index = 0; index < parameters.length; index++) {
            query.setParameter(index + 1, parameters[index]);
        }
        return query.getResultList();
    }

    private UUID toUuid(Object value) {
        if (value == null) {
            return null;
        }
        return value instanceof UUID uuid ? uuid : UUID.fromString(value.toString());
    }

    private String normalize(String value) {
        return value == null ? null : value.trim().toUpperCase(java.util.Locale.ROOT);
    }

    private BusinessException invalid(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
