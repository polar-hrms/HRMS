package com.polar.hrms.emp.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.emp.dto.EmployeeDetailResponse;
import com.polar.hrms.emp.dto.EmployeeRequest;
import com.polar.hrms.emp.dto.EmployeeStatusUpdateRequest;
import com.polar.hrms.emp.dto.EmployeeSummaryResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.emp.validation.EmpValidation;
import com.polar.hrms.exception.BusinessException;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import com.polar.hrms.org.repository.DepartmentRepository;
import com.polar.hrms.org.repository.EmployeeCategoryRepository;
import com.polar.hrms.org.repository.DesignationRepository;
import com.polar.hrms.org.repository.EmploymentTypeRepository;
import com.polar.hrms.org.repository.WorkLocationRepository;
import com.polar.hrms.org.service.OrgChartRefresher;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.platform.entity.SysGender;
import com.polar.hrms.platform.repository.SysGenderRepository;
import com.polar.hrms.platform.repository.SysMaritalStatusRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class EmployeeService {

    private static final int MAX_MANAGER_CHAIN_DEPTH = 50;

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final EmploymentTypeRepository employmentTypeRepository;
    private final EmployeeCategoryRepository employeeCategoryRepository;
    private final WorkLocationRepository workLocationRepository;
    private final SysGenderRepository genderRepository;
    private final SysMaritalStatusRepository maritalStatusRepository;
    private final EmployeeCodeGenerator employeeCodeGenerator;
    private final EmployeeViewAssembler assembler;
    private final EmployeeAccessGuard accessGuard;
    private final EmployeeHistoryRecorder historyRecorder;
    private final OrgChartRefresher orgChartRefresher;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final com.polar.hrms.platform.service.TenantSubscriptionService subscriptionService;
    private final int joiningLookaheadDays;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private com.polar.hrms.org.service.CustomFieldService customFieldService;

    @Autowired
    private com.polar.hrms.shift.service.ShiftAssignmentService shiftAssignmentService;

    @Autowired
    private com.polar.hrms.shift.service.ShiftRotationService shiftRotationService;

    @Autowired
    private OnboardingService onboardingService;

    public EmployeeService(
            EmployeeRepository employeeRepository,
            DepartmentRepository departmentRepository,
            DesignationRepository designationRepository,
            EmploymentTypeRepository employmentTypeRepository,
            EmployeeCategoryRepository employeeCategoryRepository,
            WorkLocationRepository workLocationRepository,
            SysGenderRepository genderRepository,
            SysMaritalStatusRepository maritalStatusRepository,
            EmployeeCodeGenerator employeeCodeGenerator,
            EmployeeViewAssembler assembler,
            EmployeeAccessGuard accessGuard,
            EmployeeHistoryRecorder historyRecorder,
            OrgChartRefresher orgChartRefresher,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            com.polar.hrms.platform.service.TenantSubscriptionService subscriptionService,
            @Value("${app.employee.date-of-joining-lookahead-days:30}") int joiningLookaheadDays) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.employmentTypeRepository = employmentTypeRepository;
        this.employeeCategoryRepository = employeeCategoryRepository;
        this.workLocationRepository = workLocationRepository;
        this.genderRepository = genderRepository;
        this.maritalStatusRepository = maritalStatusRepository;
        this.employeeCodeGenerator = employeeCodeGenerator;
        this.assembler = assembler;
        this.accessGuard = accessGuard;
        this.historyRecorder = historyRecorder;
        this.orgChartRefresher = orgChartRefresher;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.subscriptionService = subscriptionService;
        this.joiningLookaheadDays = joiningLookaheadDays;
    }

    public PageResponse<EmployeeSummaryResponse> list(
            AuthenticatedUser principal,
            String q,
            UUID departmentId,
            UUID designationId,
            UUID branchId,
            String employmentStatus,
            UUID reportingManagerId,
            Pageable pageable) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String status = normalizeStatusFilter(employmentStatus);
        String pattern = searchPattern(q);

        return transactionCallback.executeInTenant(tenantId, () -> {
            Page<Employee> page = employeeRepository.search(
                    pattern,
                    departmentId,
                    designationId,
                    branchId,
                    status,
                    reportingManagerId,
                    pageable);
            return PageResponse.of(page, assembler.toSummaries(page.getContent()));
        });
    }

    public EmployeeDetailResponse get(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadActive(employeeId);
            accessGuard.requireReadable(employee, principal);
            return assembler.toDetail(employee);
        });
    }

    public EmployeeDetailResponse me(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = accessGuard.requireSelf(principal);
            return assembler.toDetail(employee);
        });
    }

    /**
     * Phase 16: creates the employee profile for a self-registered tenant
     * administrator inside the registration transaction. The record is created
     * directly instead of through {@link #create(EmployeeRequest, AuthenticatedUser)}
     * so the public request validation (joining-date lookahead, duplicate-email
     * conflict) does not apply to trusted provisioning. An employee that already
     * uses the sign-in email is linked instead of duplicated, so the tenant
     * unique-email index stays satisfied.
     */
    public Employee provisionAdminEmployee(
            UUID tenantId,
            String fullName,
            String email,
            String contactNumber,
            UUID tenantUserId,
            UUID actorId) {
        String officialEmail = EmpValidation.normalizeEmail(email);
        if (officialEmail == null) {
            throw OrgValidation.validationError("Official email is required");
        }

        Employee existing = employeeRepository.findActiveByOfficialEmail(officialEmail).orElse(null);
        if (existing != null) {
            if (existing.getTenantUserId() == null) {
                existing.linkTenantUser(tenantUserId, actorId);
                employeeRepository.saveAndFlush(existing);
            }
            return existing;
        }

        String[] names = splitFullName(fullName);
        Employee employee = new Employee(
                tenantId,
                employeeCodeGenerator.nextCode(tenantId, actorId),
                names[0],
                null,
                names[1],
                null,
                null,
                null,
                null,
                null,
                officialEmail,
                contactNumber,
                LocalDate.now(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                actorId);
        employee.linkTenantUser(tenantUserId, actorId);
        employeeRepository.saveAndFlush(employee);

        auditService.recordSystem(tenantId, "EMPLOYEE_CREATED", "EMPLOYEE",
                employee.getEmployeeId(), Map.of("employeeCode", employee.getEmployeeCode()));
        return employee;
    }

    public List<EmployeeSummaryResponse> myTeam(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee manager = accessGuard.requireSelf(principal);
            return assembler.toSummaries(employeeRepository.findDirectReports(manager.getEmployeeId()));
        });
    }

    public EmployeeDetailResponse create(EmployeeRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        EmpValidation.validateJoiningDate(request.dateOfJoining(), joiningLookaheadDays);

        return transactionCallback.executeInTenant(tenantId, () -> {
            subscriptionService.requireCapacity(tenantId, "MAX_EMPLOYEES");
            String officialEmail = EmpValidation.normalizeEmail(request.officialEmail());
            if (officialEmail == null) {
                throw OrgValidation.validationError("Official email is required");
            }
            if (employeeRepository.existsActiveOfficialEmail(officialEmail)) {
                throw emailAlreadyExists();
            }

            validateReferences(tenantId, request, null);

            String requestedCode = normalizeCodeOrNull(request.employeeCode());
            String employeeCode;
            if (requestedCode == null) {
                employeeCode = employeeCodeGenerator.nextCode(tenantId, actorId);
            } else {
                OrgValidation.requireAvailableCode(
                        employeeRepository.existsActiveCode(requestedCode), "Employee");
                employeeCode = requestedCode;
            }

            Employee employee = new Employee(
                    tenantId,
                    employeeCode,
                    EmpValidation.normalizeName(request.firstName()),
                    EmpValidation.normalizeOptional(request.middleName()),
                    EmpValidation.normalizeName(request.lastName()),
                    request.dateOfBirth(),
                    deriveLegacyGender(request),
                    request.genderId(),
                    request.maritalStatusId(),
                    EmpValidation.normalizeEmail(request.personalEmail()),
                    officialEmail,
                    EmpValidation.normalizeOptional(request.contactNumber()),
                    request.dateOfJoining(),
                    request.departmentId(),
                    request.designationId(),
                    request.reportingManagerId(),
                    request.employmentTypeId(),
                    request.workLocationId(),
                    EmpValidation.normalizeOptional(request.qualification()),
                    request.workExperienceYears(),
                    EmpValidation.normalizeOptional(request.profilePhotoUrl()),
                    actorId);

            employee.assignEmployeeCategory(request.employeeCategoryId(), actorId);
            employee.scheduleProbationEnd(
                    probationEndDateFor(request.dateOfJoining(), request.employmentTypeId()),
                    actorId);
            employeeRepository.saveAndFlush(employee);
            customFieldService.saveValues(
                    tenantId, employee.getEmployeeId(), request.customFields(), actorId);
            onboardingService.instantiateFor(
                    tenantId, employee.getEmployeeId(), employee.getDateOfJoining(), actorId);
            orgChartRefresher.refresh();
            auditService.record("EMPLOYEE_CREATED", "EMPLOYEE", employee.getEmployeeId(),
                    Map.of("employeeCode", employee.getEmployeeCode()));
            return assembler.toDetail(employee);
        });
    }

    public EmployeeDetailResponse update(
            UUID employeeId, EmployeeRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        EmpValidation.validateJoiningDate(request.dateOfJoining(), joiningLookaheadDays);

        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadActive(employeeId);
            String officialEmail = EmpValidation.normalizeEmail(request.officialEmail());
            if (officialEmail == null) {
                throw OrgValidation.validationError("Official email is required");
            }
            if (employeeRepository.existsActiveOfficialEmailExcluding(officialEmail, employeeId)) {
                throw emailAlreadyExists();
            }

            String requestedCode = normalizeCodeOrNull(request.employeeCode());
            if (requestedCode != null && employeeRepository.existsActiveCodeExcluding(
                    requestedCode, employeeId)) {
                OrgValidation.requireAvailableCode(true, "Employee");
            }
            validateReferences(tenantId, request, employeeId);

            EmployeeHistoryRecorder.Snapshot before = historyRecorder.snapshot(employee);
            employee.update(
                    requestedCode == null ? employee.getEmployeeCode() : requestedCode,
                    EmpValidation.normalizeName(request.firstName()),
                    EmpValidation.normalizeOptional(request.middleName()),
                    EmpValidation.normalizeName(request.lastName()),
                    request.dateOfBirth(),
                    deriveLegacyGender(request),
                    request.genderId(),
                    request.maritalStatusId(),
                    EmpValidation.normalizeEmail(request.personalEmail()),
                    officialEmail,
                    EmpValidation.normalizeOptional(request.contactNumber()),
                    request.dateOfJoining(),
                    request.departmentId(),
                    request.designationId(),
                    request.reportingManagerId(),
                    request.employmentTypeId(),
                    request.workLocationId(),
                    EmpValidation.normalizeOptional(request.qualification()),
                    request.workExperienceYears(),
                    EmpValidation.normalizeOptional(request.profilePhotoUrl()),
                    actorId);

            employee.assignEmployeeCategory(request.employeeCategoryId(), actorId);
            if (employee.getConfirmationDate() == null) {
                employee.scheduleProbationEnd(
                        probationEndDateFor(request.dateOfJoining(), request.employmentTypeId()),
                        actorId);
            }
            employeeRepository.saveAndFlush(employee);
            if (request.customFields() != null) {
                customFieldService.saveValues(
                        tenantId, employee.getEmployeeId(), request.customFields(), actorId);
            }
            orgChartRefresher.refresh();
            historyRecorder.recordChanges(before, employee, actorId);
            auditService.record("EMPLOYEE_UPDATED", "EMPLOYEE", employee.getEmployeeId(),
                    Map.of("employeeCode", employee.getEmployeeCode()));
            return assembler.toDetail(employee);
        });
    }

    public EmployeeDetailResponse updateStatus(
            UUID employeeId,
            EmployeeStatusUpdateRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String requestedStatus = request.employmentStatus().trim().toUpperCase(Locale.ROOT);

        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadActive(employeeId);
            EmpValidation.validateStatusTransition(
                    employee.getEmploymentStatus(), requestedStatus);
            boolean reactivating = List.of(Employee.STATUS_INACTIVE, Employee.STATUS_TERMINATED)
                    .contains(employee.getEmploymentStatus())
                    && List.of(Employee.STATUS_ACTIVE, Employee.STATUS_ON_NOTICE)
                    .contains(requestedStatus);
            if (reactivating) {
                subscriptionService.requireCapacity(tenantId, "MAX_EMPLOYEES");
            }
            EmployeeHistoryRecorder.Snapshot before = historyRecorder.snapshot(employee);
            employee.changeEmploymentStatus(requestedStatus, actorId);
            employeeRepository.saveAndFlush(employee);
            orgChartRefresher.refresh();
            historyRecorder.recordChanges(before, employee, actorId);
            auditService.record(
                    Employee.STATUS_ACTIVE.equals(requestedStatus)
                            ? "EMPLOYEE_UPDATED"
                            : "EMPLOYEE_DEACTIVATED",
                    "EMPLOYEE",
                    employee.getEmployeeId(),
                    Map.of("employmentStatus", requestedStatus));
            // WF-AUTH-003 / WF-EMP-003: deactivation and termination cut off
            // login access in the same transaction.
            if (Employee.STATUS_INACTIVE.equals(requestedStatus)
                    || Employee.STATUS_TERMINATED.equals(requestedStatus)) {
                revokeLoginAccess(tenantId, employee, actorId);
                // GAP-M7-03: terminal status auto-ends active and future shift
                // plans so no shift resolves for the employee afterwards.
                String reason = Employee.STATUS_TERMINATED.equals(requestedStatus)
                        ? "EMPLOYEE_TERMINATED" : "EMPLOYEE_INACTIVE";
                shiftAssignmentService.endAllForEmployee(
                        employeeId, LocalDate.now(), reason, actorId);
                shiftRotationService.endAllForEmployee(
                        employeeId, LocalDate.now(), reason, actorId);
            }
            return assembler.toDetail(employee);
        });
    }

    public void delete(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadActive(employeeId);
            // GAP-M4-08: an ACTIVE or ON_NOTICE employee must go through the
            // status matrix before the record can be deleted.
            if (!List.of(Employee.STATUS_INACTIVE, Employee.STATUS_TERMINATED)
                    .contains(employee.getEmploymentStatus())) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "EMPLOYEE_STATUS_TRANSITION_INVALID",
                        "Employee must be INACTIVE or TERMINATED before deletion");
            }
            employee.softDelete(actorId);
            employeeRepository.saveAndFlush(employee);
            orgChartRefresher.refresh();
            // WF-EMP-005: soft deleting an employee also removes login access
            // and uses a distinct audit action.
            revokeLoginAccess(tenantId, employee, actorId);
            auditService.record("EMPLOYEE_DELETED", "EMPLOYEE", employee.getEmployeeId(),
                    Map.of("employmentStatus", employee.getEmploymentStatus()));
            return null;
        });
    }

    private void revokeLoginAccess(UUID tenantId, Employee employee, UUID actorId) {
        UUID tenantUserId = employee.getTenantUserId();
        if (tenantUserId == null) {
            return;
        }
        entityManager.createNativeQuery("""
                UPDATE polar_tenant.tenant_users
                   SET is_active = FALSE, is_deleted = TRUE, status = 0,
                       deleted_by = ?3, deleted_at = CURRENT_TIMESTAMP,
                       updated_by = ?3, updated_at = CURRENT_TIMESTAMP,
                       row_version = row_version + 1
                 WHERE tenant_id = ?1 AND tenant_user_id = ?2
                """)
                .setParameter(1, tenantId)
                .setParameter(2, tenantUserId)
                .setParameter(3, actorId)
                .executeUpdate();
        entityManager.createNativeQuery("""
                UPDATE polar_auth.auth_refresh_tokens
                   SET revoked_at = CURRENT_TIMESTAMP
                 WHERE tenant_id = ?1 AND tenant_user_id = ?2
                   AND revoked_at IS NULL
                """)
                .setParameter(1, tenantId)
                .setParameter(2, tenantUserId)
                .executeUpdate();
        employee.clearTenantUser(actorId);
        employeeRepository.saveAndFlush(employee);
    }

    private void validateReferences(
            UUID tenantId, EmployeeRequest request, UUID employeeId) {
        if (request.departmentId() != null && departmentRepository
                .findActiveById(request.departmentId()).isEmpty()) {
            throw OrgValidation.validationError("Department does not exist in this tenant");
        }
        if (request.designationId() != null && designationRepository
                .findActiveById(request.designationId()).isEmpty()) {
            throw OrgValidation.validationError("Designation does not exist in this tenant");
        }
        if (request.employmentTypeId() != null && employmentTypeRepository
                .findActiveById(request.employmentTypeId()).isEmpty()) {
            throw OrgValidation.validationError("Employment type does not exist in this tenant");
        }
        if (request.workLocationId() != null && workLocationRepository
                .findActiveById(request.workLocationId()).isEmpty()) {
            throw OrgValidation.validationError("Work location does not exist in this tenant");
        }
        if (request.employeeCategoryId() != null && employeeCategoryRepository
                .findActiveById(request.employeeCategoryId()).isEmpty()) {
            throw OrgValidation.validationError(
                    "Employee category does not exist in this tenant");
        }
        if (request.genderId() != null && genderRepository.findById(request.genderId())
                .filter(gender -> !gender.isDeleted() && gender.isActive()).isEmpty()) {
            throw OrgValidation.validationError("Gender does not exist in the global masters");
        }
        if (request.maritalStatusId() != null && maritalStatusRepository
                .findById(request.maritalStatusId())
                .filter(status -> !status.isDeleted() && status.isActive()).isEmpty()) {
            throw OrgValidation.validationError(
                    "Marital status does not exist in the global masters");
        }
        if (request.reportingManagerId() != null) {
            if (request.reportingManagerId().equals(employeeId)) {
                throw OrgValidation.validationError("An employee cannot report to themselves");
            }
            Employee manager = employeeRepository.findActiveById(request.reportingManagerId())
                    .orElseThrow(() -> OrgValidation.validationError(
                            "Reporting manager does not exist in this tenant"));
            validateManagerChain(employeeId, manager);
        }
    }

    private void validateManagerChain(UUID employeeId, Employee manager) {
        if (employeeId == null) {
            return;
        }
        Employee cursor = manager;
        int depth = 0;
        while (cursor != null) {
            if (++depth > MAX_MANAGER_CHAIN_DEPTH) {
                throw OrgValidation.validationError(
                        "Reporting hierarchy exceeds the maximum supported depth");
            }
            if (cursor.getEmployeeId().equals(employeeId)) {
                throw OrgValidation.validationError(
                        "Reporting hierarchy cannot contain a cycle");
            }
            UUID next = cursor.getReportingManagerId();
            cursor = next == null
                    ? null
                    : employeeRepository.findActiveById(next).orElse(null);
        }
    }

    /**
     * Keeps the legacy gender column in step with the selected platform master
     * so the existing CHECK constraint and exported reports keep working.
     */
    private String deriveLegacyGender(EmployeeRequest request) {
        String legacy = EmpValidation.normalizeGender(request.gender());
        if (request.genderId() == null) {
            return legacy;
        }
        SysGender gender = genderRepository.findById(request.genderId())
                .filter(value -> !value.isDeleted() && value.isActive())
                .orElseThrow(() -> OrgValidation.validationError(
                        "Gender does not exist in the global masters"));
        String derived = switch (gender.getCode()) {
            case "MALE" -> "MALE";
            case "FEMALE" -> "FEMALE";
            default -> "OTHER";
        };
        if (legacy != null && !legacy.equals(derived)) {
            throw OrgValidation.validationError(
                    "The legacy gender value does not match the selected gender");
        }
        return derived;
    }

    private Employee loadActive(UUID employeeId) {
        return employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> OrgValidation.notFound("Employee"));
    }

    /** First word becomes the first name; the remainder becomes the last name. */
    private String[] splitFullName(String fullName) {
        String normalized = EmpValidation.normalizeOptional(fullName);
        if (normalized == null) {
            return new String[]{"Tenant", "Administrator"};
        }
        String[] parts = normalized.split("\\s+", 2);
        return new String[]{parts[0], parts.length > 1 ? parts[1] : ""};
    }

    private LocalDate probationEndDateFor(LocalDate dateOfJoining, UUID employmentTypeId) {
        if (employmentTypeId == null || dateOfJoining == null) {
            return null;
        }
        com.polar.hrms.org.entity.EmploymentType type = employmentTypeRepository
                .findActiveById(employmentTypeId).orElse(null);
        if (type == null || type.getProbationPeriodMonths() <= 0) {
            return null;
        }
        return dateOfJoining.plusMonths(type.getProbationPeriodMonths());
    }

    private String normalizeCodeOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return EmpValidation.normalizeCode(value);
    }

    private String normalizeStatusFilter(String value) {
        String normalized = EmpValidation.normalizeOptional(value);
        if (normalized == null) {
            return null;
        }
        String status = normalized.toUpperCase(Locale.ROOT);
        if (!List.of(
                Employee.STATUS_ACTIVE,
                Employee.STATUS_INACTIVE,
                Employee.STATUS_ON_NOTICE,
                Employee.STATUS_TERMINATED).contains(status)) {
            throw OrgValidation.validationError("Unknown employment status filter");
        }
        return status;
    }

    private String searchPattern(String q) {
        String normalized = EmpValidation.normalizeOptional(q);
        return normalized == null ? null : "%" + normalized.toLowerCase(Locale.ROOT) + "%";
    }

    private BusinessException emailAlreadyExists() {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "EMAIL_ALREADY_EXISTS",
                "Official email already belongs to an employee in this tenant");
    }
}
