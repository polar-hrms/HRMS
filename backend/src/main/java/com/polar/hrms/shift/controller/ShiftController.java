package com.polar.hrms.shift.controller;

import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.common.sort.AllowedSort;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.shift.dto.MyShiftResponse;
import com.polar.hrms.shift.dto.ShiftAssignmentResponse;
import com.polar.hrms.shift.dto.ShiftRequest;
import com.polar.hrms.shift.dto.ShiftResponse;
import com.polar.hrms.shift.dto.ShiftStatusUpdateRequest;
import com.polar.hrms.shift.service.ShiftAssignmentService;
import com.polar.hrms.shift.service.ShiftService;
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
@RequestMapping("/api/v1/shifts")
public class ShiftController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "name", "shiftName",
            "code", "shiftCode",
            "start", "startTime",
            "end", "endTime",
            "break", "breakDurationMinutes");

    private final ShiftService shiftService;
    private final ShiftAssignmentService assignmentService;

    public ShiftController(
            ShiftService shiftService,
            ShiftAssignmentService assignmentService) {
        this.shiftService = shiftService;
        this.assignmentService = assignmentService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('SHIFT_READ')")
    public PageResponse<ShiftResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) UUID applicableWorkLocationId,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return shiftService.list(
                principal,
                q,
                active,
                applicableWorkLocationId,
                PageRequest.of(
                        Math.max(page, 0),
                        Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                        AllowedSort.resolve(
                                sort,
                                direction,
                                SORTABLE_FIELDS,
                                Sort.by(Sort.Direction.ASC, "shiftName"))));
    }

    /**
     * Self-service view. The literal path is matched before {@code /{shiftId}}.
     */
    @GetMapping("/me")
    @PreAuthorize("hasAuthority('SHIFT_SELF_READ')")
    public MyShiftResponse myShift(@AuthenticationPrincipal AuthenticatedUser principal) {
        return assignmentService.myShift(principal);
    }

    @GetMapping("/{shiftId}")
    @PreAuthorize("hasAuthority('SHIFT_READ')")
    public ShiftResponse get(
            @PathVariable UUID shiftId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return shiftService.get(shiftId, principal);
    }

    @GetMapping("/{shiftId}/assignments")
    @PreAuthorize("hasAuthority('SHIFT_ASSIGNMENT_READ')")
    public List<ShiftAssignmentResponse> assignments(
            @PathVariable UUID shiftId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return assignmentService.listForShift(shiftId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SHIFT_WRITE')")
    public ShiftResponse create(
            @Valid @RequestBody ShiftRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return shiftService.create(request, principal);
    }

    @PutMapping("/{shiftId}")
    @PreAuthorize("hasAuthority('SHIFT_WRITE')")
    public ShiftResponse update(
            @PathVariable UUID shiftId,
            @Valid @RequestBody ShiftRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return shiftService.update(shiftId, request, principal);
    }

    @PatchMapping("/{shiftId}/status")
    @PreAuthorize("hasAuthority('SHIFT_WRITE')")
    public ShiftResponse updateStatus(
            @PathVariable UUID shiftId,
            @Valid @RequestBody ShiftStatusUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return shiftService.updateStatus(shiftId, request, principal);
    }

    @DeleteMapping("/{shiftId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('SHIFT_WRITE')")
    public void delete(
            @PathVariable UUID shiftId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        shiftService.delete(shiftId, principal);
    }
}
