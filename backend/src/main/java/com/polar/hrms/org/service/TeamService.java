package com.polar.hrms.org.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.org.dto.OrgDepthDtos.TeamRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.TeamResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.entity.Division;
import com.polar.hrms.org.entity.Team;
import com.polar.hrms.org.entity.TeamMember;
import com.polar.hrms.org.repository.DivisionRepository;
import com.polar.hrms.org.repository.TeamMemberRepository;
import com.polar.hrms.org.repository.TeamRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class TeamService {

    private static final int MAX_HIERARCHY_DEPTH = 50;

    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final DivisionRepository divisionRepository;
    private final OrgDepthLookup lookup;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    public TeamService(TeamRepository teamRepository,
                       TeamMemberRepository teamMemberRepository,
                       DivisionRepository divisionRepository,
                       OrgDepthLookup lookup,
                       TenantAwareTransactionCallback transactionCallback,
                       AuditActor auditActor,
                       AuditService auditService) {
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.divisionRepository = divisionRepository;
        this.lookup = lookup;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public PageResponse<TeamResponse> list(AuthenticatedUser principal, String q,
                                           UUID departmentId, Pageable pageable) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String pattern = OrgDepthLookup.searchPattern(q);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Page<Team> page = teamRepository.search(pattern, departmentId, pageable);
            Map<UUID, String> teamNames = teamNames();
            return PageResponse.of(page, page.getContent().stream()
                    .map(team -> toResponse(team, teamNames)).toList());
        });
    }

    public TeamResponse get(UUID teamId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId,
                () -> toResponse(loadActive(teamId), teamNames()));
    }

    public TeamResponse create(TeamRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.teamCode());
        return transactionCallback.executeInTenant(tenantId, () -> {
            OrgValidation.requireAvailableCode(teamRepository.existsActiveCode(code), "Team");
            validateReferences(request);
            Team team = new Team(tenantId, code,
                    OrgValidation.normalizeName(request.teamName()),
                    request.parentTeamId(), request.divisionId(), request.departmentId(),
                    request.leadEmployeeId(),
                    OrgValidation.normalizeOptional(request.description()), actorId);
            teamRepository.saveAndFlush(team);
            ensureLeadMembership(tenantId, team, actorId);
            auditService.record("ORG_TEAM_CREATED", "TEAM", team.getTeamId(),
                    Map.of("teamCode", team.getTeamCode()));
            return toResponse(team, teamNames());
        });
    }

    public TeamResponse update(UUID teamId, TeamRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.teamCode());
        return transactionCallback.executeInTenant(tenantId, () -> {
            Team team = loadActive(teamId);
            OrgValidation.requireAvailableCode(
                    teamRepository.existsActiveCodeExcluding(code, teamId), "Team");
            validateParent(teamId, request.parentTeamId());
            validateReferences(request);
            team.update(code, OrgValidation.normalizeName(request.teamName()),
                    request.parentTeamId(), request.divisionId(), request.departmentId(),
                    request.leadEmployeeId(),
                    OrgValidation.normalizeOptional(request.description()), actorId);
            teamRepository.saveAndFlush(team);
            ensureLeadMembership(tenantId, team, actorId);
            auditService.record("ORG_TEAM_UPDATED", "TEAM", team.getTeamId(),
                    Map.of("teamCode", team.getTeamCode()));
            return toResponse(team, teamNames());
        });
    }

    public TeamResponse updateStatus(UUID teamId, OrgStatusUpdateRequest request,
                                     AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        boolean active = "ACTIVE".equals(request.status());
        return transactionCallback.executeInTenant(tenantId, () -> {
            Team team = loadActive(teamId);
            team.changeActive(active, actorId);
            teamRepository.saveAndFlush(team);
            auditService.record("ORG_TEAM_UPDATED", "TEAM", team.getTeamId(),
                    Map.of("active", active));
            return toResponse(team, teamNames());
        });
    }

    public void delete(UUID teamId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        transactionCallback.executeInTenant(tenantId, () -> {
            Team team = loadActive(teamId);
            if (teamRepository.hasActiveChildren(teamId)) {
                throw OrgValidation.validationError(
                        "Team has active child teams and cannot be deleted");
            }
            if (teamMemberRepository.hasActiveMembers(teamId)) {
                throw OrgValidation.validationError(
                        "Team has active members and cannot be deleted");
            }
            team.softDelete(actorId);
            teamRepository.saveAndFlush(team);
            auditService.record("ORG_TEAM_DELETED", "TEAM", team.getTeamId(),
                    Map.of("teamCode", team.getTeamCode()));
            return null;
        });
    }

    private void ensureLeadMembership(UUID tenantId, Team team, UUID actorId) {
        UUID leadEmployeeId = team.getLeadEmployeeId();
        if (leadEmployeeId == null) {
            return;
        }
        boolean alreadyMember = teamMemberRepository.findActiveByTeam(team.getTeamId())
                .stream()
                .anyMatch(member -> leadEmployeeId.equals(member.getEmployeeId())
                        && member.getEffectiveTo() == null);
        if (!alreadyMember) {
            teamMemberRepository.saveAndFlush(new TeamMember(
                    tenantId,
                    team.getTeamId(),
                    leadEmployeeId,
                    TeamMember.ROLE_LEAD,
                    LocalDate.now(),
                    null,
                    actorId));
        }
    }

    Team loadActive(UUID teamId) {
        return teamRepository.findActiveById(teamId)
                .orElseThrow(() -> OrgValidation.notFound("Team"));
    }

    private void validateReferences(TeamRequest request) {
        if (request.divisionId() != null && divisionRepository
                .findActiveById(request.divisionId()).isEmpty()) {
            throw OrgValidation.validationError("Division does not exist in this tenant");
        }
        lookup.requireDepartment(request.departmentId());
        lookup.requireEmployee(request.leadEmployeeId());
        if (request.parentTeamId() != null) {
            loadActive(request.parentTeamId());
        }
    }

    private void validateParent(UUID teamId, UUID parentTeamId) {
        if (parentTeamId == null) {
            return;
        }
        if (parentTeamId.equals(teamId)) {
            throw OrgValidation.validationError("A team cannot be its own parent");
        }
        Team cursor = loadActive(parentTeamId);
        int depth = 0;
        while (cursor != null) {
            if (++depth > MAX_HIERARCHY_DEPTH) {
                throw OrgValidation.validationError(
                        "Team hierarchy exceeds the maximum supported depth");
            }
            if (cursor.getTeamId().equals(teamId)) {
                throw OrgValidation.validationError("Team hierarchy cannot contain a cycle");
            }
            UUID next = cursor.getParentTeamId();
            cursor = next == null ? null : teamRepository.findActiveById(next).orElse(null);
        }
    }

    private Map<UUID, String> teamNames() {
        Map<UUID, String> names = new HashMap<>();
        for (Team team : teamRepository.findAllActive()) {
            names.put(team.getTeamId(), team.getTeamName());
        }
        return names;
    }

    private TeamResponse toResponse(Team team, Map<UUID, String> teamNames) {
        String divisionName = team.getDivisionId() == null ? null
                : divisionRepository.findActiveById(team.getDivisionId())
                        .map(Division::getDivisionName).orElse(null);
        return new TeamResponse(
                team.getTeamId(),
                team.getTeamCode(),
                team.getTeamName(),
                team.getParentTeamId(),
                team.getParentTeamId() == null ? null : teamNames.get(team.getParentTeamId()),
                team.getDivisionId(),
                divisionName,
                team.getDepartmentId(),
                lookup.departmentName(team.getDepartmentId()),
                team.getLeadEmployeeId(),
                lookup.employeeName(team.getLeadEmployeeId()),
                teamMemberRepository.findActiveByTeam(team.getTeamId()).size(),
                team.getDescription(),
                team.isActive(),
                team.getCreatedAt(),
                team.getUpdatedAt());
    }
}
