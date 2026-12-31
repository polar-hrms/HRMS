package com.polar.hrms.att.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record OptionalHolidayDtos() {

    public record OptionalHolidayItem(
            UUID holidayId,
            LocalDate holidayDate,
            String holidayName,
            String holidayType,
            boolean selected) {
    }

    public record OptionalHolidayListResponse(
            int limit,
            int used,
            List<OptionalHolidayItem> holidays) {
    }
}
