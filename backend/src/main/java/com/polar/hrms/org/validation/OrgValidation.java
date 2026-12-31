package com.polar.hrms.org.validation;

import com.polar.hrms.exception.BusinessException;
import org.springframework.http.HttpStatus;

import java.util.Locale;

/**
 * Small, explicit validation helpers shared by the organization services.
 * Business rules stay in the service layer; this class only normalizes input
 * and raises stable API error codes.
 */
public final class OrgValidation {

    private OrgValidation() {
    }

    public static String normalizeCode(String value) {
        return value == null ? null : value.trim().toUpperCase(Locale.ROOT);
    }

    public static String normalizeName(String value) {
        return value == null ? null : value.trim();
    }

    public static String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static String normalizeCountry(String value) {
        String normalized = normalizeOptional(value);
        return normalized == null ? "IN" : normalized.toUpperCase(Locale.ROOT);
    }

    public static String normalizePrefix(String value) {
        return value == null ? null : value.trim().toUpperCase(Locale.ROOT);
    }

    public static void requireAvailableCode(boolean alreadyExists, String entityLabel) {
        if (alreadyExists) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "CODE_ALREADY_EXISTS",
                    entityLabel + " code already exists in this tenant");
        }
    }

    public static void requireNotInUse(long activeEmployeeCount) {
        if (activeEmployeeCount > 0) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "IN_USE_BY_EMPLOYEES",
                    "This record is referenced by active employees and cannot be deleted");
        }
    }

    public static BusinessException notFound(String entityLabel) {
        return new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND", entityLabel + " was not found");
    }

    public static BusinessException validationError(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
