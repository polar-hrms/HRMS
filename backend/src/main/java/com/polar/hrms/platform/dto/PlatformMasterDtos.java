package com.polar.hrms.platform.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Request and response shapes for the global master-data APIs.
 *
 * <p>The coded masters share one uniform {@link MasterResponse} so the frontend
 * can render them with a single table component. Country, state and city keep
 * their own shapes because of their hierarchy.</p>
 */
public final class PlatformMasterDtos {

    private PlatformMasterDtos() {
    }

    public record CountryResponse(
            UUID countryId,
            String isoCode,
            String iso3Code,
            String name,
            boolean isDefault,
            boolean active) {
    }

    public record CountryRequest(
            @NotBlank @Pattern(regexp = "^[A-Za-z]{2}$", message = "ISO 3166-1 alpha-2 code must be two letters")
            String isoCode,
            @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$", message = "ISO 3166-1 alpha-3 code must be three letters")
            String iso3Code,
            @NotBlank @Size(max = 100) String name,
            Boolean isDefault) {
    }

    public record StateResponse(
            UUID stateId,
            UUID countryId,
            String countryCode,
            String code,
            String name,
            String stateType,
            boolean active) {
    }

    public record StateRequest(
            @NotBlank @Size(min = 2, max = 2) String countryCode,
            @NotBlank @Size(max = 10) String code,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 20) String stateType) {
    }

    public record CityResponse(
            UUID cityId,
            UUID stateId,
            String stateName,
            String name,
            String pinCode,
            boolean active) {
    }

    public record CityRequest(
            @NotNull UUID stateId,
            @NotBlank @Size(max = 120) String name,
            @Pattern(regexp = "^$|^[1-9][0-9]{5}$", message = "PIN code must be 6 digits and cannot start with 0")
            String pinCode) {
    }

    public record MasterResponse(
            UUID id,
            String code,
            String name,
            String description,
            boolean active) {
    }

    public record MasterRequest(
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9_]+$", message = "Code may contain letters, digits and underscores")
            @Size(max = 40) String code,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 255) String description,
            Boolean active) {
    }

    public record LeaveCategoryRequest(
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9_]+$", message = "Code may contain letters, digits and underscores")
            @Size(max = 40) String code,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 255) String description,
            Boolean paid,
            Boolean statutory,
            Boolean active) {
    }

    public record CurrencyResponse(
            String isoCode,
            String name,
            String symbol,
            short decimalDigits,
            boolean isDefault) {
    }

    public record TimezoneResponse(
            String zoneName,
            String displayName,
            String utcOffset,
            boolean dst,
            boolean isDefault) {
    }

    public record DateFormatResponse(
            String code,
            String pattern,
            String example,
            boolean isDefault) {
    }
}
