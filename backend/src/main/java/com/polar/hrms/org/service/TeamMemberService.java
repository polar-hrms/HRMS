package com.polar.hrms.org.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.org.dto.OrgDepthDtos.TeamMemberRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.TeamMemberResponse;
import com.polar.hrms.org.entity.TeamMember;
import com.polar.hrms.org.repository.TeamMemberRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class TeamMemberService {

    private final TeamMemberRepository teamMemberRepository;
    private final TeamService teamService;
    private final OrgDepthLookup lookup;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    public TeamMemberService(TeamMemberRepository teamMemberRepository,
                             TeamService teamService,
                             OrgDepthLookup lookup,
                             TenantAwareTransactionCallback transactionCallback,
                             AuditActor auditActor,
                             AuditService auditService) {
        this.teamMemberRepository = teamMemberRepository;
        this.teamService = teamService;
        this.lookup = lookup;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public List<TeamMemberResponse> list(UUID teamId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            teamService.loadActive(teamId);
            return teamMemberRepository.findActiveByTeam(teamId).stream()
                    .map(this::toResponse).toList();
        });
    }

    public TeamMemberResponse add(UUID teamId, TeamMemberRequest request,
                                  AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String role = normalizeRole(request.role());
        LocalDate from = request.effectiveFrom() == null
                ? LocalDate.now() : request.effectiveFrom();
        if (request.effectiveTo() != null && request.effectiveTo().isBefore(from)) {
            throw OrgValidation.validationError(
                    "effectiveTo cannot be earlier than effectiveFrom");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            teamService.loadActive(teamId);
            lookup.requireEmployee(request.employeeId());
            teamMemberRepository.findOpenMembership(teamId, request.employeeId())
                    .ifPresent(existing -> {
                        throw new BusinessException(HttpStatus.CONFLICT,
                                "TEAM_MEMBER_ALREADY_ACTIVE",
                                "This employee already has an open membership on the team");
                    });
            TeamMember member = new TeamMember(tenantId, teamId, request.employeeId(), role,
                    from, request.effectiveTo(), actorId);
            teamMemberRepository.saveAndFlush(member);
            auditService.record("ORG_TEAM_MEMBER_ADDED", "TEAM_MEMBER",
                    member.getTeamMemberId(),
                    Map.of("teamId", teamId.toString(), "role", role));
            return toResponse(member);
        });
    }

    public void remove(UUID teamId, UUID teamMemberId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        transactionCallback.executeInTenant(tenantId, () -> {
            teamService.loadActive(teamId);
            TeamMember member = teamMemberRepository.findActiveById(teamMemberId)
                    .filter(found -> found.getTeamId().equals(teamId))
                    .orElseThrow(() -> OrgValidation.notFound("Team member"));
            LocalDate today = LocalDate.now();
            member.close(member.getEffectiveFrom().isAfter(today)
                    ? member.getEffectiveFrom() : today, actorId);
            teamMemberRepository.saveAndFlush(member);
            auditService.record("ORG_TEAM_MEMBER_REMOVED", "TEAM_MEMBER", teamMemberId,
                    Map.of("teamId", teamId.toString()));
            return null;
        });
    }

    private String normalizeRole(String value) {
        String role = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!TeamMember.ROLE_LEAD.equals(role) && !TeamMember.ROLE_MEMBER.equals(role)) {
            throw OrgValidation.validationError("Team member role must be LEAD or MEMBER");
        }
        return role;
    }

    private TeamMemberResponse toResponse(TeamMember member) {
        Employee employee = lookup.requireEmployee(member.getEmployeeId());
        return new TeamMemberResponse(
                member.getTeamMemberId(),
                member.getTeamId(),
                member.getEmployeeId(),
                employee.getEmployeeCode(),
                OrgDepthLookup.displayName(employee),
                member.getRole(),
                member.getEffectiveFrom(),
                member.getEffectiveTo());
    }
}
