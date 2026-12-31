package com.polar.hrms.common.holiday;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/**
 * Cross-module holiday lookup contract.
 *
 * <p>The attendance module owns the holiday calendar (D-43). Leave consumes it
 * through this interface and never reads {@code polar_att.att_holidays}
 * directly.</p>
 */
public interface HolidayProvider {

    /**
     * Returns holiday dates that apply to an employee's work location in the
     * inclusive range. A null work location matches tenant-wide holidays only.
     */
    Set<LocalDate> holidaysFor(
            UUID tenantId,
            UUID workLocationId,
            LocalDate from,
            LocalDate to);

    /**
     * GAP-M6-03: employee-aware variant. Optional or restricted holidays count
     * only when selected by the employee; unselected optional days are working
     * days for that employee.
     */
    default Set<LocalDate> holidaysForEmployee(
            UUID tenantId,
            UUID employeeId,
            UUID workLocationId,
            LocalDate from,
            LocalDate to) {
        return holidaysFor(tenantId, workLocationId, from, to);
    }
}
