package com.polar.hrms.att.service;

import com.polar.hrms.common.holiday.HolidayProvider;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/**
 * Attendance-owned implementation of the cross-module holiday contract. The
 * caller must already be inside a tenant transaction so FORCE RLS scopes the
 * query to the current tenant.
 */
@Component
public class AttendanceHolidayProvider implements HolidayProvider {

    private final AttendanceHolidayResolver holidayResolver;

    public AttendanceHolidayProvider(AttendanceHolidayResolver holidayResolver) {
        this.holidayResolver = holidayResolver;
    }

    @Override
    public Set<LocalDate> holidaysFor(
            UUID tenantId,
            UUID workLocationId,
            LocalDate from,
            LocalDate to) {
        return holidayResolver.resolvedHolidays(workLocationId, from, to);
    }

    @Override
    public Set<LocalDate> holidaysForEmployee(
            UUID tenantId,
            UUID employeeId,
            UUID workLocationId,
            LocalDate from,
            LocalDate to) {
        return holidayResolver.resolvedHolidaysForEmployee(
                employeeId, workLocationId, from, to);
    }
}
