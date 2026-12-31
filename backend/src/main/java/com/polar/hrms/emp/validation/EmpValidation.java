package com.polar.hrms.emp.validation;

import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.exception.BusinessException;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;

public final class EmpValidation {

    private static final Set<String> VALID_STATUSES = Set.of(
            Employee.STATUS_ACTIVE,
            Employee.STATUS_INACTIVE,
            Employee.STATUS_ON_NOTICE,
            Employee.STATUS_TERMINATED);

    private EmpValidation() {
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

    public static String normalizeEmail(String value) {
        String normalized = normalizeOptional(value);
        return normalized == null ? null : normalized.toLowerCase(Locale.ROOT);
    }

    public static String normalizeGender(String value) {
        String normalized = normalizeOptional(value);
        return normalized == null ? null : normalized.toUpperCase(Locale.ROOT);
    }

    public static void validateJoiningDate(LocalDate dateOfJoining, int lookaheadDays) {
        LocalDate latest = LocalDate.now().plusDays(lookaheadDays);
        if (dateOfJoining.isAfter(latest)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Date of joining cannot be more than " + lookaheadDays + " days in the future");
        }
    }

    public static void validateStatusTransition(String currentStatus, String requestedStatus) {
        if (!VALID_STATUSES.contains(requestedStatus)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Unknown employment status");
        }
        boolean allowed = switch (currentStatus) {
            case Employee.STATUS_ACTIVE -> Set.of(
                    Employee.STATUS_INACTIVE,
                    Employee.STATUS_ON_NOTICE,
                    Employee.STATUS_TERMINATED).contains(requestedStatus);
            case Employee.STATUS_INACTIVE -> Employee.STATUS_ACTIVE.equals(requestedStatus);
            case Employee.STATUS_ON_NOTICE -> Set.of(
                    Employee.STATUS_ACTIVE,
                    Employee.STATUS_TERMINATED).contains(requestedStatus);
            default -> false;
        };
        if (!allowed) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_STATUS_TRANSITION",
                    "Employment status cannot change from " + currentStatus + " to " + requestedStatus);
        }
    }

    public static String normalizeAddressType(String value) {
        return value == null ? null : value.trim().toUpperCase(Locale.ROOT);
    }

    public static String normalizeContactType(String value) {
        return value == null ? null : value.trim().toUpperCase(Locale.ROOT);
    }

    public static String normalizeCountry(String value) {
        String normalized = normalizeOptional(value);
        return normalized == null ? "IN" : normalized.toUpperCase(Locale.ROOT);
    }
}
