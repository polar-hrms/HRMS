package com.polar.hrms.shift.service;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.shift.entity.ShiftRotationAssignment;
import com.polar.hrms.shift.entity.ShiftRotationPattern;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

/** Pure rotation-cycle arithmetic shared by lookups and the rotation API. */
public final class RotationShiftResolver {

    private RotationShiftResolver() {
    }

    public static Optional<UUID> shiftIdFor(
            ShiftRotationPattern pattern,
            ShiftRotationAssignment assignment,
            LocalDate date) {
        if (date.isBefore(assignment.getEffectiveFrom())) {
            return Optional.empty();
        }
        if (assignment.getEffectiveTo() != null
                && date.isAfter(assignment.getEffectiveTo())) {
            return Optional.empty();
        }
        int cycleDays = pattern.getCycleDays();
        if (cycleDays <= 0) {
            return Optional.empty();
        }
        long elapsed = ChronoUnit.DAYS.between(assignment.getEffectiveFrom(), date);
        int position = (int) Math.floorMod(elapsed + assignment.getPatternOffset(), cycleDays);
        JsonNode sequence = pattern.getShiftSequence();
        if (sequence == null || !sequence.isArray()) {
            return Optional.empty();
        }
        int cursor = 0;
        for (JsonNode item : sequence) {
            int days = item.path("daysCount").asInt(0);
            if (days <= 0) {
                continue;
            }
            if (position < cursor + days) {
                String shiftId = item.path("shiftId").asString(null);
                return shiftId == null ? Optional.empty() : Optional.of(UUID.fromString(shiftId));
            }
            cursor += days;
        }
        return Optional.empty();
    }
}
