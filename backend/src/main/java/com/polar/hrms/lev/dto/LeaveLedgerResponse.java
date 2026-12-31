package com.polar.hrms.lev.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record LeaveLedgerResponse(
        UUID leaveLedgerId,
        UUID employeeId,
        UUID leaveTypeId,
        int balanceYear,
        String entryType,
        BigDecimal amountDays,
        String referenceType,
        UUID referenceId,
        LocalDate effectiveDate,
        String notes,
        Instant createdAt) {
}
