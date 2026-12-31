package com.polar.hrms.att.service;

import com.polar.hrms.att.dto.AttendanceRegularizationCreateRequest;
import com.polar.hrms.att.dto.AttendanceRegularizationResponse;
import com.polar.hrms.att.dto.AttendanceRegularizationReviewRequest;
import com.polar.hrms.att.entity.AttendancePolicy;
import com.polar.hrms.att.entity.AttendanceRecord;
import com.polar.hrms.att.entity.AttendanceRegularizationRequest;
import com.polar.hrms.att.mapper.AttendanceMapper;
import com.polar.hrms.att.repository.AttendanceRegularizationRequestRepository;
import com.polar.hrms.att.validation.AttendanceValidation;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.notif.service.WorkflowNotifier;
import org.springframework.beans.factory.annotation.Autowired;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class AttendanceRegularizationService {

    private final AttendanceRegularizationRequestRepository requestRepository;
    private final EmployeeRepository employeeRepository;
    private final AttendanceRecordService recordService;
    private final AttendancePeriodLockService periodLockService;
    private final AttendanceCalculationService calculation;
    private final AttendanceAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    @Autowired
    private WorkflowNotifier workflowNotifier;

    public AttendanceRegularizationService(
            AttendanceRegularizationRequestRepository requestRepository,
            EmployeeRepository employeeRepository,
            AttendanceRecordService recordService,
            AttendancePeriodLockService periodLockService,
            AttendanceCalculationService calculation,
            AttendanceAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService) {
        this.requestRepository = requestRepository;
        this.employeeRepository = employeeRepository;
        this.recordService = recordService;
        this.periodLockService = periodLockService;
        this.calculation = calculation;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public AttendanceRegularizationResponse create(
            AttendanceRegularizationCreateRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee self = accessGuard.requireSelf(principal);
            LocalDate today = calculation.tenantToday(tenantId);
            LocalDate attendanceDate = request.attendanceDate();
            if (attendanceDate.isAfter(today)) {
                throw AttendanceValidation.futureDate();
            }
            AttendancePolicy policy = calculation.requirePolicy(tenantId);
            LocalDate earliest = today.minusDays(policy.getMaxRegularizationDaysBack());
            if (attendanceDate.isBefore(earliest)) {
                throw AttendanceValidation.regularizationWindow(
                        policy.getMaxRegularizationDaysBack());
            }
            if (periodLockService.isLocked(attendanceDate)) {
                throw AttendanceValidation.periodLocked(attendanceDate);
            }
            if (request.requestedCheckIn() == null && request.requestedCheckOut() == null) {
                throw AttendanceValidation.validationError(
                        "At least one requested check-in or check-out time is required");
            }
            if (request.requestedCheckIn() != null
                    && request.requestedCheckOut() != null
                    && !request.requestedCheckOut().isAfter(request.requestedCheckIn())) {
                throw AttendanceValidation.validationError(
                        "Requested check-out must be after requested check-in");
            }
            if (requestRepository.existsPending(self.getEmployeeId(), attendanceDate)) {
                throw AttendanceValidation.pendingRegularization();
            }

            ZoneId zone = calculation.tenantZone(tenantId);
            AttendanceRegularizationRequest saved = requestRepository.saveAndFlush(
                    new AttendanceRegularizationRequest(
                            tenantId,
                            self.getEmployeeId(),
                            attendanceDate,
                            toInstant(request.requestedCheckIn(), zone),
                            toInstant(request.requestedCheckOut(), zone),
                            AttendanceValidation.requireReason(request.reason()),
                            actorId));
            // WF-ATT-002: submit is an audit-worthy transition.
            auditService.record(
                    "ATTENDANCE_REGULARIZATION_SUBMITTED",
                    "ATTENDANCE_REGULARIZATION",
                    saved.getRegularizationRequestId(),
                    Map.of(
                            "employeeId", self.getEmployeeId(),
                            "attendanceDate", attendanceDate));
            // WF-ATT-005: notify reviewers across the tenant visibility chain.
            workflowNotifier.notifyManagersAndHr(tenantId, self.getEmployeeId(),
                    "ATTENDANCE_REGULARIZATION_PENDING", "ATTENDANCE_REGULARIZATION",
                    saved.getRegularizationRequestId(), "/attendance/regularization/review",
                    Map.of(
                            "employeeName", fullName(self),
                            "attendanceDate", attendanceDate.toString()));
            return AttendanceMapper.toResponse(saved, self);
        });
    }

    /**
     * Self-service list. Submitting own requests implies the ability to see
     * one's own submission history, so this is reachable with either the
     * self-create permission or the tenant/team review-read permission.
     */
    public List<AttendanceRegularizationResponse> mine(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee self = accessGuard.requireSelf(principal);
            return requestRepository.findForEmployee(self.getEmployeeId()).stream()
                    .map(request -> AttendanceMapper.toResponse(request, self))
                    .toList();
        });
    }

    public PageResponse<AttendanceRegularizationResponse> list(
            String status,
            UUID employeeId,
            LocalDate from,
            LocalDate to,
            Pageable pageable,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String normalizedStatus = normalizeStatus(status);
        if (from != null && to != null) {
            AttendanceValidation.validateRange(from, to);
        }

        return transactionCallback.executeInTenant(tenantId, () -> {
            Set<UUID> visibleEmployees = accessGuard.regularizationEmployeeIds(principal);
            if (employeeId != null && visibleEmployees != null
                    && !visibleEmployees.contains(employeeId)) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN",
                        "You do not have permission to view this employee's regularization requests");
            }
            Page<AttendanceRegularizationRequest> page;
            if (visibleEmployees == null) {
                page = requestRepository.searchTenant(
                        normalizedStatus, employeeId, from, to, pageable);
            } else if (visibleEmployees.isEmpty()) {
                page = new PageImpl<>(List.of(), pageable, 0);
            } else {
                page = requestRepository.searchScoped(
                        normalizedStatus,
                        employeeId,
                        from,
                        to,
                        visibleEmployees,
                        pageable);
            }

            Map<UUID, Employee> employees = employeeMap(page.getContent());
            List<AttendanceRegularizationResponse> content = page.getContent().stream()
                    .map(request -> AttendanceMapper.toResponse(
                            request, employees.get(request.getEmployeeId())))
                    .toList();
            return PageResponse.of(page, content);
        });
    }

    public AttendanceRegularizationResponse get(
            UUID requestId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            AttendanceRegularizationRequest request = loadRequest(requestId);
            Employee employee = loadEmployee(request.getEmployeeId());
            accessGuard.requireRegularizationRead(employee, principal);
            return AttendanceMapper.toResponse(request, employee);
        });
    }

    public AttendanceRegularizationResponse approve(
            UUID requestId,
            AttendanceRegularizationReviewRequest reviewRequest,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String reviewRemarks = AttendanceValidation.normalizeOptional(
                reviewRequest == null ? null : reviewRequest.reviewRemarks());

        return transactionCallback.executeInTenant(tenantId, () -> {
            AttendanceRegularizationRequest request =
                    requestRepository.findActiveByIdForUpdate(requestId)
                            .orElseThrow(() -> AttendanceValidation.notFound(
                                    "Attendance regularization request"));
            if (!AttendanceRegularizationRequest.STATUS_PENDING.equals(
                    request.getRequestStatus())) {
                throw AttendanceValidation.regularizationNotPending();
            }
            Employee employee = loadEmployee(request.getEmployeeId());
            accessGuard.requireRegularizationReview(employee, principal);
            if (periodLockService.isLocked(request.getAttendanceDate())) {
                throw AttendanceValidation.periodLocked(request.getAttendanceDate());
            }

            AttendanceRecord record = recordService.applyRegularization(
                    tenantId,
                    employee,
                    request.getAttendanceDate(),
                    request.getRequestedCheckInAt(),
                    request.getRequestedCheckOutAt(),
                    actorId,
                    reviewRemarks == null ? request.getReason() : reviewRemarks);
            request.approve(record.getAttendanceId(), actorId, reviewRemarks, actorId);
            AttendanceRegularizationRequest saved = requestRepository.saveAndFlush(request);
            auditService.record(
                    "ATTENDANCE_REGULARIZATION_APPROVED",
                    "ATTENDANCE_REGULARIZATION",
                    saved.getRegularizationRequestId(),
                    Map.of(
                            "employeeId", employee.getEmployeeId(),
                            "attendanceId", record.getAttendanceId(),
                            "attendanceDate", record.getAttendanceDate()));
            workflowNotifier.notifyEmployee(tenantId, employee.getEmployeeId(),
                    "ATTENDANCE_REGULARIZATION_APPROVED", "ATTENDANCE_REGULARIZATION",
                    saved.getRegularizationRequestId(), "/attendance/regularization",
                    Map.of(
                            "employeeName", fullName(employee),
                            "attendanceDate", saved.getAttendanceDate().toString()));
            return AttendanceMapper.toResponse(saved, employee);
        });
    }

    public AttendanceRegularizationResponse reject(
            UUID requestId,
            AttendanceRegularizationReviewRequest reviewRequest,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String reviewRemarks = AttendanceValidation.normalizeOptional(
                reviewRequest == null ? null : reviewRequest.reviewRemarks());

        return transactionCallback.executeInTenant(tenantId, () -> {
            AttendanceRegularizationRequest request =
                    requestRepository.findActiveByIdForUpdate(requestId)
                            .orElseThrow(() -> AttendanceValidation.notFound(
                                    "Attendance regularization request"));
            if (!AttendanceRegularizationRequest.STATUS_PENDING.equals(
                    request.getRequestStatus())) {
                throw AttendanceValidation.regularizationNotPending();
            }
            Employee employee = loadEmployee(request.getEmployeeId());
            accessGuard.requireRegularizationReview(employee, principal);
            request.reject(actorId, reviewRemarks, actorId);
            AttendanceRegularizationRequest saved = requestRepository.saveAndFlush(request);
            auditService.record(
                    "ATTENDANCE_REGULARIZATION_REJECTED",
                    "ATTENDANCE_REGULARIZATION",
                    saved.getRegularizationRequestId(),
                    Map.of(
                            "employeeId", employee.getEmployeeId(),
                            "attendanceDate", request.getAttendanceDate()));
            workflowNotifier.notifyEmployee(tenantId, employee.getEmployeeId(),
                    "ATTENDANCE_REGULARIZATION_REJECTED", "ATTENDANCE_REGULARIZATION",
                    saved.getRegularizationRequestId(), "/attendance/regularization",
                    Map.of(
                            "employeeName", fullName(employee),
                            "attendanceDate", saved.getAttendanceDate().toString(),
                            "reason", reviewRemarks == null ? "" : reviewRemarks));
            return AttendanceMapper.toResponse(saved, employee);
        });
    }

    /**
     * Employee withdrawal of a pending request. The ownership check is an
     * object-level self check through the authenticated email (D-25). The
     * request row is its own audit trail, so this deliberately writes no
     * attendance history and leaves the attendance record untouched.
     */
    public AttendanceRegularizationResponse cancel(
            UUID requestId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            AttendanceRegularizationRequest request =
                    requestRepository.findActiveByIdForUpdate(requestId)
                            .orElseThrow(() -> AttendanceValidation.notFound(
                                    "Attendance regularization request"));
            if (!AttendanceRegularizationRequest.STATUS_PENDING.equals(
                    request.getRequestStatus())) {
                throw AttendanceValidation.regularizationNotPending();
            }
            Employee self = accessGuard.requireSelf(principal);
            if (!self.getEmployeeId().equals(request.getEmployeeId())) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN",
                        "You can only cancel your own regularization requests");
            }
            if (periodLockService.isLocked(request.getAttendanceDate())) {
                throw AttendanceValidation.periodLocked(request.getAttendanceDate());
            }
            request.cancel(actorId);
            AttendanceRegularizationRequest saved = requestRepository.saveAndFlush(request);
            auditService.record(
                    "ATTENDANCE_REGULARIZATION_CANCELLED",
                    "ATTENDANCE_REGULARIZATION",
                    saved.getRegularizationRequestId(),
                    Map.of(
                            "employeeId", self.getEmployeeId(),
                            "attendanceDate", saved.getAttendanceDate()));
            workflowNotifier.notifyManagersAndHr(tenantId, self.getEmployeeId(),
                    "ATTENDANCE_REGULARIZATION_CANCELLED", "ATTENDANCE_REGULARIZATION",
                    saved.getRegularizationRequestId(), "/attendance/regularization/review",
                    Map.of(
                            "employeeName", fullName(self),
                            "attendanceDate", saved.getAttendanceDate().toString()));
            return AttendanceMapper.toResponse(saved, self);
        });
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase();
        if (!AttendanceValidation.REGULARIZATION_STATUSES.contains(normalized)) {
            throw AttendanceValidation.validationError(
                    "Regularization status is not supported: " + status);
        }
        return normalized;
    }

    private AttendanceRegularizationRequest loadRequest(UUID requestId) {
        return requestRepository.findActiveById(requestId)
                .orElseThrow(() -> AttendanceValidation.notFound(
                        "Attendance regularization request"));
    }

    private Employee loadEmployee(UUID employeeId) {
        return employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> AttendanceValidation.employeeNotFound(employeeId));
    }

    private Map<UUID, Employee> employeeMap(
            List<AttendanceRegularizationRequest> requests) {
        Set<UUID> ids = new HashSet<>();
        for (AttendanceRegularizationRequest request : requests) {
            ids.add(request.getEmployeeId());
        }
        Map<UUID, Employee> employees = new HashMap<>();
        if (!ids.isEmpty()) {
            for (Employee employee : employeeRepository.findActiveByIds(ids)) {
                employees.put(employee.getEmployeeId(), employee);
            }
        }
        return employees;
    }

    private String fullName(Employee employee) {
        StringBuilder name = new StringBuilder(employee.getFirstName());
        if (employee.getLastName() != null && !employee.getLastName().isBlank()) {
            name.append(' ').append(employee.getLastName());
        }
        return name.toString().trim();
    }

    private Instant toInstant(LocalDateTime value, ZoneId zone) {
        return value == null ? null : value.atZone(zone).toInstant();
    }
}
