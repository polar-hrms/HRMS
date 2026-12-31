package com.polar.hrms.shift.entity;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.UUID;

/** A repeating sequence of shifts, stored as JSONB. */
@Entity
@Table(name = "shift_rotation_patterns", schema = "polar_shift")
public class ShiftRotationPattern extends BaseTenantEntity {

    @Id
    @Column(name = "rotation_pattern_id", nullable = false, updatable = false)
    private UUID rotationPatternId;

    @Column(name = "pattern_code", nullable = false, length = 40)
    private String patternCode;

    @Column(name = "pattern_name", nullable = false, length = 150)
    private String patternName;

    @Column(name = "cycle_days", nullable = false)
    private int cycleDays;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "shift_sequence", nullable = false, columnDefinition = "jsonb")
    private JsonNode shiftSequence;

    @Column(name = "description")
    private String description;

    protected ShiftRotationPattern() {
    }

    public ShiftRotationPattern(
            UUID tenantId,
            String patternCode,
            String patternName,
            int cycleDays,
            JsonNode shiftSequence,
            String description,
            UUID actorId) {
        this.rotationPatternId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.patternCode = patternCode;
        this.patternName = patternName;
        this.cycleDays = cycleDays;
        this.shiftSequence = shiftSequence;
        this.description = description;
    }

    public void update(
            String patternCode,
            String patternName,
            int cycleDays,
            JsonNode shiftSequence,
            String description,
            boolean active,
            UUID actorId) {
        this.patternCode = patternCode;
        this.patternName = patternName;
        this.cycleDays = cycleDays;
        this.shiftSequence = shiftSequence;
        this.description = description;
        changeActive(active, actorId);
    }

    public UUID getRotationPatternId() {
        return rotationPatternId;
    }

    public String getPatternCode() {
        return patternCode;
    }

    public String getPatternName() {
        return patternName;
    }

    public int getCycleDays() {
        return cycleDays;
    }

    public JsonNode getShiftSequence() {
        return shiftSequence;
    }

    public String getDescription() {
        return description;
    }
}
