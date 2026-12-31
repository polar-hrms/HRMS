package com.polar.hrms.org.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "org_team_members", schema = "polar_org")
public class TeamMember extends BaseTenantEntity {

    public static final String ROLE_LEAD = "LEAD";
    public static final String ROLE_MEMBER = "MEMBER";

    @Id
    @Column(name = "team_member_id", nullable = false, updatable = false)
    private UUID teamMemberId;

    @Column(name = "team_id", nullable = false)
    private UUID teamId;

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Column(name = "role", nullable = false, length = 20)
    private String role;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    protected TeamMember() {
    }

    public TeamMember(UUID tenantId, UUID teamId, UUID employeeId, String role,
                      LocalDate effectiveFrom, LocalDate effectiveTo, UUID actorId) {
        this.teamMemberId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.teamId = teamId;
        this.employeeId = employeeId;
        this.role = role;
        this.effectiveFrom = effectiveFrom;
        this.effectiveTo = effectiveTo;
    }

    public void close(LocalDate effectiveTo, UUID actorId) {
        this.effectiveTo = effectiveTo;
        touch(actorId);
    }

    public UUID getTeamMemberId() {
        return teamMemberId;
    }

    public UUID getTeamId() {
        return teamId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public String getRole() {
        return role;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public LocalDate getEffectiveTo() {
        return effectiveTo;
    }
}
