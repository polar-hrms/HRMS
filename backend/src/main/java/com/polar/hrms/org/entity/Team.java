package com.polar.hrms.org.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "org_teams", schema = "polar_org")
public class Team extends BaseTenantEntity {

    @Id
    @Column(name = "team_id", nullable = false, updatable = false)
    private UUID teamId;

    @Column(name = "team_code", nullable = false, length = 40)
    private String teamCode;

    @Column(name = "team_name", nullable = false, length = 150)
    private String teamName;

    @Column(name = "parent_team_id")
    private UUID parentTeamId;

    @Column(name = "division_id")
    private UUID divisionId;

    @Column(name = "department_id")
    private UUID departmentId;

    @Column(name = "lead_employee_id")
    private UUID leadEmployeeId;

    @Column(name = "description")
    private String description;

    protected Team() {
    }

    public Team(UUID tenantId, String teamCode, String teamName, UUID parentTeamId,
                UUID divisionId, UUID departmentId, UUID leadEmployeeId,
                String description, UUID actorId) {
        this.teamId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.teamCode = teamCode;
        this.teamName = teamName;
        this.parentTeamId = parentTeamId;
        this.divisionId = divisionId;
        this.departmentId = departmentId;
        this.leadEmployeeId = leadEmployeeId;
        this.description = description;
    }

    public void update(String teamCode, String teamName, UUID parentTeamId, UUID divisionId,
                       UUID departmentId, UUID leadEmployeeId, String description, UUID actorId) {
        this.teamCode = teamCode;
        this.teamName = teamName;
        this.parentTeamId = parentTeamId;
        this.divisionId = divisionId;
        this.departmentId = departmentId;
        this.leadEmployeeId = leadEmployeeId;
        this.description = description;
        touch(actorId);
    }

    public UUID getTeamId() {
        return teamId;
    }

    public String getTeamCode() {
        return teamCode;
    }

    public String getTeamName() {
        return teamName;
    }

    public UUID getParentTeamId() {
        return parentTeamId;
    }

    public UUID getDivisionId() {
        return divisionId;
    }

    public UUID getDepartmentId() {
        return departmentId;
    }

    public UUID getLeadEmployeeId() {
        return leadEmployeeId;
    }

    public String getDescription() {
        return description;
    }
}
