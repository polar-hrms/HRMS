package com.polar.hrms.org.controller;

import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.common.sort.AllowedSort;
import com.polar.hrms.org.dto.OrgDepthDtos.TeamMemberRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.TeamMemberResponse;
import com.polar.hrms.org.dto.OrgDepthDtos.TeamRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.TeamResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.service.TeamMemberService;
import com.polar.hrms.org.service.TeamService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/org/teams")
public class TeamController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "name", "teamName",
            "code", "teamCode");

    private final TeamService teamService;
    private final TeamMemberService teamMemberService;

    public TeamController(TeamService teamService, TeamMemberService teamMemberService) {
        this.teamService = teamService;
        this.teamMemberService = teamMemberService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ORG_TEAM_READ')")
    public PageResponse<TeamResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return teamService.list(principal, q, departmentId, PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                AllowedSort.resolve(sort, direction, SORTABLE_FIELDS,
                        Sort.by(Sort.Direction.ASC, "teamName"))));
    }

    @GetMapping("/{teamId}")
    @PreAuthorize("hasAuthority('ORG_TEAM_READ')")
    public TeamResponse get(@PathVariable UUID teamId,
                            @AuthenticationPrincipal AuthenticatedUser principal) {
        return teamService.get(teamId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ORG_TEAM_WRITE')")
    public TeamResponse create(@Valid @RequestBody TeamRequest request,
                               @AuthenticationPrincipal AuthenticatedUser principal) {
        return teamService.create(request, principal);
    }

    @PutMapping("/{teamId}")
    @PreAuthorize("hasAuthority('ORG_TEAM_WRITE')")
    public TeamResponse update(@PathVariable UUID teamId,
                               @Valid @RequestBody TeamRequest request,
                               @AuthenticationPrincipal AuthenticatedUser principal) {
        return teamService.update(teamId, request, principal);
    }

    @PatchMapping("/{teamId}/status")
    @PreAuthorize("hasAuthority('ORG_TEAM_WRITE')")
    public TeamResponse updateStatus(@PathVariable UUID teamId,
                                     @Valid @RequestBody OrgStatusUpdateRequest request,
                                     @AuthenticationPrincipal AuthenticatedUser principal) {
        return teamService.updateStatus(teamId, request, principal);
    }

    @DeleteMapping("/{teamId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ORG_TEAM_WRITE')")
    public void delete(@PathVariable UUID teamId,
                       @AuthenticationPrincipal AuthenticatedUser principal) {
        teamService.delete(teamId, principal);
    }

    @GetMapping("/{teamId}/members")
    @PreAuthorize("hasAuthority('ORG_TEAM_READ')")
    public List<TeamMemberResponse> members(@PathVariable UUID teamId,
                                            @AuthenticationPrincipal AuthenticatedUser principal) {
        return teamMemberService.list(teamId, principal);
    }

    @PostMapping("/{teamId}/members")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ORG_TEAM_WRITE')")
    public TeamMemberResponse addMember(@PathVariable UUID teamId,
                                        @Valid @RequestBody TeamMemberRequest request,
                                        @AuthenticationPrincipal AuthenticatedUser principal) {
        return teamMemberService.add(teamId, request, principal);
    }

    @DeleteMapping("/{teamId}/members/{teamMemberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ORG_TEAM_WRITE')")
    public void removeMember(@PathVariable UUID teamId,
                             @PathVariable UUID teamMemberId,
                             @AuthenticationPrincipal AuthenticatedUser principal) {
        teamMemberService.remove(teamId, teamMemberId, principal);
    }
}
