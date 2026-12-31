package com.polar.hrms.lev.validation;

import com.polar.hrms.exception.BusinessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Set;

/**
 * Shared input normalization and stable public error codes for leave.
 * Business rules live in the services.
 */
public final class LeaveValidation {

    public static final Set<String> REQUEST_STATUSES =
            Set.of("PENDING", "APPROVED", "REJECTED", "CANCELLED");
    public static final Set<String> HALF_DAY_SIDES = Set.of("MORNING", "AFTERNOON");
    public static final Set<String> ACCRUAL_FREQUENCIES =
            Set.of("NONE", "MONTHLY", "QUARTERLY", "YEARLY");

    private LeaveValidation() {
    }

    public static String requireCode(String value) {
        String normalized = normalizeOptional(value);
        if (normalized == null) {
            throw validationError("Leave type code is required");
        }
        String upper = normalized.toUpperCase();
        if (upper.length() < 2 || upper.length() > 40) {
            throw validationError("Leave type code must be between 2 and 40 characters");
        }
        if (!upper.matches("[A-Z0-9][A-Z0-9_-]*")) {
            throw validationError(
                    "Leave type code may only contain letters, digits, underscores and hyphens");
        }
        return upper;
    }

    public static String requireName(String value, String label, int maxLength) {
        String normalized = normalizeOptional(value);
        if (normalized == null || normalized.length() < 2) {
            throw validationError(label + " must be at least 2 characters");
        }
        if (normalized.length() > maxLength) {
            throw validationError(label + " must be at most " + maxLength + " characters");
        }
        return normalized;
    }

    public static String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static String requireReason(String value) {
        String normalized = normalizeOptional(value);
        if (normalized == null || normalized.length() < 5) {
            throw validationError("A reason of at least 5 characters is required");
        }
        if (normalized.length() > 2000) {
            throw validationError("Reason must be at most 2000 characters");
        }
        return normalized;
    }

    public static String normalizeStatus(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().toUpperCase();
        if (!REQUEST_STATUSES.contains(normalized)) {
            throw validationError("Leave request status is not supported: " + value);
        }
        return normalized;
    }

    public static String normalizeHalfDaySide(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().toUpperCase();
        if (!HALF_DAY_SIDES.contains(normalized)) {
            throw validationError("Half-day side must be MORNING or AFTERNOON");
        }
        return normalized;
    }

    public static String normalizeAccrualFrequency(String value) {
        if (value == null || value.isBlank()) {
            return "NONE";
        }
        String normalized = value.trim().toUpperCase();
        if (!ACCRUAL_FREQUENCIES.contains(normalized)) {
            throw validationError("Accrual frequency must be NONE, MONTHLY, QUARTERLY or YEARLY");
        }
        return normalized;
    }

    public static BigDecimal normalizeDays(BigDecimal value, String label) {
        if (value == null) {
            throw validationError(label + " is required");
        }
        if (value.stripTrailingZeros().scale() > 2) {
            throw validationError(label + " supports at most two decimal places");
        }
        return value.setScale(2, java.math.RoundingMode.UNNECESSARY);
    }

    public static BusinessException notFound(String label) {
        return new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND", label + " was not found");
    }

    public static BusinessException validationError(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }

    public static BusinessException leaveTypeCodeDuplicate(String code) {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "LEAVE_TYPE_CODE_DUPLICATE",
                "An active leave type already uses code " + code);
    }

    public static BusinessException leaveTypeInUse() {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "LEAVE_TYPE_IN_USE",
                "The leave type has active policies and cannot be deleted");
    }

    public static BusinessException leavePolicyOverlap() {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "LEAVE_POLICY_OVERLAP",
                "An active policy already covers this leave type, location and date range");
    }

    public static BusinessException leavePolicyMissing() {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "LEAVE_POLICY_NOT_CONFIGURED",
                "No active leave policy applies to this employee and leave type");
    }

    public static BusinessException requestOverlap() {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "LEAVE_REQUEST_OVERLAP",
                "The requested dates overlap another pending or approved leave request");
    }

    public static BusinessException requestNotPending() {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "LEAVE_REQUEST_NOT_PENDING",
                "Only pending leave requests can be reviewed or cancelled");
    }

    public static BusinessException attendanceConflict() {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "LEAVE_ATTENDANCE_CONFLICT",
                "Attendance already exists for the requested dates; correct it before applying");
    }

    public static BusinessException periodLocked(LocalDate date) {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "ATTENDANCE_PERIOD_LOCKED",
                "Attendance for " + date + " belongs to a locked period; reopen the period first");
    }

    public static BusinessException crossYearNotAllowed() {
        return new BusinessException(
                HttpStatus.BAD_REQUEST,
                "LEAVE_CROSS_YEAR_NOT_ALLOWED",
                "A leave request must start and end in the same calendar year");
    }

    public static BusinessException noWorkingDays() {
        return new BusinessException(
                HttpStatus.BAD_REQUEST,
                "LEAVE_NO_WORKING_DAYS",
                "The selected range contains no working days after weekly offs and holidays");
    }

    public static BusinessException halfDayRequiresSingleDay() {
        return new BusinessException(
                HttpStatus.BAD_REQUEST,
                "LEAVE_HALF_DAY_INVALID",
                "A half-day leave must start and end on the same date with a MORNING or AFTERNOON side");
    }

    public static BusinessException halfDayNotAllowed() {
        return new BusinessException(
                HttpStatus.BAD_REQUEST,
                "LEAVE_HALF_DAY_NOT_ALLOWED",
                "The applicable leave policy does not allow half-day leave");
    }

    public static BusinessException maxRequestDays(int days) {
        return new BusinessException(
                HttpStatus.BAD_REQUEST,
                "LEAVE_REQUEST_WINDOW",
                "Leave requests are limited to " + days + " calendar days");
    }

    public static BusinessException maxLookbackDays(int days) {
        return new BusinessException(
                HttpStatus.BAD_REQUEST,
                "LEAVE_REQUEST_WINDOW",
                "Leave cannot start more than " + days + " days in the past");
    }

    public static BusinessException maxConsecutiveDays(int days) {
        return new BusinessException(
                HttpStatus.BAD_REQUEST,
                "LEAVE_MAX_CONSECUTIVE_DAYS",
                "The applicable policy limits leave to " + days + " consecutive days");
    }

    public static BusinessException insufficientBalance(BigDecimal available, BigDecimal requested) {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "LEAVE_INSUFFICIENT_BALANCE",
                "Insufficient leave balance: available " + available.stripTrailingZeros().toPlainString()
                        + " day(s), requested " + requested.stripTrailingZeros().toPlainString() + " day(s)");
    }

    public static BusinessException selfApprovalForbidden() {
        return new BusinessException(
                HttpStatus.FORBIDDEN,
                "LEAVE_SELF_APPROVAL_FORBIDDEN",
                "You cannot approve or reject your own leave request");
    }

    public static BusinessException balanceAdjustmentZero() {
        return new BusinessException(
                HttpStatus.BAD_REQUEST,
                "LEAVE_BALANCE_ADJUSTMENT_INVALID",
                "A non-zero adjustment amount is required");
    }

    public static boolean isExclusionViolation(DataIntegrityViolationException exception) {
        Throwable cause = exception.getMostSpecificCause();
        if (cause instanceof SQLException sqlException) {
            return "23P01".equals(sqlException.getSQLState());
        }
        return false;
    }

    public static boolean isUniqueViolation(DataIntegrityViolationException exception) {
        Throwable cause = exception.getMostSpecificCause();
        if (cause instanceof SQLException sqlException) {
            return "23505".equals(sqlException.getSQLState());
        }
        String message = cause.getMessage();
        return message != null && message.contains("duplicate key");
    }

    public static boolean isForeignKeyViolation(DataIntegrityViolationException exception) {
        Throwable cause = exception.getMostSpecificCause();
        if (cause instanceof SQLException sqlException) {
            return "23503".equals(sqlException.getSQLState());
        }
        return false;
    }
}
