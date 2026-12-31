package com.polar.hrms.att.validation;

import com.polar.hrms.att.entity.AttendanceRecord;
import com.polar.hrms.exception.BusinessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

/**
 * Stable error codes and input normalization for attendance. Business rules
 * live in the services; this class only performs shared checks and raises the
 * public API errors.
 */
public final class AttendanceValidation {

    public static final Set<String> ATTENDANCE_STATUSES = Set.of(
            AttendanceRecord.STATUS_PRESENT,
            AttendanceRecord.STATUS_ABSENT,
            AttendanceRecord.STATUS_HALF_DAY,
            AttendanceRecord.STATUS_WEEKLY_OFF,
            AttendanceRecord.STATUS_HOLIDAY,
            AttendanceRecord.STATUS_ON_LEAVE,
            AttendanceRecord.STATUS_WORK_FROM_HOME,
            AttendanceRecord.STATUS_NOT_MARKED);

    public static final Set<String> PRESENCE_STATUSES = Set.of(
            AttendanceRecord.STATUS_PRESENT,
            AttendanceRecord.STATUS_HALF_DAY,
            AttendanceRecord.STATUS_WORK_FROM_HOME);

    public static final Set<String> REGULARIZATION_STATUSES = Set.of(
            "PENDING", "APPROVED", "REJECTED", "CANCELLED");

    /**
     * Largest range a list/summary/holiday query may aggregate in one request
     * (BE-006). The summary loop iterates once per day, so the bound keeps a
     * single authenticated request from forcing a multi-year aggregation.
     */
    public static final int MAX_RANGE_DAYS = 366;

    private AttendanceValidation() {
    }

    public static String normalizeStatus(String value) {
        if (value == null || value.isBlank()) {
            throw validationError("Attendance status is required");
        }
        String normalized = value.trim().toUpperCase();
        if (!ATTENDANCE_STATUSES.contains(normalized)) {
            throw validationError("Attendance status is not supported: " + value);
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

    public static void validateRange(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw validationError("From and to dates are required");
        }
        if (to.isBefore(from)) {
            throw validationError("To date must be on or after the from date");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "ATTENDANCE_RANGE_TOO_LARGE",
                    "Attendance ranges are limited to " + MAX_RANGE_DAYS + " days");
        }
    }

    /**
     * Enforces the Phase 6 status matrix: presence statuses require a check-in;
     * non-presence statuses cannot carry check-in/check-out values (D-34/D-35).
     */
    public static void validateStatusTimes(String status, Instant checkInAt, Instant checkOutAt) {
        boolean presence = PRESENCE_STATUSES.contains(status);
        if (presence) {
            if (checkInAt == null) {
                throw validationError("A check-in time is required for status " + status);
            }
            if (checkOutAt != null && !checkOutAt.isAfter(checkInAt)) {
                throw validationError("Check-out time must be after check-in time");
            }
            return;
        }
        if (checkInAt != null || checkOutAt != null) {
            throw validationError("Status " + status + " cannot carry check-in or check-out times");
        }
    }

    public static void validatePeriod(int year, int month) {
        if (year < 2000 || year > 2100) {
            throw validationError("Year must be between 2000 and 2100");
        }
        if (month < 1 || month > 12) {
            throw validationError("Month must be between 1 and 12");
        }
    }

    public static BusinessException notFound(String label) {
        return new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND", label + " was not found");
    }

    public static BusinessException validationError(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }

    public static BusinessException periodLocked(LocalDate date) {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "ATTENDANCE_PERIOD_LOCKED",
                "Attendance for " + date + " belongs to a locked period; reopen the period first");
    }

    public static BusinessException alreadyCheckedIn() {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "ATTENDANCE_ALREADY_CHECKED_IN",
                "You already have an open check-in");
    }

    public static BusinessException alreadyExists(LocalDate date) {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "ATTENDANCE_ALREADY_EXISTS",
                "An attendance record already exists for " + date + "; correct it instead");
    }

    public static BusinessException noOpenCheckIn() {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "ATTENDANCE_NO_OPEN_CHECK_IN",
                "There is no open check-in to check out");
    }

    public static BusinessException pendingRegularization() {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "ATTENDANCE_REGULARIZATION_PENDING",
                "A pending regularization request already exists for this date");
    }

    public static BusinessException regularizationNotPending() {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "ATTENDANCE_REGULARIZATION_NOT_PENDING",
                "Only pending regularization requests can be reviewed or cancelled");
    }

    public static BusinessException futureDate() {
        return new BusinessException(
                HttpStatus.BAD_REQUEST,
                "ATTENDANCE_FUTURE_DATE",
                "Attendance can only be recorded for today or an earlier date");
    }

    public static BusinessException regularizationWindow(int days) {
        return new BusinessException(
                HttpStatus.BAD_REQUEST,
                "ATTENDANCE_REGULARIZATION_WINDOW",
                "Regularization requests are limited to the last " + days + " days");
    }

    public static BusinessException holidayDuplicate(LocalDate date) {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "ATTENDANCE_HOLIDAY_DUPLICATE",
                "A holiday already exists for " + date + " at this scope");
    }

    public static BusinessException periodAlreadyLocked(int year, int month) {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "ATTENDANCE_PERIOD_ALREADY_LOCKED",
                "Attendance period " + year + "-" + month + " is already locked");
    }

    public static BusinessException employeeNotFound(UUID employeeId) {
        return new BusinessException(
                HttpStatus.NOT_FOUND,
                "ATTENDANCE_EMPLOYEE_NOT_FOUND",
                "Employee " + employeeId + " was not found");
    }

    public static boolean isUniqueViolation(DataIntegrityViolationException exception) {
        Throwable cause = exception.getMostSpecificCause();
        if (cause instanceof SQLException sqlException
                && "23505".equals(sqlException.getSQLState())) {
            return true;
        }
        String message = cause.getMessage();
        return message != null && message.contains("duplicate key");
    }

    public static boolean isAttendeeUniqueViolation(DataIntegrityViolationException exception) {
        Throwable cause = exception.getMostSpecificCause();
        String message = cause.getMessage();
        return isUniqueViolation(exception)
                && message != null
                && message.contains("uq_att_records_tenant_employee_date");
    }
}
