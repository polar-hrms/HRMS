package com.polar.hrms.shift.validation;

import com.polar.hrms.exception.BusinessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Small, explicit validation helpers for the shift module. Business rules stay
 * in the service layer; this class only normalizes input and raises stable API
 * error codes.
 */
public final class ShiftValidation {

    private ShiftValidation() {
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

    /**
     * D-27: every shift requires at least one working day. Days are 1 (Monday)
     * through 7 (Sunday). Duplicates are rejected so a stored shift always has
     * a clean weekly pattern.
     */
    public static List<Integer> normalizeWorkingDays(List<Integer> workingDays) {
        if (workingDays == null || workingDays.isEmpty()) {
            throw validationError("At least one working day is required");
        }
        Set<Integer> unique = new HashSet<>();
        for (Integer day : workingDays) {
            if (day == null || day < 1 || day > 7) {
                throw validationError("Working days must be between 1 (Monday) and 7 (Sunday)");
            }
            if (!unique.add(day)) {
                throw validationError("Working days must not contain duplicates");
            }
        }
        List<Integer> normalized = new ArrayList<>(unique);
        normalized.sort(Comparator.naturalOrder());
        return normalized;
    }

    public static void validateTimeRange(LocalTime startTime, LocalTime endTime) {
        if (startTime == null || endTime == null) {
            throw validationError("Start time and end time are required");
        }
        if (startTime.equals(endTime)) {
            throw validationError("Start time and end time must be different");
        }
    }

    public static void validateEffectiveDates(LocalDate effectiveFrom, LocalDate effectiveTo) {
        if (effectiveFrom == null) {
            throw validationError("Effective from date is required");
        }
        if (effectiveTo != null && effectiveTo.isBefore(effectiveFrom)) {
            throw validationError("Effective to date must be on or after the effective from date");
        }
    }

    public static void requireAvailableCode(boolean alreadyExists) {
        if (alreadyExists) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "CODE_ALREADY_EXISTS",
                    "Shift code already exists in this tenant");
        }
    }

    public static BusinessException notFound(String entityLabel) {
        return new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND", entityLabel + " was not found");
    }

    public static BusinessException validationError(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }

    public static BusinessException workLocationNotFound() {
        return new BusinessException(
                HttpStatus.NOT_FOUND,
                "WORK_LOCATION_NOT_FOUND",
                "Work location was not found");
    }

    public static BusinessException workLocationInactive() {
        return new BusinessException(
                HttpStatus.BAD_REQUEST,
                "WORK_LOCATION_INACTIVE",
                "Inactive work locations cannot be applied to a shift");
    }

    public static BusinessException workLocationMismatch() {
        return new BusinessException(
                HttpStatus.BAD_REQUEST,
                "WORK_LOCATION_MISMATCH",
                "The employee's work location does not match the shift's applicable work location");
    }

    public static BusinessException overlap() {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "SHIFT_ASSIGNMENT_OVERLAP",
                "The employee already has a shift assignment that overlaps these effective dates");
    }

    public static BusinessException shiftInUse() {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "SHIFT_IN_USE",
                "Shift has assignment history and cannot be deleted; deactivate it instead");
    }

    /**
     * The exclusion constraint is the authoritative overlap guard. When two
     * concurrent requests pass the pre-check, PostgreSQL raises SQLState 23P01
     * and the service maps it to the stable overlap error.
     */
    public static boolean isExclusionViolation(DataIntegrityViolationException exception) {
        Throwable cause = exception.getMostSpecificCause();
        if (cause instanceof SQLException sqlException
                && "23P01".equals(sqlException.getSQLState())) {
            return true;
        }
        String message = cause.getMessage();
        return message != null && message.contains("ex_shift_assignments_no_overlap");
    }

    public static boolean isUniqueViolation(DataIntegrityViolationException exception) {
        Throwable cause = exception.getMostSpecificCause();
        if (cause instanceof SQLException sqlException
                && "23505".equals(sqlException.getSQLState())) {
            return true;
        }
        String message = cause.getMessage();
        return message != null && message.contains("uq_shift_shifts_tenant_code");
    }
}
