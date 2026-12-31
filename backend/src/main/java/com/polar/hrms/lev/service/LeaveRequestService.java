package com.polar.hrms.lev.service;

import com.polar.hrms.att.repository.AttendanceRecordRepository;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.notif.service.WorkflowNotifier;
import org.springframework.beans.factory.annotation.Autowired;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.lev.config.LeaveProperties;
import com.polar.hrms.lev.dto.LeaveApplyRequest;
import com.polar.hrms.lev.dto.LeaveApprovalResponse;
import com.polar.hrms.lev.dto.LeaveCancelRequest;
import com.polar.hrms.lev.dto.LeaveRequestDetailResponse;
import com.polar.hrms.lev.dto.LeaveRequestPreviewResponse;
import com.polar.hrms.lev.dto.LeaveRequestResponse;
import com.polar.hrms.lev.dto.LeaveReviewRequest;
import com.polar.hrms.lev.entity.LeaveApproval;
import com.polar.hrms.lev.entity.LeaveApprovalStage;
import com.polar.hrms.lev.entity.LeaveApprovalWorkflow;
import com.polar.hrms.lev.entity.LeaveBalance;
import com.polar.hrms.lev.entity.LeavePolicy;
import com.polar.hrms.lev.entity.LeaveRequest;
import com.polar.hrms.lev.entity.LeaveType;
import com.polar.hrms.lev.mapper.LeaveMapper;
import com.polar.hrms.lev.repository.LeaveApprovalRepository;
import com.polar.hrms.lev.repository.LeaveBalanceRepository;
import com.polar.hrms.lev.repository.LeaveRequestRepository;
import com.polar.hrms.lev.repository.LeaveTypeRepository;
import com.polar.hrms.lev.validation.LeaveValidation;
import com.polar.hrms.observability.HrmsMetrics;
import com.polar.hrms.org.service.TeamLeadLookup;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class LeaveRequestService {

    private static final BigDecimal HALF_DAY = new BigDecimal("0.50");
    private static final UUID SYSTEM_ACTOR =
            UUID.fromString("00000000-0000-0000-0000-000000000000");

    private final LeaveRequestRepository requestRepository;
    private final LeaveTypeRepository typeRepository;
    private final LeaveBalanceRepository balanceRepository;
    private final LeaveApprovalRepository approvalRepository;
    private final EmployeeRepository employeeRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final LeavePolicyService policyService;
    private final LeaveWorkflowService workflowService;
    private final LeaveWorkingDayService workingDayService;
    private final LeaveAttendanceSyncService attendanceSyncService;
    private final LeaveBalanceService balanceService;
    private final LeaveAccessGuard accessGuard;
    private final LeaveProperties properties;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    @Autowired
    private WorkflowNotifier workflowNotifier;
    @Autowired
    private TeamLeadLookup teamLeadLookup;
    @Autowired
    private LeaveDelegationService delegationService;
    private final HrmsMetrics metrics;

    public LeaveRequestService(
            LeaveRequestRepository requestRepository,
            LeaveTypeRepository typeRepository,
            LeaveBalanceRepository balanceRepository,
            LeaveApprovalRepository approvalRepository,
            EmployeeRepository employeeRepository,
            AttendanceRecordRepository attendanceRecordRepository,
            LeavePolicyService policyService,
            LeaveWorkflowService workflowService,
            LeaveWorkingDayService workingDayService,
            LeaveAttendanceSyncService attendanceSyncService,
            LeaveBalanceService balanceService,
            LeaveAccessGuard accessGuard,
            LeaveProperties properties,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            HrmsMetrics metrics) {
        this.requestRepository = requestRepository;
        this.typeRepository = typeRepository;
        this.balanceRepository = balanceRepository;
        this.approvalRepository = approvalRepository;
        this.employeeRepository = employeeRepository;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.policyService = policyService;
        this.workflowService = workflowService;
        this.workingDayService = workingDayService;
        this.attendanceSyncService = attendanceSyncService;
        this.balanceService = balanceService;
        this.accessGuard = accessGuard;
        this.properties = properties;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.metrics = metrics;
    }

    public LeaveRequestDetailResponse apply(
            LeaveApplyRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String reason = LeaveValidation.requireReason(request.reason());

        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee self = accessGuard.requireSelf(principal);
            LeaveType type = requireActiveType(request.leaveTypeId());
            Plan plan = plan(
                    tenantId,
                    self,
                    type,
                    request.startDate(),
                    request.endDate(),
                    Boolean.TRUE.equals(request.halfDay()),
                    request.halfDaySide());

            if (attendanceRecordRepository.existsStampInRange(
                    self.getEmployeeId(), plan.startDate(), plan.endDate())) {
                throw LeaveValidation.attendanceConflict();
            }
            attendanceSyncService.ensurePeriodsOpen(plan.workingDates());
            if (requestRepository.existsOverlapping(
                    self.getEmployeeId(), plan.startDate(), plan.endDate(), null)) {
                throw LeaveValidation.requestOverlap();
            }

            LeaveBalance balance = balanceRepository.findActiveByKey(
                    self.getEmployeeId(),
                    type.getLeaveTypeId(),
                    plan.startDate().getYear()).orElse(null);
            if (balance != null
                    && !plan.policy().isAllowsNegativeBalance()
                    && balance.getBalanceDays().compareTo(plan.totalDays()) < 0) {
                throw LeaveValidation.insufficientBalance(
                        balance.getBalanceDays(), plan.totalDays());
            }

            LeaveApprovalWorkflow workflow = workflowService.ensureDefaultWorkflow(
                    tenantId, plan.policy(), actorId);
            List<LeaveApprovalStage> stages = workflowService.stagesFor(
                    workflow.getWorkflowId());
            // WF-LEAVE-003: skip a first stage that has no resolvable approver;
            // HR still receives the pending notice when no stage resolves.
            int firstStageOrder = resolveInitialStageOrder(tenantId, self, stages);

            LeaveRequest entity = new LeaveRequest(
                    tenantId,
                    self.getEmployeeId(),
                    type.getLeaveTypeId(),
                    plan.startDate(),
                    plan.endDate(),
                    plan.halfDay(),
                    plan.halfDaySide(),
                    plan.totalDays(),
                    reason,
                    actorId);
            entity.assignWorkflow(
                    workflow.getWorkflowId(), firstStageOrder, actorId);
            try {
                LeaveRequest saved = requestRepository.saveAndFlush(entity);
                auditService.record("LEAVE_APPLIED", "LEAVE_REQUEST",
                        saved.getLeaveRequestId(),
                        Map.of(
                                "employeeId", self.getEmployeeId(),
                                "leaveTypeId", type.getLeaveTypeId(),
                                "totalDays", saved.getTotalDays()));
                // WF-LEAVE-001/002: notify the applicant and the reviewers in the
                // same transaction as the request insert.
                workflowNotifier.notifyEmployee(tenantId, self.getEmployeeId(),
                        "LEAVE_SUBMITTED", "LEAVE_REQUEST", saved.getLeaveRequestId(),
                        "/leave/my", Map.of(
                                "startDate", saved.getStartDate().toString(),
                                "endDate", saved.getEndDate().toString()));
                workflowNotifier.notifyReviewers(tenantId, self.getEmployeeId(),
                        "LEAVE_APPROVAL_PENDING", "LEAVE_REQUEST", saved.getLeaveRequestId(),
                        "/leave/approvals", Map.of(
                                "employeeName", employeeName(self.getEmployeeId()),
                                "startDate", saved.getStartDate().toString(),
                                "endDate", saved.getEndDate().toString()));
                return detail(saved, self, type, principal);
            } catch (DataIntegrityViolationException exception) {
                if (LeaveValidation.isExclusionViolation(exception)
                        || LeaveValidation.isUniqueViolation(exception)) {
                    throw LeaveValidation.requestOverlap();
                }
                throw exception;
            }
        });
    }

    /**
     * Read-only calculation used by the application form. It deliberately does
     * not check attendance or period locks because nothing is being written.
     */
    public LeaveRequestPreviewResponse preview(
            UUID leaveTypeId,
            LocalDate startDate,
            LocalDate endDate,
            boolean halfDay,
            String halfDaySide,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee self = accessGuard.requireSelf(principal);
            LeaveType type = requireActiveType(leaveTypeId);
            Plan plan = plan(
                    tenantId,
                    self,
                    type,
                    startDate,
                    endDate,
                    halfDay,
                    halfDaySide);
            return new LeaveRequestPreviewResponse(
                    type.getLeaveTypeId(),
                    plan.startDate(),
                    plan.endDate(),
                    plan.halfDay(),
                    plan.halfDaySide(),
                    plan.totalDays(),
                    plan.workingDates());
        });
    }

    public PageResponse<LeaveRequestResponse> list(
            String status,
            UUID employeeId,
            UUID leaveTypeId,
            LocalDate from,
            LocalDate to,
            Pageable pageable,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String normalizedStatus = LeaveValidation.normalizeStatus(status);
        if (from != null && to != null && from.isAfter(to)) {
            throw LeaveValidation.validationError(
                    "The from date must be on or before the to date");
        }

        return transactionCallback.executeInTenant(tenantId, () -> {
            Page<LeaveRequest> page;
            if (employeeId != null) {
                Employee target = loadEmployee(employeeId);
                accessGuard.requireRequestRead(target, principal);
                page = requestRepository.searchTenant(
                        normalizedStatus, employeeId, leaveTypeId, from, to, pageable);
            } else if (accessGuard.hasAuthority(LeaveAccessGuard.REQUEST_READ)) {
                page = requestRepository.searchTenant(
                        normalizedStatus, null, leaveTypeId, from, to, pageable);
            } else if (accessGuard.hasAuthority(LeaveAccessGuard.REQUEST_TEAM_READ)
                    || accessGuard.hasAuthority(LeaveAccessGuard.REQUEST_APPROVE)) {
                Set<UUID> reports = new HashSet<>();
                if (accessGuard.hasAuthority(LeaveAccessGuard.REQUEST_TEAM_READ)) {
                    Set<UUID> scoped = accessGuard.requestEmployeeIds(principal);
                    if (scoped != null) {
                        reports.addAll(scoped);
                    }
                }
                Employee self = accessGuard.requireSelf(principal);
                reports.addAll(delegationService.delegatedEmployeeIds(
                        self.getEmployeeId(), tenantId,
                        workingDayService.tenantToday(tenantId)));
                if (reports.isEmpty()) {
                    page = new PageImpl<>(List.of(), pageable, 0);
                } else {
                    page = requestRepository.searchScoped(
                            reports,
                            normalizedStatus,
                            null,
                            leaveTypeId,
                            from,
                            to,
                            pageable);
                }
            } else {
                Employee self = accessGuard.requireSelf(principal);
                page = requestRepository.searchTenant(
                        normalizedStatus,
                        self.getEmployeeId(),
                        leaveTypeId,
                        from,
                        to,
                        pageable);
            }

            Map<UUID, Employee> employees = employeeMap(page.getContent());
            Map<UUID, LeaveType> types = typeMap(page.getContent());
            List<LeaveRequestResponse> content = page.getContent().stream()
                    .map(request -> responseFor(
                            request,
                            employees.get(request.getEmployeeId()),
                            types.get(request.getLeaveTypeId()),
                            principal))
                    .toList();
            return PageResponse.of(page, content);
        });
    }

    public LeaveRequestDetailResponse get(UUID requestId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            LeaveRequest request = loadRequest(requestId);
            Employee employee = loadEmployee(request.getEmployeeId());
            accessGuard.requireRequestRead(employee, principal);
            LeaveType type = typeRepository.findActiveById(request.getLeaveTypeId())
                    .orElse(null);
            return detail(request, employee, type, principal);
        });
    }

    /**
     * Single-stage approval. The reviewer may be an assigned manager in the
     * reporting chain or an HR administrator holding tenant-wide request read.
     * Self-approval is blocked unless explicitly enabled in configuration.
     */
    public LeaveRequestDetailResponse approve(
            UUID requestId,
            LeaveReviewRequest reviewRequest,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String reviewRemarks = LeaveValidation.normalizeOptional(
                reviewRequest == null ? null : reviewRequest.reviewRemarks());

        return transactionCallback.executeInTenant(tenantId, () -> {
            LeaveRequest request = loadRequestForUpdate(requestId);
            requirePending(request);
            Employee employee = loadEmployee(request.getEmployeeId());
            accessGuard.requireRequestReview(employee, principal);
            LeaveType type = typeRepository.findActiveById(request.getLeaveTypeId())
                    .orElse(null);
            if (type == null) {
                throw LeaveValidation.notFound("Leave type");
            }
            LeavePolicy policy = policyService.applicablePolicy(
                    request.getLeaveTypeId(), employee, request.getStartDate());
            List<LeaveApprovalStage> workflowStages = workflowStagesFor(
                    request, policy, principal, actorId);
            LeaveApproval pendingFinalApproval = null;
            UUID delegatorEmployeeId = null;
            if (!workflowStages.isEmpty()) {
                WorkflowOutcome stageResult = advanceWorkflow(
                        request,
                        employee,
                        type,
                        workflowStages,
                        reviewRemarks,
                        actorId,
                        principal);
                delegatorEmployeeId = stageResult.delegatorEmployeeId();
                if (stageResult.detail() != null) {
                    workflowNotifier.notifyReviewers(tenantId, employee.getEmployeeId(),
                            "LEAVE_APPROVAL_PENDING", "LEAVE_REQUEST", request.getLeaveRequestId(),
                            "/leave/approvals", Map.of(
                                    "employeeName", employeeName(employee.getEmployeeId()),
                                    "startDate", request.getStartDate().toString(),
                                    "endDate", request.getEndDate().toString()));
                    return stageResult.detail();
                }
                pendingFinalApproval = stageResult.pendingFinalApproval();
            }
            List<LocalDate> workingDates = workingDayService.leaveDates(
                    tenantId, employee, request.getStartDate(), request.getEndDate(),
                    policy.isSandwichRuleEnabled() && !request.isHalfDay());
            if (workingDates.isEmpty()) {
                throw LeaveValidation.noWorkingDays();
            }
            BigDecimal storedTotalDays = request.getTotalDays();
            BigDecimal approvalTotalDays = request.isHalfDay()
                    ? HALF_DAY
                    : BigDecimal.valueOf(workingDates.size())
                            .setScale(2, RoundingMode.UNNECESSARY);
            attendanceSyncService.ensurePeriodsOpen(workingDates);
            if (attendanceRecordRepository.existsStampInRange(
                    employee.getEmployeeId(),
                    request.getStartDate(),
                    request.getEndDate())) {
                throw LeaveValidation.attendanceConflict();
            }

            balanceService.deduct(
                    tenantId,
                    employee,
                    request.getLeaveTypeId(),
                    policy,
                    request.getStartDate().getYear(),
                    request.getLeaveRequestId(),
                    approvalTotalDays,
                    request.getStartDate(),
                    actorId);
            attendanceSyncService.markOnLeave(
                    tenantId, employee, request, type, workingDates, actorId);

            Instant reviewedAt = Instant.now();
            request.updateTotalDays(approvalTotalDays, actorId);
            request.approve(actorId, reviewedAt, reviewRemarks, actorId);
            request.clearStage(actorId);
            LeaveRequest saved = requestRepository.saveAndFlush(request);
            if (workflowStages.isEmpty()) {
                approvalRepository.saveAndFlush(new LeaveApproval(
                        tenantId,
                        saved.getLeaveRequestId(),
                        LeaveApproval.ACTION_APPROVED,
                        actorId,
                        reviewedAt,
                        approvalRemarks(reviewRemarks, storedTotalDays, approvalTotalDays)));
            } else if (pendingFinalApproval != null) {
                // The final stage action is persisted only after the recompute
                // so its immutable remarks explain any day-count adjustment.
                approvalRepository.saveAndFlush(new LeaveApproval(
                        tenantId,
                        saved.getLeaveRequestId(),
                        pendingFinalApproval.getAction(),
                        actorId,
                        pendingFinalApproval.getActedAt(),
                        approvalRemarks(reviewRemarks, storedTotalDays, approvalTotalDays),
                        pendingFinalApproval.getStageId(),
                        pendingFinalApproval.getStageOrder()));
            }
            Map<String, Object> approvalMetadata = new LinkedHashMap<>();
            approvalMetadata.put("employeeId", employee.getEmployeeId());
            approvalMetadata.put("leaveTypeId", saved.getLeaveTypeId());
            approvalMetadata.put("totalDays", approvalTotalDays);
            if (delegatorEmployeeId != null) {
                approvalMetadata.put("delegatorEmployeeId", delegatorEmployeeId.toString());
                approvalMetadata.put("delegateEmployeeId", actorEmployeeId(principal) == null
                        ? actorId.toString() : actorEmployeeId(principal).toString());
            }
            auditService.record("LEAVE_APPROVED", "LEAVE_REQUEST",
                    saved.getLeaveRequestId(), approvalMetadata);
            metrics.leaveApproved();
            workflowNotifier.notifyEmployee(tenantId, employee.getEmployeeId(),
                    "LEAVE_APPROVED", "LEAVE_REQUEST", saved.getLeaveRequestId(),
                    "/leave/my", Map.of(
                            "employeeName", employeeName(employee.getEmployeeId()),
                            "startDate", saved.getStartDate().toString(),
                            "endDate", saved.getEndDate().toString()));
            return detail(saved, employee, type, principal);
        });
    }

    public LeaveRequestDetailResponse reject(
            UUID requestId,
            LeaveReviewRequest reviewRequest,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String reviewRemarks = LeaveValidation.normalizeOptional(
                reviewRequest == null ? null : reviewRequest.reviewRemarks());

        return transactionCallback.executeInTenant(tenantId, () -> {
            LeaveRequest request = loadRequestForUpdate(requestId);
            requirePending(request);
            Employee employee = loadEmployee(request.getEmployeeId());
            accessGuard.requireRequestReview(employee, principal);
            LeaveType type = typeRepository.findActiveById(request.getLeaveTypeId())
                    .orElse(null);
            // WF-LEAVE-006: stage authorization depends only on the request's
            // workflow, not on whether the leave type is still active.
            LeavePolicy policy = type == null ? null : policyService.applicablePolicy(
                    request.getLeaveTypeId(), employee, request.getStartDate());
            List<LeaveApprovalStage> workflowStages = workflowStagesFor(
                    request, policy, principal, actorId);
            // GAP-M6-09: fail closed when the request has no workflow id and
            // its leave type no longer resolves a policy. Previously an empty
            // stage list skipped authorization entirely.
            if (workflowStages.isEmpty()) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "LEAVE_STAGE_NOT_ASSIGNED",
                        "No approval stage is assigned to this leave request");
            }
            int order = request.getCurrentStageOrder() == null
                    ? workflowStages.get(0).getStageOrder()
                    : request.getCurrentStageOrder();
            List<LeaveApproval> actions = approvalRepository.findForRequest(
                    request.getLeaveRequestId());
            List<LeaveApprovalStage> atOrder = stagesAtOrder(workflowStages, order);
            if (actionableStage(atOrder, actions, employee, principal, request) == null) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "LEAVE_STAGE_NOT_ASSIGNED",
                        "You are not an approver for the current leave approval stage");
            }
            Instant reviewedAt = Instant.now();
            request.reject(actorId, reviewedAt, reviewRemarks, actorId);
            LeaveRequest saved = requestRepository.saveAndFlush(request);
            approvalRepository.saveAndFlush(new LeaveApproval(
                    tenantId,
                    saved.getLeaveRequestId(),
                    LeaveApproval.ACTION_REJECTED,
                    actorId,
                    reviewedAt,
                    reviewRemarks));
            auditService.record("LEAVE_REJECTED", "LEAVE_REQUEST",
                    saved.getLeaveRequestId(),
                    Map.of("employeeId", employee.getEmployeeId()));
            metrics.leaveRejected();
            workflowNotifier.notifyEmployee(tenantId, employee.getEmployeeId(),
                    "LEAVE_REJECTED", "LEAVE_REQUEST", saved.getLeaveRequestId(),
                    "/leave/my", Map.of(
                            "employeeName", employeeName(employee.getEmployeeId()),
                            "startDate", saved.getStartDate().toString(),
                            "endDate", saved.getEndDate().toString(),
                            "reason", reviewRemarks == null ? "" : reviewRemarks));
            return detail(saved, employee, type, principal);
        });
    }

    /**
     * Employees withdraw pending requests only. Withdrawing an approved
     * request would need a balance refund and attendance reversal; the README
     * scopes cancellation to pending requests, so the approved path is
     * deliberately rejected instead of silently leaving inconsistent data.
     */
    public LeaveRequestDetailResponse cancel(
            UUID requestId,
            LeaveCancelRequest cancelRequest,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String reason = LeaveValidation.normalizeOptional(
                cancelRequest == null ? null : cancelRequest.cancellationReason());

        return transactionCallback.executeInTenant(tenantId, () -> {
            LeaveRequest request = loadRequestForUpdate(requestId);
            requirePending(request);
            Employee self = accessGuard.requireSelf(principal);
            if (!self.getEmployeeId().equals(request.getEmployeeId())) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN",
                        "You can only cancel your own leave requests");
            }
            Instant cancelledAt = Instant.now();
            request.cancel(actorId, cancelledAt, reason, actorId);
            LeaveRequest saved = requestRepository.saveAndFlush(request);
            approvalRepository.saveAndFlush(new LeaveApproval(
                    tenantId,
                    saved.getLeaveRequestId(),
                    LeaveApproval.ACTION_CANCELLED,
                    actorId,
                    cancelledAt,
                    reason));
            auditService.record("LEAVE_CANCELLED", "LEAVE_REQUEST",
                    saved.getLeaveRequestId(),
                    Map.of("employeeId", saved.getEmployeeId()));
            workflowNotifier.notifyManagersAndHr(tenantId, saved.getEmployeeId(),
                    "LEAVE_CANCELLED", "LEAVE_REQUEST", saved.getLeaveRequestId(),
                    "/leave/approvals", Map.of(
                            "employeeName", employeeName(self.getEmployeeId()),
                            "startDate", saved.getStartDate().toString(),
                            "endDate", saved.getEndDate().toString()));
            LeaveType type = typeRepository.findActiveById(saved.getLeaveTypeId())
                    .orElse(null);
            return detail(saved, self, type, principal);
        });
    }

    /**
     * GAP-M6-05: cancels an approved leave request. The ledger is refunded,
     * ON_LEAVE attendance rows for the request are reverted, and the change is
     * audited as LEAVE_APPROVED_CANCELLED. Employees may only cancel before the
     * leave starts; HR override may cancel earlier dates unless the attendance
     * period is locked.
     */
    public LeaveRequestDetailResponse cancelApproved(
            UUID requestId,
            LeaveCancelRequest cancelRequest,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String reason = LeaveValidation.normalizeOptional(
                cancelRequest == null ? null : cancelRequest.cancellationReason());
        String requiredReason = LeaveValidation.requireReason(reason);

        return transactionCallback.executeInTenant(tenantId, () -> {
            LeaveRequest request = loadRequestForUpdate(requestId);
            if (!LeaveRequest.STATUS_APPROVED.equals(request.getRequestStatus())) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "LEAVE_REQUEST_NOT_APPROVED",
                        "Only approved leave requests can be cancelled with this action");
            }
            Employee employee = loadEmployee(request.getEmployeeId());
            boolean override = isHrApprover(principal);
            if (!override) {
                Employee self = employeeRepository.findActiveByTenantUserId(principal.userId())
                        .or(() -> employeeRepository.findActiveByOfficialEmail(principal.email()))
                        .orElse(null);
                if (self == null || !self.getEmployeeId().equals(employee.getEmployeeId())) {
                    throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                            "You can only cancel your own approved leave requests");
                }
                LocalDate today = workingDayService.tenantToday(tenantId);
                if (request.getStartDate().isBefore(today)) {
                    throw new BusinessException(
                            HttpStatus.CONFLICT,
                            "LEAVE_APPROVED_CANCEL_PAST",
                            "Approved leave that has already started cannot be cancelled without HR override");
                }
            }
            LeaveType type = typeRepository.findActiveById(request.getLeaveTypeId())
                    .orElse(null);
            if (type == null) {
                throw LeaveValidation.notFound("Leave type");
            }
            LeavePolicy policy = policyService.applicablePolicy(
                    request.getLeaveTypeId(), employee, request.getStartDate());
            List<LocalDate> leaveDates = workingDayService.leaveDates(
                    tenantId, employee, request.getStartDate(), request.getEndDate(),
                    policy.isSandwichRuleEnabled() && !request.isHalfDay());
            attendanceSyncService.ensurePeriodsOpen(leaveDates);
            BigDecimal refundedDays = request.getTotalDays();
            balanceService.refund(
                    tenantId,
                    employee,
                    request.getLeaveTypeId(),
                    policy,
                    request.getStartDate().getYear(),
                    request.getLeaveRequestId(),
                    refundedDays,
                    request.getStartDate(),
                    actorId);
            attendanceSyncService.revertOnLeave(
                    request, actorId,
                    "Leave approved cancelled: request " + request.getLeaveRequestId());
            Instant cancelledAt = Instant.now();
            request.cancel(actorId, cancelledAt, requiredReason, actorId);
            LeaveRequest saved = requestRepository.saveAndFlush(request);
            approvalRepository.saveAndFlush(new LeaveApproval(
                    tenantId,
                    saved.getLeaveRequestId(),
                    LeaveApproval.ACTION_CANCELLED,
                    actorId,
                    cancelledAt,
                    "Approved leave cancelled: " + requiredReason));
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("employeeId", employee.getEmployeeId().toString());
            metadata.put("leaveTypeId", saved.getLeaveTypeId().toString());
            metadata.put("totalDays", refundedDays);
            metadata.put("refundedDays", refundedDays);
            metadata.put("reason", requiredReason);
            auditService.record("LEAVE_APPROVED_CANCELLED", "LEAVE_REQUEST",
                    saved.getLeaveRequestId(), metadata);
            Map<String, String> placeholders = new LinkedHashMap<>();
            placeholders.put("employeeName", employeeName(employee.getEmployeeId()));
            placeholders.put("startDate", saved.getStartDate().toString());
            placeholders.put("endDate", saved.getEndDate().toString());
            placeholders.put("reason", requiredReason);
            placeholders.put("leaveRequestId", saved.getLeaveRequestId().toString());
            workflowNotifier.notifyEmployee(tenantId, employee.getEmployeeId(),
                    "LEAVE_APPROVED_CANCELLED", "LEAVE_REQUEST",
                    saved.getLeaveRequestId(), "/leave/my", placeholders);
            workflowNotifier.notifyManagersAndHr(tenantId, employee.getEmployeeId(),
                    "LEAVE_APPROVED_CANCELLED", "LEAVE_REQUEST",
                    saved.getLeaveRequestId(), "/leave/approvals", placeholders);
            return detail(saved, employee, type, principal);
        });
    }

    /**
     * GAP-M6-06: scans pending requests for overdue approval stages. Stages
     * with autoApproveOnEscalation are approved by the system actor and, when
     * the final stage completes, the request is finalized (ledger deduction,
     * attendance sync, audit and notification). Other stages are escalated once
     * (recorded with the ESCALATED action as an idempotency marker) and notify
     * the reviewers. Must be called inside a tenant transaction.
     */
    public int escalateOverdue(UUID tenantId) {
        int escalated = 0;
        List<LeaveRequest> pending =
                requestRepository.findByRequestStatusAndIsDeletedFalse(
                        LeaveRequest.STATUS_PENDING);
        for (LeaveRequest request : pending) {
            Employee employee = employeeRepository.findActiveById(request.getEmployeeId())
                    .orElse(null);
            if (employee == null) {
                continue;
            }
            LeaveType type = typeRepository.findActiveById(request.getLeaveTypeId())
                    .orElse(null);
            if (type == null) {
                continue;
            }
            LeavePolicy policy;
            try {
                policy = policyService.applicablePolicy(
                        request.getLeaveTypeId(), employee, request.getStartDate());
            } catch (BusinessException exception) {
                continue;
            }
            List<LeaveApprovalStage> stages = workflowStagesForSystem(
                    tenantId, request, policy);
            if (stages.isEmpty()) {
                continue;
            }
            int order = request.getCurrentStageOrder() == null
                    ? stages.get(0).getStageOrder()
                    : request.getCurrentStageOrder();
            List<LeaveApproval> actions = approvalRepository.findForRequest(
                    request.getLeaveRequestId());
            Instant enteredAt = actions.stream()
                    .map(LeaveApproval::getActedAt)
                    .filter(java.util.Objects::nonNull)
                    .max(Instant::compareTo)
                    .orElse(request.getAppliedAt());
            Instant now = Instant.now();
            for (LeaveApprovalStage stage : stagesAtOrder(stages, order)) {
                if (stage.getEscalationHours() == null
                        || isStageApproved(stage, actions)
                        || isStageEscalated(stage, actions)) {
                    continue;
                }
                Instant dueAt = enteredAt.plusSeconds(
                        stage.getEscalationHours() * 3600L);
                if (now.isBefore(dueAt)) {
                    continue;
                }
                if (stage.isAutoApproveOnEscalation()) {
                    LeaveApproval auto = new LeaveApproval(
                            tenantId,
                            request.getLeaveRequestId(),
                            LeaveApproval.ACTION_APPROVED,
                            SYSTEM_ACTOR,
                            now,
                            "Auto-approved after " + stage.getEscalationHours()
                                    + "h escalation",
                            stage.getStageId(),
                            order);
                    approvalRepository.saveAndFlush(auto);
                    actions.add(auto);
                    auditService.recordSystem(tenantId, "LEAVE_ESCALATED",
                            "LEAVE_REQUEST", request.getLeaveRequestId(),
                            escalationMetadata(request, employee, stage, order, true));
                    notifyEscalation(tenantId, employee, request, true);
                } else {
                    approvalRepository.saveAndFlush(new LeaveApproval(
                            tenantId,
                            request.getLeaveRequestId(),
                            LeaveApproval.ACTION_ESCALATED,
                            SYSTEM_ACTOR,
                            now,
                            "Escalated after " + stage.getEscalationHours()
                                    + "h without action",
                            stage.getStageId(),
                            order));
                    auditService.recordSystem(tenantId, "LEAVE_ESCALATED",
                            "LEAVE_REQUEST", request.getLeaveRequestId(),
                            escalationMetadata(request, employee, stage, order, false));
                    notifyEscalation(tenantId, employee, request, false);
                }
                escalated++;
            }
            actions = approvalRepository.findForRequest(request.getLeaveRequestId());
            List<LeaveApprovalStage> atOrder = stagesAtOrder(stages, order);
            Integer next = nextStageOrder(stages, order);
            while (next != null && allMandatoryApproved(atOrder, actions)) {
                order = next;
                atOrder = stagesAtOrder(stages, order);
                next = nextStageOrder(stages, order);
            }
            if (!allMandatoryApproved(atOrder, actions)) {
                if (!java.util.Objects.equals(
                        request.getCurrentStageOrder(), order)) {
                    request.advanceStage(order, SYSTEM_ACTOR);
                    requestRepository.saveAndFlush(request);
                }
                continue;
            }
            if (next != null) {
                request.advanceStage(next, SYSTEM_ACTOR);
                requestRepository.saveAndFlush(request);
                notifyEscalation(tenantId, employee, request, true);
                continue;
            }
            if (!LeaveRequest.STATUS_PENDING.equals(request.getRequestStatus())) {
                continue;
            }
            List<LocalDate> leaveDates = workingDayService.leaveDates(
                    tenantId, employee, request.getStartDate(), request.getEndDate(),
                    policy.isSandwichRuleEnabled() && !request.isHalfDay());
            if (leaveDates.isEmpty()) {
                continue;
            }
            BigDecimal approvalTotalDays = request.isHalfDay()
                    ? HALF_DAY
                    : BigDecimal.valueOf(leaveDates.size())
                            .setScale(2, RoundingMode.UNNECESSARY);
            try {
                attendanceSyncService.ensurePeriodsOpen(leaveDates);
                if (attendanceRecordRepository.existsStampInRange(
                        employee.getEmployeeId(),
                        request.getStartDate(),
                        request.getEndDate())) {
                    continue;
                }
                balanceService.deduct(
                        tenantId,
                        employee,
                        request.getLeaveTypeId(),
                        policy,
                        request.getStartDate().getYear(),
                        request.getLeaveRequestId(),
                        approvalTotalDays,
                        request.getStartDate(),
                        SYSTEM_ACTOR);
                attendanceSyncService.markOnLeave(
                        tenantId, employee, request, type, leaveDates, SYSTEM_ACTOR);
            } catch (BusinessException exception) {
                // Leave the request pending when approval preconditions fail;
                // the next scan retries after the conflict is resolved.
                continue;
            }
            Instant reviewedAt = Instant.now();
            request.updateTotalDays(approvalTotalDays, SYSTEM_ACTOR);
            request.approve(SYSTEM_ACTOR, reviewedAt,
                    "Auto-approved after escalation", SYSTEM_ACTOR);
            request.clearStage(SYSTEM_ACTOR);
            LeaveRequest saved = requestRepository.saveAndFlush(request);
            Map<String, Object> approvalMetadata = new LinkedHashMap<>();
            approvalMetadata.put("employeeId", employee.getEmployeeId().toString());
            approvalMetadata.put("leaveTypeId", saved.getLeaveTypeId().toString());
            approvalMetadata.put("totalDays", approvalTotalDays);
            approvalMetadata.put("escalation", true);
            auditService.recordSystem(tenantId, "LEAVE_APPROVED", "LEAVE_REQUEST",
                    saved.getLeaveRequestId(), approvalMetadata);
            metrics.leaveApproved();
            Map<String, String> placeholders = new LinkedHashMap<>();
            placeholders.put("employeeName", employeeName(employee.getEmployeeId()));
            placeholders.put("startDate", saved.getStartDate().toString());
            placeholders.put("endDate", saved.getEndDate().toString());
            placeholders.put("leaveRequestId", saved.getLeaveRequestId().toString());
            workflowNotifier.notifyEmployee(tenantId, employee.getEmployeeId(),
                    "LEAVE_APPROVED", "LEAVE_REQUEST",
                    saved.getLeaveRequestId(), "/leave/my", placeholders);
        }
        return escalated;
    }

    private List<LeaveApprovalStage> workflowStagesForSystem(
            UUID tenantId, LeaveRequest request, LeavePolicy policy) {
        if (request.getWorkflowId() != null) {
            List<LeaveApprovalStage> existing =
                    workflowService.stagesFor(request.getWorkflowId());
            if (!existing.isEmpty()) {
                return existing;
            }
        }
        if (policy == null) {
            return List.of();
        }
        LeaveApprovalWorkflow workflow = workflowService.ensureDefaultWorkflow(
                tenantId, policy, SYSTEM_ACTOR);
        List<LeaveApprovalStage> stages =
                workflowService.stagesFor(workflow.getWorkflowId());
        if (!stages.isEmpty() && !workflow.getWorkflowId().equals(request.getWorkflowId())) {
            request.assignWorkflow(
                    workflow.getWorkflowId(), stages.get(0).getStageOrder(), SYSTEM_ACTOR);
        }
        return stages;
    }

    private boolean isStageEscalated(
            LeaveApprovalStage stage, List<LeaveApproval> actions) {
        return actions.stream().anyMatch(action ->
                LeaveApproval.ACTION_ESCALATED.equals(action.getAction())
                        && stage.getStageId().equals(action.getStageId()));
    }

    private Map<String, Object> escalationMetadata(
            LeaveRequest request,
            Employee employee,
            LeaveApprovalStage stage,
            int order,
            boolean autoApproved) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("employeeId", employee.getEmployeeId().toString());
        metadata.put("stageOrder", order);
        metadata.put("stageName", stage.getStageName());
        metadata.put("escalationHours", stage.getEscalationHours());
        metadata.put("autoApproved", autoApproved);
        metadata.put("leaveRequestId", request.getLeaveRequestId().toString());
        return metadata;
    }

    private void notifyEscalation(
            UUID tenantId,
            Employee employee,
            LeaveRequest request,
            boolean autoApproved) {
        Map<String, String> placeholders = new LinkedHashMap<>();
        placeholders.put("employeeName", employeeName(employee.getEmployeeId()));
        placeholders.put("startDate", request.getStartDate().toString());
        placeholders.put("endDate", request.getEndDate().toString());
        placeholders.put("leaveRequestId", request.getLeaveRequestId().toString());
        workflowNotifier.notifyReviewers(tenantId, employee.getEmployeeId(),
                "LEAVE_ESCALATED", "LEAVE_REQUEST", request.getLeaveRequestId(),
                "/leave/approvals", placeholders);
        if (autoApproved) {
            workflowNotifier.notifyEmployee(tenantId, employee.getEmployeeId(),
                    "LEAVE_ESCALATED", "LEAVE_REQUEST", request.getLeaveRequestId(),
                    "/leave/my", placeholders);
        }
    }

    /**
     * WF-DASH-002: true when the caller can act on the request's current
     * stage now. Used by the manager dashboard so "pending approvals" only
     * counts requests the manager can actually review.
     */
    public boolean isActionableBy(LeaveRequest request, AuthenticatedUser principal) {
        if (!LeaveRequest.STATUS_PENDING.equals(request.getRequestStatus())
                || request.getWorkflowId() == null
                || request.getCurrentStageOrder() == null) {
            return false;
        }
        Employee employee = employeeRepository.findActiveById(request.getEmployeeId())
                .orElse(null);
        if (employee == null) {
            return false;
        }
        List<LeaveApprovalStage> stages = workflowService.stagesFor(request.getWorkflowId());
        if (stages.isEmpty()) {
            return false;
        }
        List<LeaveApproval> actions = approvalRepository.findForRequest(
                request.getLeaveRequestId());
        return actionableStage(
                stagesAtOrder(stages, request.getCurrentStageOrder()),
                actions, employee, principal, request) != null;
    }

    /**
     * Resolves the active workflow stages for a request. Requests created
     * before Phase 13 have no workflow id; they are attached to the policy's
     * default workflow at review time without changing their status.
     */
    private List<LeaveApprovalStage> workflowStagesFor(
            LeaveRequest request,
            LeavePolicy policy,
            AuthenticatedUser principal,
            UUID actorId) {
        if (request.getWorkflowId() != null) {
            List<LeaveApprovalStage> existing =
                    workflowService.stagesFor(request.getWorkflowId());
            if (!existing.isEmpty()) {
                return existing;
            }
        }
        if (policy == null) {
            return List.of();
        }
        LeaveApprovalWorkflow workflow = workflowService.ensureDefaultWorkflow(
                request.getTenantId(), policy, actorId);
        List<LeaveApprovalStage> stages =
                workflowService.stagesFor(workflow.getWorkflowId());
        if (!stages.isEmpty()
                && !workflow.getWorkflowId().equals(request.getWorkflowId())) {
            request.assignWorkflow(
                    workflow.getWorkflowId(), stages.get(0).getStageOrder(), actorId);
        }
        return stages;
    }

    /**
     * Records one stage approval. Returns a response when the request remains
     * pending; returns null when every stage is complete and the caller must
     * perform the final approval (ledger deduction and attendance sync).
     */
    private WorkflowOutcome advanceWorkflow(
            LeaveRequest request,
            Employee employee,
            LeaveType type,
            List<LeaveApprovalStage> stages,
            String reviewRemarks,
            UUID actorId,
            AuthenticatedUser principal) {
        int order = request.getCurrentStageOrder() == null
                ? stages.get(0).getStageOrder()
                : request.getCurrentStageOrder();
        List<LeaveApproval> actions = approvalRepository.findForRequest(
                request.getLeaveRequestId());
        boolean escalated = escalateDueStages(stages, order, actions, request, actorId);
        if (escalated) {
            actions = approvalRepository.findForRequest(request.getLeaveRequestId());
        }
        List<LeaveApprovalStage> atOrder = stagesAtOrder(stages, order);
        Integer next = nextStageOrder(stages, order);
        while (next != null && allMandatoryApproved(atOrder, actions)) {
            order = next;
            atOrder = stagesAtOrder(stages, order);
            next = nextStageOrder(stages, order);
        }

        if (allMandatoryApproved(atOrder, actions)) {
            return null;
        }

        LeaveApprovalStage actionable = actionableStage(
                atOrder, actions, employee, principal, request);
        if (actionable == null) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "LEAVE_STAGE_NOT_ASSIGNED",
                    "You are not an approver for the current leave approval stage");
        }

        // Tenant and HR administrators may act on any open stage as an explicit
        // override. The action is recorded as OVERRIDE so history shows who
        // bypassed the assigned approver.
        UUID delegatedFrom = delegatedFrom(actionable, employee, principal);
        boolean override = isHrApprover(principal)
                && delegatedFrom == null
                && !actorMatches(actionable, employee, principal);
        Instant actedAt = Instant.now();
        LeaveApproval action = new LeaveApproval(
                request.getTenantId(),
                request.getLeaveRequestId(),
                override ? LeaveApproval.ACTION_OVERRIDE : LeaveApproval.ACTION_APPROVED,
                actorId,
                actedAt,
                reviewRemarks,
                actionable.getStageId(),
                order);
        actions.add(action);
        Map<String, Object> stageMetadata = new LinkedHashMap<>();
        stageMetadata.put("stageOrder", order);
        stageMetadata.put("stageName", actionable.getStageName());
        stageMetadata.put("override", override);
        if (delegatedFrom != null) {
            stageMetadata.put("delegatorEmployeeId", delegatedFrom.toString());
            stageMetadata.put("delegateEmployeeId", actorEmployeeId(principal) == null
                    ? actorId.toString() : actorEmployeeId(principal).toString());
        }

        if (!allMandatoryApproved(atOrder, actions)) {
            approvalRepository.saveAndFlush(action);
            auditService.record(
                    override ? "LEAVE_APPROVAL_OVERRIDDEN" : "LEAVE_APPROVAL_STAGE_APPROVED",
                    "LEAVE_REQUEST",
                    request.getLeaveRequestId(),
                    stageMetadata);
            return new WorkflowOutcome(detail(request, employee, type, principal), null,
                    delegatedFrom);
        }

        Integer following = nextStageOrder(stages, order);
        if (following != null) {
            approvalRepository.saveAndFlush(action);
            request.advanceStage(following, actorId);
            LeaveRequest saved = requestRepository.saveAndFlush(request);
            stageMetadata.put("nextStageOrder", following);
            auditService.record(
                    override ? "LEAVE_APPROVAL_OVERRIDDEN" : "LEAVE_APPROVAL_STAGE_APPROVED",
                    "LEAVE_REQUEST",
                    saved.getLeaveRequestId(),
                    stageMetadata);
            return new WorkflowOutcome(detail(saved, employee, type, principal), null,
                    delegatedFrom);
        }
        return new WorkflowOutcome(null, action, delegatedFrom);
    }

    private record WorkflowOutcome(
            LeaveRequestDetailResponse detail,
            LeaveApproval pendingFinalApproval,
            UUID delegatorEmployeeId) {
    }

    private boolean escalateDueStages(
            List<LeaveApprovalStage> stages,
            int order,
            List<LeaveApproval> actions,
            LeaveRequest request,
            UUID actorId) {
        Instant enteredAt = actions.stream()
                .filter(action -> action.getActedAt() != null)
                .map(LeaveApproval::getActedAt)
                .max(Instant::compareTo)
                .orElse(request.getAppliedAt());
        Instant now = Instant.now();
        boolean changed = false;
        for (LeaveApprovalStage stage : stagesAtOrder(stages, order)) {
            if (stage.getEscalationHours() == null
                    || !stage.isAutoApproveOnEscalation()
                    || isStageApproved(stage, actions)) {
                continue;
            }
            Instant dueAt = enteredAt.plusSeconds(stage.getEscalationHours() * 3600L);
            if (now.isBefore(dueAt)) {
                continue;
            }
            approvalRepository.saveAndFlush(new LeaveApproval(
                    request.getTenantId(),
                    request.getLeaveRequestId(),
                    LeaveApproval.ACTION_APPROVED,
                    SYSTEM_ACTOR,
                    now,
                    "Auto-approved after " + stage.getEscalationHours()
                            + "h escalation",
                    stage.getStageId(),
                    order));
            changed = true;
        }
        return changed;
    }

    private LeaveApprovalStage actionableStage(
            List<LeaveApprovalStage> atOrder,
            List<LeaveApproval> actions,
            Employee employee,
            AuthenticatedUser principal,
            LeaveRequest request) {
        for (LeaveApprovalStage stage : atOrder) {
            if (isStageApproved(stage, actions)) {
                continue;
            }
            if (actorMatches(stage, employee, principal)
                    || delegatedFrom(stage, employee, principal) != null) {
                return stage;
            }
            // README §5.3: TENANT_ADMIN and HR_ADMIN can act on any tenant HR
            // module, so they are allowed to override the assigned approver.
            if (isHrApprover(principal)) {
                return stage;
            }
            if (isEscalated(stage, actions, request)) {
                return stage;
            }
        }
        return null;
    }

    private boolean actorMatches(
            LeaveApprovalStage stage,
            Employee employee,
            AuthenticatedUser principal) {
        UUID actorEmployeeId = employeeRepository
                .findActiveByTenantUserId(principal.userId())
                .or(() -> employeeRepository.findActiveByOfficialEmail(principal.email()))
                .map(Employee::getEmployeeId)
                .orElse(null);
        return switch (stage.getApproverType()) {
            case LeaveApprovalStage.APPROVER_MANAGER -> {
                if (employee.getReportingManagerId() == null) {
                    yield isHrApprover(principal);
                }
                yield employee.getReportingManagerId().equals(actorEmployeeId);
            }
            case LeaveApprovalStage.APPROVER_SKIP_LEVEL -> {
                UUID managerId = employee.getReportingManagerId();
                UUID skipLevelId = managerId == null ? null
                        : employeeRepository.findActiveById(managerId)
                                .map(Employee::getReportingManagerId)
                                .orElse(null);
                if (skipLevelId == null) {
                    yield isHrApprover(principal);
                }
                yield skipLevelId.equals(actorEmployeeId);
            }
            case LeaveApprovalStage.APPROVER_TEAM_LEAD ->
                    actorEmployeeId != null
                            && teamLeadLookup.isLeadOf(employee.getTenantId(),
                                    actorEmployeeId, employee.getEmployeeId());
            case LeaveApprovalStage.APPROVER_HR -> isHrApprover(principal);
            case LeaveApprovalStage.APPROVER_DESIGNATION -> {
                String designationId = stage.getApproverConfig() == null
                        ? null
                        : stage.getApproverConfig().path("designationId").asString(null);
                yield designationId != null
                        && actorEmployeeId != null
                        && designationId.equals(String.valueOf(employeeDesignation(actorEmployeeId)));
            }
            case LeaveApprovalStage.APPROVER_USER_GROUP -> {
                if (stage.getApproverConfig() == null) {
                    yield false;
                }
                var config = stage.getApproverConfig();
                boolean byEmployee = false;
                if (config.has("employeeIds") && actorEmployeeId != null) {
                    for (var node : config.get("employeeIds")) {
                        if (actorEmployeeId.toString().equals(node.asString())) {
                            byEmployee = true;
                            break;
                        }
                    }
                }
                boolean byRole = false;
                if (config.has("roles")) {
                    for (var node : config.get("roles")) {
                        if (principal.roles() != null
                                && principal.roles().contains(node.asString())) {
                            byRole = true;
                            break;
                        }
                    }
                }
                yield byEmployee || byRole;
            }
            default -> false;
        };
    }

    /**
     * WF-LEAVE-003: first stage order that has a resolvable approver. Returns
     * the first stage order when nothing resolves so HR still sees the request.
     */
    private int resolveInitialStageOrder(
            UUID tenantId, Employee employee, List<LeaveApprovalStage> stages) {
        if (stages.isEmpty()) {
            return 1;
        }
        List<Integer> orders = stages.stream()
                .map(LeaveApprovalStage::getStageOrder)
                .distinct()
                .sorted()
                .toList();
        for (int order : orders) {
            if (stagesAtOrder(stages, order).stream()
                    .anyMatch(stage -> hasResolvedApprover(tenantId, stage, employee))) {
                return order;
            }
        }
        return stages.get(0).getStageOrder();
    }

    private boolean hasResolvedApprover(
            UUID tenantId, LeaveApprovalStage stage, Employee employee) {
        return switch (stage.getApproverType()) {
            case LeaveApprovalStage.APPROVER_MANAGER ->
                    employee.getReportingManagerId() != null;
            case LeaveApprovalStage.APPROVER_SKIP_LEVEL -> {
                UUID managerId = employee.getReportingManagerId();
                yield managerId != null && employeeRepository.findActiveById(managerId)
                        .map(Employee::getReportingManagerId)
                        .isPresent();
            }
            case LeaveApprovalStage.APPROVER_TEAM_LEAD ->
                    !teamLeadLookup.leadEmployeeIds(tenantId, employee.getEmployeeId()).isEmpty();
            case LeaveApprovalStage.APPROVER_HR -> true;
            case LeaveApprovalStage.APPROVER_DESIGNATION -> stage.getApproverConfig() != null
                    && stage.getApproverConfig().path("designationId").asString(null) != null;
            case LeaveApprovalStage.APPROVER_USER_GROUP -> {
                var config = stage.getApproverConfig();
                if (config == null) {
                    yield false;
                }
                boolean hasEmployees = config.has("employeeIds")
                        && config.get("employeeIds").isArray()
                        && !config.get("employeeIds").isEmpty();
                boolean hasRoles = config.has("roles")
                        && config.get("roles").isArray()
                        && !config.get("roles").isEmpty();
                yield hasEmployees || hasRoles;
            }
            default -> true;
        };
    }

    private UUID actorEmployeeId(AuthenticatedUser principal) {
        if (principal == null) {
            return null;
        }
        return employeeRepository.findActiveByTenantUserId(principal.userId())
                .or(() -> employeeRepository.findActiveByOfficialEmail(principal.email()))
                .map(Employee::getEmployeeId)
                .orElse(null);
    }

    private UUID delegatedFrom(
            LeaveApprovalStage stage, Employee employee, AuthenticatedUser principal) {
        UUID actorEmployeeId = actorEmployeeId(principal);
        if (actorEmployeeId == null) {
            return null;
        }
        return delegationService.delegatorForStage(
                stage, employee, actorEmployeeId,
                workingDayService.tenantToday(employee.getTenantId()));
    }

    private UUID employeeDesignation(UUID employeeId) {
        return employeeRepository.findActiveById(employeeId)
                .map(Employee::getDesignationId)
                .orElse(null);
    }

    private boolean isHrApprover(AuthenticatedUser principal) {
        // PA-09: override is an explicit permission, not a side effect of
        // holding the tenant-wide read permission.
        return accessGuard.hasAuthority(LeaveAccessGuard.REQUEST_OVERRIDE);
    }

    private boolean isStageApproved(
            LeaveApprovalStage stage, List<LeaveApproval> actions) {
        return actions.stream().anyMatch(action ->
                (LeaveApproval.ACTION_APPROVED.equals(action.getAction())
                        || LeaveApproval.ACTION_OVERRIDE.equals(action.getAction()))
                        && stage.getStageId().equals(action.getStageId()));
    }

    private boolean allMandatoryApproved(
            List<LeaveApprovalStage> stages, List<LeaveApproval> actions) {
        for (LeaveApprovalStage stage : stages) {
            if (stage.isMandatory() && !isStageApproved(stage, actions)) {
                return false;
            }
        }
        return true;
    }

    private List<LeaveApprovalStage> stagesAtOrder(
            List<LeaveApprovalStage> stages, int order) {
        return stages.stream()
                .filter(stage -> stage.getStageOrder() == order)
                .toList();
    }

    private Integer nextStageOrder(List<LeaveApprovalStage> stages, int order) {
        return stages.stream()
                .map(LeaveApprovalStage::getStageOrder)
                .filter(value -> value > order)
                .min(Integer::compareTo)
                .orElse(null);
    }

    private boolean isEscalated(
            LeaveApprovalStage stage,
            List<LeaveApproval> actions,
            LeaveRequest request) {
        if (stage.getEscalationHours() == null) {
            return false;
        }
        Instant enteredAt = actions.stream()
                .map(LeaveApproval::getActedAt)
                .filter(java.util.Objects::nonNull)
                .max(Instant::compareTo)
                .orElse(request.getAppliedAt());
        return Instant.now().isAfter(
                enteredAt.plusSeconds(stage.getEscalationHours() * 3600L));
    }

    private Plan plan(
            UUID tenantId,
            Employee employee,
            LeaveType type,
            LocalDate startDate,
            LocalDate endDate,
            boolean halfDay,
            String halfDaySide) {
        if (startDate == null || endDate == null) {
            throw LeaveValidation.validationError("Start and end dates are required");
        }
        if (startDate.isAfter(endDate)) {
            throw LeaveValidation.validationError(
                    "The start date must be on or before the end date");
        }
        boolean singleDay = startDate.equals(endDate);
        String normalizedSide = LeaveValidation.normalizeHalfDaySide(halfDaySide);
        if (halfDay && (!singleDay || normalizedSide == null)) {
            throw LeaveValidation.halfDayRequiresSingleDay();
        }
        if (!halfDay && normalizedSide != null) {
            throw LeaveValidation.validationError(
                    "A half-day side is only allowed when half-day is selected");
        }

        LocalDate today = workingDayService.tenantToday(tenantId);
        LocalDate earliest = today.minusDays(properties.getMaxLookbackDays());
        if (startDate.isBefore(earliest)) {
            throw LeaveValidation.maxLookbackDays(properties.getMaxLookbackDays());
        }
        long span = ChronoUnit.DAYS.between(startDate, endDate) + 1;
        if (span > properties.getMaxRequestDays()) {
            throw LeaveValidation.maxRequestDays(properties.getMaxRequestDays());
        }
        if (startDate.getYear() != endDate.getYear()) {
            throw LeaveValidation.crossYearNotAllowed();
        }

        LeavePolicy policy = policyService.applicablePolicy(
                type.getLeaveTypeId(), employee, startDate);
        if (halfDay && !policy.isHalfDayAllowed()) {
            throw LeaveValidation.halfDayNotAllowed();
        }
        List<LocalDate> workingDates = workingDayService.leaveDates(
                tenantId, employee, startDate, endDate,
                policy.isSandwichRuleEnabled() && !halfDay);
        if (workingDates.isEmpty()) {
            throw LeaveValidation.noWorkingDays();
        }
        if (halfDay && !workingDates.contains(startDate)) {
            throw LeaveValidation.noWorkingDays();
        }

        BigDecimal totalDays = halfDay
                ? HALF_DAY
                : BigDecimal.valueOf(workingDates.size())
                        .setScale(2, RoundingMode.UNNECESSARY);
        if (!halfDay
                && policy.getMaxConsecutiveDays() != null
                && totalDays.compareTo(
                        BigDecimal.valueOf(policy.getMaxConsecutiveDays())) > 0) {
            throw LeaveValidation.maxConsecutiveDays(policy.getMaxConsecutiveDays());
        }
        return new Plan(
                startDate,
                endDate,
                halfDay,
                halfDay ? normalizedSide : null,
                totalDays,
                workingDates,
                policy);
    }

    private String approvalRemarks(
            String reviewRemarks,
            BigDecimal storedTotalDays,
            BigDecimal approvalTotalDays) {
        if (storedTotalDays.compareTo(approvalTotalDays) == 0) {
            return reviewRemarks;
        }
        String delta = "Total days adjusted from "
                + storedTotalDays.toPlainString()
                + " to "
                + approvalTotalDays.toPlainString()
                + " at approval";
        return reviewRemarks == null ? delta : reviewRemarks + " (" + delta + ")";
    }

    private LeaveType requireActiveType(UUID leaveTypeId) {
        if (leaveTypeId == null) {
            throw LeaveValidation.validationError("Leave type is required");
        }
        LeaveType type = typeRepository.findActiveById(leaveTypeId)
                .orElseThrow(() -> LeaveValidation.notFound("Leave type"));
        if (!type.isActive()) {
            throw LeaveValidation.validationError("The selected leave type is inactive");
        }
        return type;
    }

    private void requirePending(LeaveRequest request) {
        if (!LeaveRequest.STATUS_PENDING.equals(request.getRequestStatus())) {
            throw LeaveValidation.requestNotPending();
        }
    }

    private LeaveRequest loadRequest(UUID requestId) {
        return requestRepository.findActiveById(requestId)
                .orElseThrow(() -> LeaveValidation.notFound("Leave request"));
    }

    private LeaveRequest loadRequestForUpdate(UUID requestId) {
        return requestRepository.findActiveByIdForUpdate(requestId)
                .orElseThrow(() -> LeaveValidation.notFound("Leave request"));
    }

    private Employee loadEmployee(UUID employeeId) {
        return employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> LeaveValidation.notFound("Employee"));
    }

    private LeaveRequestDetailResponse detail(
            LeaveRequest request,
            Employee employee,
            LeaveType type,
            AuthenticatedUser principal) {
        List<LeaveApprovalResponse> approvals = approvalRepository
                .findForRequest(request.getLeaveRequestId()).stream()
                .map(LeaveMapper::toResponse)
                .toList();
        return new LeaveRequestDetailResponse(
                responseFor(request, employee, type, principal), approvals);
    }

    /**
     * Adds the current workflow stage and assigned approver to a request so the
     * review screen can explain who must act and whether this caller may act.
     */
    private LeaveRequestResponse responseFor(
            LeaveRequest request,
            Employee employee,
            LeaveType type,
            AuthenticatedUser principal) {
        Integer workflowVersion = request.getWorkflowId() == null
                ? null : workflowService.versionFor(request.getWorkflowId());
        if (!LeaveRequest.STATUS_PENDING.equals(request.getRequestStatus())
                || request.getWorkflowId() == null) {
            return LeaveMapper.toResponse(request, employee, type,
                    null, null, false, workflowVersion);
        }
        List<LeaveApprovalStage> stages = workflowService.stagesFor(
                request.getWorkflowId());
        if (stages.isEmpty()) {
            return LeaveMapper.toResponse(request, employee, type,
                    null, null, false, workflowVersion);
        }
        int order = request.getCurrentStageOrder() == null
                ? stages.get(0).getStageOrder()
                : request.getCurrentStageOrder();
        List<LeaveApproval> actions = approvalRepository.findForRequest(
                request.getLeaveRequestId());
        LeaveApprovalStage stage = stagesAtOrder(stages, order).stream()
                .filter(candidate -> !isStageApproved(candidate, actions))
                .findFirst()
                .orElseGet(() -> stagesAtOrder(stages, order).stream()
                        .findFirst()
                        .orElse(stages.get(0)));
        boolean canReview = employee != null
                && principal != null
                && !isSelf(employee, principal)
                && (isHrApprover(principal)
                        || actorMatches(stage, employee, principal)
                        || delegatedFrom(stage, employee, principal) != null);
        return LeaveMapper.toResponse(
                request,
                employee,
                type,
                stage.getStageName(),
                approverLabel(stage, employee),
                canReview,
                workflowVersion);
    }

    private String approverLabel(LeaveApprovalStage stage, Employee employee) {
        if (employee == null) {
            return stage.getStageName();
        }
        return switch (stage.getApproverType()) {
            case LeaveApprovalStage.APPROVER_MANAGER -> employeeName(
                    employee.getReportingManagerId());
            case LeaveApprovalStage.APPROVER_SKIP_LEVEL -> employeeName(
                    employee.getReportingManagerId() == null ? null
                            : employeeRepository.findActiveById(
                                    employee.getReportingManagerId())
                                    .map(Employee::getReportingManagerId)
                                    .orElse(null));
            case LeaveApprovalStage.APPROVER_TEAM_LEAD -> teamLeadLookup
                    .leadEmployeeIds(employee.getTenantId(), employee.getEmployeeId())
                    .stream()
                    .findFirst()
                    .map(this::employeeName)
                    .orElse("Team lead");
            case LeaveApprovalStage.APPROVER_HR -> "HR Administrator";
            case LeaveApprovalStage.APPROVER_DESIGNATION -> "Assigned designation";
            default -> stage.getStageName();
        };
    }

    private String employeeName(UUID employeeId) {
        if (employeeId == null) {
            return "HR Administrator";
        }
        return employeeRepository.findActiveById(employeeId)
                .map(employee -> (employee.getFirstName() + " " + employee.getLastName()).trim())
                .orElse("Assigned approver");
    }

    private boolean isSelf(Employee target, AuthenticatedUser principal) {
        return employeeRepository.findActiveByTenantUserId(principal.userId())
                .or(() -> employeeRepository.findActiveByOfficialEmail(principal.email()))
                .map(self -> self.getEmployeeId().equals(target.getEmployeeId()))
                .orElse(false);
    }

    private Map<UUID, Employee> employeeMap(List<LeaveRequest> requests) {
        Set<UUID> ids = new HashSet<>();
        for (LeaveRequest request : requests) {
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

    private Map<UUID, LeaveType> typeMap(List<LeaveRequest> requests) {
        Set<UUID> ids = new HashSet<>();
        for (LeaveRequest request : requests) {
            ids.add(request.getLeaveTypeId());
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, LeaveType> types = new HashMap<>();
        for (LeaveType type : typeRepository.findAllById(ids)) {
            types.put(type.getLeaveTypeId(), type);
        }
        return types;
    }

    private record Plan(
            LocalDate startDate,
            LocalDate endDate,
            boolean halfDay,
            String halfDaySide,
            BigDecimal totalDays,
            List<LocalDate> workingDates,
            LeavePolicy policy) {
    }
}
