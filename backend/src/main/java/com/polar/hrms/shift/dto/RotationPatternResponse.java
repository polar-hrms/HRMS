package com.polar.hrms.shift.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record RotationPatternResponse(
        UUID rotationPatternId,
        String patternCode,
        String patternName,
        int cycleDays,
        List<RotationSequenceItemResponse> shiftSequence,
        String description,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {

    public record RotationSequenceItemResponse(
            UUID shiftId,
            String shiftCode,
            String shiftName,
            int daysCount) {
    }
}
