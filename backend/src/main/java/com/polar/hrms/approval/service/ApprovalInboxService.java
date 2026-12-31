package com.polar.hrms.approval.service;

import com.polar.hrms.approval.dto.ApprovalInboxDtos.ApprovalCounts;
import com.polar.hrms.approval.dto.ApprovalInboxDtos.ApprovalInboxItem;
import com.polar.hrms.approval.dto.ApprovalInboxDtos.ApprovalInboxResponse;
import com.polar.hrms.att.entity.AttendanceRegularizationRequest;
import com.polar.hrms.att.entity.OvertimeEntry;
import com.polar.hrms.att.repository.AttendanceRegularizationRequestRepository;
import com.polar.hrms.att.repository.OvertimeEntryRepository;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.lev.entity.LeaveRequest;
import com.polar.hrms.lev.entity.LeaveType;
import com.polar.hrms.lev.repository.LeaveRequestRepository;
import com.polar.hrms.lev.repository.LeaveTypeRepository;
import com.polar.hrms.org.service.TeamLeadLookup;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.shift.entity.ShiftSwapRequest;
import com.polar.hrms.shift.repository.ShiftSwapRequestRepository;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * GAP-M8-02: one pending-approvals inbox across leave, attendance
 * regularization, overtime and shift swaps. Each source keeps its own review
 * permission and manager team scope.
 */
@Service
public class ApprovalInboxService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_ITEMS = 1000;
    private static final LocalDate WIDE_FROM = LocalDate.of(2000, 1, 1);
    private static final LocalDate WIDE_TO = LocalDate.of(2100, 12, 31);

    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final AttendanceRegularizationRequestRepository regularizationRepository;
    private final OvertimeEntryRepository overtimeRepository;
    private final ShiftSwapRequestRepository swapRepository;
    private final EmployeeRepository employeeRepository;
    private final TeamLeadLookup teamLeadLookup;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;

    public ApprovalInboxService(
            LeaveRequestRepository leaveRequestRepository,
            LeaveTypeRepository leaveTypeRepository,
            AttendanceRegularizationRequestRepository regularizationRepository,
            OvertimeEntryRepository overtimeRepository,
            ShiftSwapRequestRepository swapRepository,
            EmployeeRepository employeeRepository,
            TeamLeadLookup teamLeadLookup,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor) {
        this.leaveRequestRepository = leaveRequestRepository;
        this.leaveTypeRepository = leaveTypeRepository;
        this.regularizationRepository = regularizationRepository;
        this.overtimeRepository = overtimeRepository;
        this.swapRepository = swapRepository;
        this.employeeRepository = employeeRepository;
        this.teamLeadLookup = teamLeadLookup;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
    }

    public ApprovalInboxResponse pending(
            String type,
            int page,
            int size,
            String sort,
            String direction,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String typeFilter = normalizeType(type);
        String sortKey = normalizeSort(sort);
        boolean ascending = normalizeDirection(direction);
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return transactionCallback.executeInTenant(tenantId, () -> {
            boolean leaveApprove = has(principal, "LEAVE_REQUEST_APPROVE");
            boolean regReview = has(principal, "ATTENDANCE_REGULARIZATION_REVIEW");
            boolean otReview = has(principal, "ATTENDANCE_WRITE") || regReview;
            boolean swapReview = has(principal, "SHIFT_SWAP_REVIEW");
            if (!leaveApprove && !regReview && !otReview && !swapReview) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                        "You do not have permission to review any approvals");
            }
            Employee self = employeeRepository.findActiveByTenantUserId(principal.userId())
                    .or(() -> employeeRepository.findActiveByOfficialEmail(principal.email()))
                    .orElse(null);
            UUID selfId = self == null ? null : self.getEmployeeId();
            Set<UUID> managed = null;
            List<ApprovalInboxItem> items = new ArrayList<>();
            Set<UUID> employeeIds = new HashSet<>();

            if (leaveApprove) {
                boolean tenantWide = has(principal, "LEAVE_REQUEST_READ");
                if (!tenantWide && managed == null) {
                    managed = managedIds(tenantId, self);
                }
                Map<UUID, LeaveType> types = new HashMap<>();
                for (LeaveRequest request : leaveRequestRepository
                        .findByRequestStatusAndIsDeletedFalse(LeaveRequest.STATUS_PENDING)) {
                    if (Objects.equals(selfId, request.getEmployeeId())) {
                        continue;
                    }
                    if (!tenantWide && (managed == null
                            || !managed.contains(request.getEmployeeId()))) {
                        continue;
                    }
                    LeaveType leaveType = types.computeIfAbsent(
                            request.getLeaveTypeId(),
                            key -> leaveTypeRepository.findActiveById(key).orElse(null));
                    employeeIds.add(request.getEmployeeId());
                    String typeName = leaveType == null
                            ? "Leave" : leaveType.getLeaveTypeName();
                    items.add(new ApprovalInboxItem(
                            "LEAVE",
                            request.getLeaveRequestId(),
                            request.getEmployeeId(),
                            null,
                            null,
                            "Leave request",
                            typeName + " - " + request.getTotalDays() + " day(s)",
                            request.getStartDate(),
                            request.getEndDate(),
                            request.getRequestStatus(),
                            request.getAppliedAt(),
                            "/dashboard/leave/approvals"));
                }
            }

            if (regReview) {
                boolean tenantWide = has(principal, "ATTENDANCE_READ");
                if (!tenantWide && managed == null) {
                    managed = managedIds(tenantId, self);
                }
                List<AttendanceRegularizationRequest> rows = regularizationRepository
                        .searchTenant("PENDING", null, null, null,
                                org.springframework.data.domain.PageRequest.of(0, MAX_ITEMS))
                        .getContent();
                for (AttendanceRegularizationRequest request : rows) {
                    if (Objects.equals(selfId, request.getEmployeeId())) {
                        continue;
                    }
                    if (!tenantWide && (managed == null
                            || !managed.contains(request.getEmployeeId()))) {
                        continue;
                    }
                    employeeIds.add(request.getEmployeeId());
                    items.add(new ApprovalInboxItem(
                            "REGULARIZATION",
                            request.getRegularizationRequestId(),
                            request.getEmployeeId(),
                            null,
                            null,
                            "Attendance regularization",
                            request.getReason(),
                            request.getAttendanceDate(),
                            request.getAttendanceDate(),
                            request.getRequestStatus(),
                            request.getCreatedAt(),
                            "/dashboard/attendance/regularization/review"));
                }
            }

            if (otReview) {
                boolean tenantWide = has(principal, "ATTENDANCE_WRITE");
                if (!tenantWide && managed == null) {
                    managed = managedIds(tenantId, self);
                }
                for (OvertimeEntry entry : overtimeRepository.search(
                        null, WIDE_FROM, WIDE_TO, OvertimeEntry.STATUS_PENDING)) {
                    if (Objects.equals(selfId, entry.getEmployeeId())) {
                        continue;
                    }
                    if (!tenantWide && (managed == null
                            || !managed.contains(entry.getEmployeeId()))) {
                        continue;
                    }
                    employeeIds.add(entry.getEmployeeId());
                    items.add(new ApprovalInboxItem(
                            "OVERTIME",
                            entry.getOvertimeEntryId(),
                            entry.getEmployeeId(),
                            null,
                            null,
                            "Overtime approval",
                            entry.getOtMinutes() + " minutes (" + entry.getOtType() + ")",
                            entry.getAttendanceDate(),
                            entry.getAttendanceDate(),
                            entry.getApprovalStatus(),
                            entry.getCalculatedAt(),
                            "/dashboard/attendance/overtime"));
                }
            }

            if (swapReview) {
                boolean tenantWide = has(principal, "SHIFT_ASSIGNMENT_WRITE");
                if (!tenantWide && managed == null) {
                    managed = managedIds(tenantId, self);
                }
                for (ShiftSwapRequest swap : swapRepository.search(
                        ShiftSwapRequest.STATUS_PENDING, null)) {
                    UUID requesterId = swap.getRequesterId();
                    UUID targetId = swap.getTargetEmployeeId();
                    if (Objects.equals(selfId, requesterId)
                            || Objects.equals(selfId, targetId)) {
                        continue;
                    }
                    if (!tenantWide && (managed == null
                            || (!managed.contains(requesterId)
                                && !managed.contains(targetId)))) {
                        continue;
                    }
                    employeeIds.add(requesterId);
                    employeeIds.add(targetId);
                    items.add(new ApprovalInboxItem(
                            "SHIFT_SWAP",
                            swap.getSwapRequestId(),
                            requesterId,
                            null,
                            null,
                            "Shift swap",
                            swap.getReason(),
                            swap.getSwapDate(),
                            swap.getSwapDate(),
                            swap.getRequestStatus(),
                            swap.getRequestedAt(),
                            "/dashboard/shifts/swap"));
                }
            }

            Map<UUID, Employee> employees = new HashMap<>();
            for (Employee employee : employeeRepository.findAllById(employeeIds)) {
                employees.put(employee.getEmployeeId(), employee);
            }
            List<ApprovalInboxItem> enriched = new ArrayList<>(items.size());
            for (ApprovalInboxItem item : items) {
                Employee employee = employees.get(item.employeeId());
                enriched.add(new ApprovalInboxItem(
                        item.type(),
                        item.recordId(),
                        item.employeeId(),
                        employee == null ? null : employee.getEmployeeCode(),
                        employeeName(employee),
                        item.title(),
                        item.summary(),
                        item.fromDate(),
                        item.toDate(),
                        item.status(),
                        item.submittedAt(),
                        item.deepLink()));
            }

            long leaveCount = enriched.stream().filter(i -> "LEAVE".equals(i.type())).count();
            long regCount = enriched.stream()
                    .filter(i -> "REGULARIZATION".equals(i.type())).count();
            long otCount = enriched.stream().filter(i -> "OVERTIME".equals(i.type())).count();
            long swapCount = enriched.stream()
                    .filter(i -> "SHIFT_SWAP".equals(i.type())).count();
            ApprovalCounts counts = new ApprovalCounts(
                    leaveCount, regCount, otCount, swapCount, enriched.size());

            List<ApprovalInboxItem> filtered = typeFilter == null
                    ? enriched
                    : enriched.stream().filter(i -> typeFilter.equals(i.type())).toList();
            List<ApprovalInboxItem> sorted = new ArrayList<>(filtered);
            sorted.sort(comparator(sortKey, ascending));
            long total = sorted.size();
            int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / safeSize);
            int start = Math.min(safePage * safeSize, sorted.size());
            int end = Math.min(start + safeSize, sorted.size());
            return new ApprovalInboxResponse(
                    sorted.subList(start, end), total, safePage, safeSize, totalPages, counts);
        });
    }

    private Set<UUID> managedIds(UUID tenantId, Employee self) {
        if (self == null) {
            return Set.of();
        }
        Set<UUID> ids = new HashSet<>(
                employeeRepository.findReportIdsRecursive(self.getEmployeeId()));
        ids.addAll(teamLeadLookup.ledMemberIds(tenantId, self.getEmployeeId()));
        return ids;
    }

    private Comparator<ApprovalInboxItem> comparator(String sortKey, boolean ascending) {
        Comparator<ApprovalInboxItem> comparator = switch (sortKey) {
            case "type" -> Comparator.comparing(
                    ApprovalInboxItem::type,
                    Comparator.nullsLast(String::compareToIgnoreCase));
            case "employeeName" -> Comparator.comparing(
                    ApprovalInboxItem::employeeName,
                    Comparator.nullsLast(String::compareToIgnoreCase));
            case "date" -> Comparator.comparing(
                    ApprovalInboxItem::fromDate, Comparator.nullsLast(LocalDate::compareTo));
            default -> Comparator.comparing(
                    ApprovalInboxItem::submittedAt, Comparator.nullsLast(Instant::compareTo));
        };
        return ascending ? comparator : comparator.reversed();
    }

    private String normalizeType(String type) {
        if (type == null || type.isBlank()) {
            return null;
        }
        String normalized = type.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("LEAVE", "REGULARIZATION", "OVERTIME", "SHIFT_SWAP").contains(normalized)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Type must be LEAVE, REGULARIZATION, OVERTIME or SHIFT_SWAP");
        }
        return normalized;
    }

    private String normalizeSort(String sort) {
        if (sort == null || sort.isBlank()) {
            return "submittedAt";
        }
        String normalized = sort.trim();
        if (!Set.of("submittedAt", "type", "employeeName", "date").contains(normalized)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Sort must be submittedAt, type, employeeName or date");
        }
        return normalized;
    }

    private boolean normalizeDirection(String direction) {
        if (direction == null || direction.isBlank()) {
            return false;
        }
        String normalized = direction.trim().toLowerCase(Locale.ROOT);
        if ("asc".equals(normalized)) {
            return true;
        }
        if ("desc".equals(normalized)) {
            return false;
        }
        throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                "Direction must be asc or desc");
    }

    private boolean has(AuthenticatedUser principal, String authority) {
        return principal != null && principal.permissions() != null
                && principal.permissions().contains(authority);
    }

    private String employeeName(Employee employee) {
        if (employee == null) {
            return "";
        }
        String first = employee.getFirstName() == null ? "" : employee.getFirstName();
        String last = employee.getLastName() == null ? "" : employee.getLastName();
        return (first + " " + last).trim();
    }
}
