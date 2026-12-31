package com.polar.hrms.config;

import tools.jackson.databind.json.JsonMapper;
import com.polar.hrms.att.dto.AttendanceRegularizationCreateRequest;
import com.polar.hrms.att.entity.AttendanceHoliday;
import com.polar.hrms.att.entity.AttendanceRecord;
import com.polar.hrms.att.repository.AttendanceHolidayRepository;
import com.polar.hrms.att.repository.AttendanceRecordRepository;
import com.polar.hrms.att.service.AttendanceRegularizationService;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.emp.dto.EmployeeRequest;
import com.polar.hrms.emp.dto.EmployeeSummaryResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.emp.service.EmployeeService;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.lev.dto.LeaveApplyRequest;
import com.polar.hrms.lev.dto.LeaveBalanceInitializeResponse;
import com.polar.hrms.lev.dto.LeavePolicyRequest;
import com.polar.hrms.lev.dto.LeavePolicyResponse;
import com.polar.hrms.lev.dto.LeaveReviewRequest;
import com.polar.hrms.lev.dto.LeaveWorkflowResponse;
import com.polar.hrms.lev.dto.LeaveWorkflowStageRequest;
import com.polar.hrms.lev.dto.LeaveWorkflowUpdateRequest;
import com.polar.hrms.lev.entity.LeaveRequest;
import com.polar.hrms.lev.entity.LeaveType;
import com.polar.hrms.lev.repository.LeaveRequestRepository;
import com.polar.hrms.lev.repository.LeaveTypeRepository;
import com.polar.hrms.lev.service.LeaveBalanceService;
import com.polar.hrms.lev.service.LeavePolicyService;
import com.polar.hrms.lev.service.LeaveRequestService;
import com.polar.hrms.lev.service.LeaveWorkflowService;
import com.polar.hrms.org.dto.BranchRequest;
import com.polar.hrms.org.dto.BranchResponse;
import com.polar.hrms.org.dto.DepartmentRequest;
import com.polar.hrms.org.dto.DepartmentResponse;
import com.polar.hrms.org.dto.DesignationRequest;
import com.polar.hrms.org.dto.DesignationResponse;
import com.polar.hrms.org.dto.EmploymentTypeRequest;
import com.polar.hrms.org.dto.EmploymentTypeResponse;
import com.polar.hrms.org.dto.OrgDepthDtos.TeamMemberRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.TeamMemberResponse;
import com.polar.hrms.org.dto.OrgDepthDtos.TeamRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.TeamResponse;
import com.polar.hrms.org.dto.OrganizationProfileResponse;
import com.polar.hrms.org.dto.OrganizationProfileUpdateRequest;
import com.polar.hrms.org.dto.WorkLocationRequest;
import com.polar.hrms.org.dto.WorkLocationResponse;
import com.polar.hrms.org.service.BranchService;
import com.polar.hrms.org.service.DepartmentService;
import com.polar.hrms.org.service.DesignationService;
import com.polar.hrms.org.service.EmploymentTypeService;
import com.polar.hrms.org.service.OrganizationProfileService;
import com.polar.hrms.org.service.TeamMemberService;
import com.polar.hrms.org.service.TeamService;
import com.polar.hrms.org.service.WorkLocationService;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.shift.dto.ShiftAssignmentRequest;
import com.polar.hrms.shift.dto.ShiftRequest;
import com.polar.hrms.shift.dto.ShiftResponse;
import com.polar.hrms.shift.entity.ShiftAssignment;
import com.polar.hrms.shift.repository.ShiftAssignmentRepository;
import com.polar.hrms.shift.service.ShiftAssignmentService;
import com.polar.hrms.shift.service.ShiftService;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.entity.Tenant;
import com.polar.hrms.tenant.entity.TenantUser;
import com.polar.hrms.tenant.repository.TenantUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Idempotently completes the {@code polar-demo} tenant with a realistic
 * 25-employee corporate setup: timezone, branch, work location, departments,
 * designations, employment types, all 25 employees with proper hierarchy and
 * roles, shift assignments, and leave balances.
 *
 * <p>Every step first looks for the existing record and only creates what is
 * missing, so restarts and partial provisioning runs converge without
 * duplicates. The services are invoked as the demo administrator so audit
 * rows, history rows and validation behave exactly as they do through the
 * HTTP API.</p>
 */
@Component
@Profile("!prod")
public class DemoTenantBaselineProvisioner {

    static final String BRANCH_CODE = "HYD-HQ";
    static final String BRANCH_NAME = "Hyderabad HQ";
    static final String WORK_LOCATION_CODE = "HYD-F1";
    static final String WORK_LOCATION_NAME = "Hyderabad Office Floor 1";
    private static final String LEGACY_BRANCH_CODE = "PUNE-HQ";
    private static final String LEGACY_WORK_LOCATION_CODE = "PUNE-F1";
    static final String TEAM_CODE = "ENG-CORE";
    static final String TEAM_NAME = "Engineering Core";
    static final String SHIFT_CODE = "GEN";
    static final String SHIFT_NAME = "General Shift";

    private static final String EXEC = "EXEC";
    private static final String HR = "HR";
    private static final String ENGINEERING = "ENG";
    private static final String SALES = "SALES";
    private static final String MKT = "MKT";

    private static final String CEO = "CEO";
    private static final String HRM = "HRM";
    private static final String HRE = "HRE";
    private static final String ENGM = "ENGM";
    private static final String SWE = "SWE";
    private static final String QAE = "QAE";
    private static final String SM = "SM";
    private static final String SE = "SE";
    private static final String MM = "MM";
    private static final String MS = "MS";

    private static final String FULL_TIME = "FULL_TIME";

    private static final String DEMO_LEAVE_REASON =
            "Demo baseline: two-day casual leave request";
    static final LocalDate CEO_JOINING_DATE = LocalDate.of(2020, 1, 1);
    static final LocalDate MANAGER_JOINING_DATE = LocalDate.of(2021, 1, 1);
    static final LocalDate STAFF_JOINING_DATE = LocalDate.of(2022, 2, 1);
    static final LocalDate SHIFT_EFFECTIVE_FROM = LocalDate.of(2020, 1, 1);
    private static final ZoneId DEMO_ZONE = ZoneId.of("Asia/Kolkata");
    private static final int DEMO_ATTENDANCE_DAYS = 10;
    private static final Set<String> MANAGER_CODES = Set.of(
            "VRE-0002", "VRE-0005", "VRE-0014", "VRE-0020");

    private static final List<MasterCode> DEPARTMENTS = List.of(
            new MasterCode(EXEC, "Executive"),
            new MasterCode(HR, "Human Resources"),
            new MasterCode(ENGINEERING, "Engineering"),
            new MasterCode(SALES, "Sales"),
            new MasterCode(MKT, "Marketing"));
    private static final List<MasterCode> DESIGNATIONS = List.of(
            new MasterCode(CEO, "Chief Executive Officer"),
            new MasterCode(HRM, "HR Manager"),
            new MasterCode(HRE, "HR Executive"),
            new MasterCode(ENGM, "Engineering Manager"),
            new MasterCode(SWE, "Software Engineer"),
            new MasterCode(QAE, "QA Engineer"),
            new MasterCode(SM, "Sales Manager"),
            new MasterCode(SE, "Sales Executive"),
            new MasterCode(MM, "Marketing Manager"),
            new MasterCode(MS, "Marketing Specialist"));

    private static final Logger log = LoggerFactory.getLogger(DemoTenantBaselineProvisioner.class);

    private final OrganizationProfileService organizationProfileService;
    private final BranchService branchService;
    private final WorkLocationService workLocationService;
    private final DepartmentService departmentService;
    private final DesignationService designationService;
    private final EmploymentTypeService employmentTypeService;
    private final TeamService teamService;
    private final TeamMemberService teamMemberService;
    private final ShiftService shiftService;
    private final ShiftAssignmentService shiftAssignmentService;
    private final ShiftAssignmentRepository shiftAssignmentRepository;
    private final EmployeeService employeeService;
    private final EmployeeRepository employeeRepository;
    private final LeaveBalanceService leaveBalanceService;
    private final LeaveTypeRepository leaveTypeRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveRequestService leaveRequestService;
    private final LeavePolicyService leavePolicyService;
    private final LeaveWorkflowService leaveWorkflowService;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final AttendanceHolidayRepository attendanceHolidayRepository;
    private final AttendanceRegularizationService regularizationService;
    private final AuditService auditService;
    private final JsonMapper objectMapper;
    private final TenantAwareTransactionCallback transactionCallback;
    private final TenantUserRepository tenantUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final EntityManager entityManager;
    private final String demoPassword;

    public DemoTenantBaselineProvisioner(
            OrganizationProfileService organizationProfileService,
            BranchService branchService,
            WorkLocationService workLocationService,
            DepartmentService departmentService,
            DesignationService designationService,
            EmploymentTypeService employmentTypeService,
            TeamService teamService,
            TeamMemberService teamMemberService,
            ShiftService shiftService,
            ShiftAssignmentService shiftAssignmentService,
            ShiftAssignmentRepository shiftAssignmentRepository,
            EmployeeService employeeService,
            EmployeeRepository employeeRepository,
            LeaveBalanceService leaveBalanceService,
            LeaveTypeRepository leaveTypeRepository,
            LeaveRequestRepository leaveRequestRepository,
            LeaveRequestService leaveRequestService,
            LeavePolicyService leavePolicyService,
            LeaveWorkflowService leaveWorkflowService,
            AttendanceRecordRepository attendanceRecordRepository,
            AttendanceHolidayRepository attendanceHolidayRepository,
            AttendanceRegularizationService regularizationService,
            AuditService auditService,
            JsonMapper objectMapper,
            TenantAwareTransactionCallback transactionCallback,
            TenantUserRepository tenantUserRepository,
            PasswordEncoder passwordEncoder,
            EntityManager entityManager,
            @Value("${app.demo.admin-password:}") String demoPassword) {
        this.organizationProfileService = organizationProfileService;
        this.branchService = branchService;
        this.workLocationService = workLocationService;
        this.departmentService = departmentService;
        this.designationService = designationService;
        this.employmentTypeService = employmentTypeService;
        this.teamService = teamService;
        this.teamMemberService = teamMemberService;
        this.shiftService = shiftService;
        this.shiftAssignmentService = shiftAssignmentService;
        this.shiftAssignmentRepository = shiftAssignmentRepository;
        this.employeeService = employeeService;
        this.employeeRepository = employeeRepository;
        this.leaveBalanceService = leaveBalanceService;
        this.leaveTypeRepository = leaveTypeRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.leaveRequestService = leaveRequestService;
        this.leavePolicyService = leavePolicyService;
        this.leaveWorkflowService = leaveWorkflowService;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.attendanceHolidayRepository = attendanceHolidayRepository;
        this.regularizationService = regularizationService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
        this.transactionCallback = transactionCallback;
        this.tenantUserRepository = tenantUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.entityManager = entityManager;
        this.demoPassword = demoPassword;
    }

    public void provision(Tenant tenant, TenantUser adminUser, Employee adminEmployee) {
        AuthenticatedUser principal = new AuthenticatedUser(
                adminUser.getTenantUserId(),
                tenant.getTenantId(),
                DemoTenantSeeder.DEMO_ADMIN_EMAIL,
                List.of("TENANT_ADMIN"),
                List.of());

        runAs(principal, () -> {
            ensureTimezone(principal);
            UUID branchId = ensureBranch(principal);
            UUID workLocationId = ensureWorkLocation(principal, branchId);
            Map<String, UUID> departments = ensureDepartments(principal);
            Map<String, UUID> designations = ensureDesignations(principal);
            UUID employmentTypeId = ensureEmploymentType(principal);
            ensureAdminProfile(principal, adminEmployee, departments, designations, workLocationId, employmentTypeId);
            Map<String, UUID> employees = ensureEmployees(principal, adminEmployee, departments, designations, employmentTypeId, workLocationId);
            ensureTenantUsersAndRoles(tenant.getTenantId(), principal, employees, departments, designations);
            ensureTeams(principal, departments, employees);
            UUID shiftId = ensureShift(principal, workLocationId);
            ensureShiftAssignments(tenant.getTenantId(), principal, employees, shiftId);
            ensureLeaveBalancesForAll(principal, employees);
            ensureTwoStageSickWorkflow(principal);
            ensureHolidays(tenant.getTenantId(), principal, workLocationId);
            ensureAttendanceHistory(
                    tenant.getTenantId(), principal, employees, shiftId, workLocationId);
            ensurePendingApprovalStories(tenant.getTenantId(), principal, employees);
            ensurePendingRegularization(tenant.getTenantId(), principal, employees);
            return null;
        });

        log.info("Demo baseline is ready for tenant {} (branch={}, location={}, shift={})",
                tenant.getTenantId(), BRANCH_CODE, WORK_LOCATION_CODE, SHIFT_CODE);
    }

    private void ensureTimezone(AuthenticatedUser principal) {
        OrganizationProfileResponse profile = organizationProfileService.get(principal);
        if (DemoTenantSeeder.DEMO_TIMEZONE.equals(profile.timezone())) {
            return;
        }
        organizationProfileService.update(new OrganizationProfileUpdateRequest(
                profile.legalName(),
                profile.logoUrl(),
                profile.website(),
                profile.businessEmail(),
                profile.contactNumber(),
                profile.addressLine1(),
                profile.addressLine2(),
                profile.city(),
                profile.state(),
                profile.pinCode(),
                profile.country() == null ? "IN" : profile.country(),
                profile.currency(),
                DemoTenantSeeder.DEMO_TIMEZONE,
                profile.dateFormat(),
                (int) profile.weekStart(),
                (int) profile.financialYearStartMonth(),
                (int) profile.defaultWorkingDays(),
                profile.employeeCodePrefix()), principal);
        log.info("Demo baseline: organization timezone set to {}", DemoTenantSeeder.DEMO_TIMEZONE);
    }

    private UUID ensureBranch(AuthenticatedUser principal) {
        List<BranchResponse> branches =
                branchService.list(principal, null, PageRequest.of(0, 1000)).content();
        Optional<BranchResponse> current = branches.stream()
                .filter(branch -> BRANCH_CODE.equalsIgnoreCase(branch.branchCode()))
                .findFirst();
        if (current.isPresent()) {
            return current.get().branchId();
        }
        Optional<BranchResponse> legacy = branches.stream()
                .filter(branch -> LEGACY_BRANCH_CODE.equalsIgnoreCase(branch.branchCode()))
                .findFirst();
        if (legacy.isPresent()) {
            branchService.update(legacy.get().branchId(), branchRequest(), principal);
            log.info("Demo baseline: renamed branch {} to {}", LEGACY_BRANCH_CODE, BRANCH_CODE);
            return legacy.get().branchId();
        }
        BranchResponse created = branchService.create(branchRequest(), principal);
        log.info("Demo baseline: created branch {}", BRANCH_CODE);
        return created.branchId();
    }

    private BranchRequest branchRequest() {
        return new BranchRequest(
                BRANCH_CODE,
                BRANCH_NAME,
                "Hyderabad HQ Campus",
                null,
                "Hyderabad",
                "Telangana",
                "500001",
                "IN",
                DemoTenantSeeder.DEMO_TIMEZONE,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    private UUID ensureWorkLocation(AuthenticatedUser principal, UUID branchId) {
        List<WorkLocationResponse> locations = workLocationService
                .list(principal, null, branchId, PageRequest.of(0, 1000))
                .content();
        Optional<WorkLocationResponse> current = locations.stream()
                .filter(location -> WORK_LOCATION_CODE.equalsIgnoreCase(location.workLocationCode()))
                .findFirst();
        if (current.isPresent()) {
            return current.get().workLocationId();
        }
        Optional<WorkLocationResponse> legacy = locations.stream()
                .filter(location -> LEGACY_WORK_LOCATION_CODE.equalsIgnoreCase(location.workLocationCode()))
                .findFirst();
        if (legacy.isPresent()) {
            workLocationService.update(
                    legacy.get().workLocationId(), workLocationRequest(branchId), principal);
            log.info("Demo baseline: renamed work location {} to {}",
                    LEGACY_WORK_LOCATION_CODE, WORK_LOCATION_CODE);
            return legacy.get().workLocationId();
        }
        WorkLocationResponse created =
                workLocationService.create(workLocationRequest(branchId), principal);
        log.info("Demo baseline: created work location {}", WORK_LOCATION_CODE);
        return created.workLocationId();
    }

    private WorkLocationRequest workLocationRequest(UUID branchId) {
        return new WorkLocationRequest(
                branchId,
                WORK_LOCATION_CODE,
                WORK_LOCATION_NAME,
                "Hyderabad HQ Campus, Floor 1",
                null,
                "Hyderabad",
                "Telangana",
                "500001",
                null,
                null,
                null,
                null);
    }

    private Map<String, UUID> ensureDepartments(AuthenticatedUser principal) {
        Map<String, UUID> ids = new HashMap<>();
        for (MasterCode spec : DEPARTMENTS) {
            UUID id = departmentService
                    .list(principal, null, PageRequest.of(0, 1000)).content().stream()
                    .filter(department -> spec.code().equalsIgnoreCase(department.departmentCode()))
                    .map(DepartmentResponse::departmentId)
                    .findFirst()
                    .orElseGet(() -> {
                        DepartmentResponse created = departmentService.create(
                                new DepartmentRequest(spec.code(), spec.name(),
                                        null, "Demo " + spec.name() + " department"),
                                principal);
                        log.info("Demo baseline: created department {}", spec.name());
                        return created.departmentId();
                    });
            ids.put(spec.code(), id);
        }
        return ids;
    }

    private Map<String, UUID> ensureDesignations(AuthenticatedUser principal) {
        Map<String, UUID> ids = new HashMap<>();
        for (MasterCode spec : DESIGNATIONS) {
            UUID id = designationService
                    .list(principal, null, PageRequest.of(0, 1000)).content().stream()
                    .filter(designation -> spec.code().equalsIgnoreCase(designation.designationCode()))
                    .map(DesignationResponse::designationId)
                    .findFirst()
                    .orElseGet(() -> {
                        DesignationResponse created = designationService.create(
                                new DesignationRequest(spec.code(), spec.name(),
                                        "Demo " + spec.name() + " designation"),
                                principal);
                        log.info("Demo baseline: created designation {}", spec.name());
                        return created.designationId();
                    });
            ids.put(spec.code(), id);
        }
        return ids;
    }

    private UUID ensureEmploymentType(AuthenticatedUser principal) {
        // Check if FULL_TIME already exists
        return employmentTypeService.list(principal, null, PageRequest.of(0, 1000)).content().stream()
                .filter(et -> FULL_TIME.equalsIgnoreCase(et.employmentTypeCode()))
                .map(EmploymentTypeResponse::employmentTypeId)
                .findFirst()
                .orElseGet(() -> {
                    EmploymentTypeResponse created = employmentTypeService.create(
                            new EmploymentTypeRequest(FULL_TIME, "Full Time",
                                    "Full-time permanent employment", null, null),
                            principal);
                    log.info("Demo baseline: created employment type {}", FULL_TIME);
                    return created.employmentTypeId();
                });
    }

    private void ensureAdminProfile(
            AuthenticatedUser principal,
            Employee employee,
            Map<String, UUID> departments,
            Map<String, UUID> designations,
            UUID workLocationId,
            UUID employmentTypeId) {
        // Update the CEO (admin employee) to have proper CEO profile
        UUID execDeptId = departments.get(EXEC);
        UUID ceoDesigId = designations.get(CEO);

        LocalDate ceoDob = demographicsFor("VRE-0001").dateOfBirth();
        boolean needsUpdate = !ceoDesigId.equals(employee.getDesignationId())
                || !execDeptId.equals(employee.getDepartmentId())
                || !workLocationId.equals(employee.getWorkLocationId())
                || employmentTypeId != null && !employmentTypeId.equals(employee.getEmploymentTypeId())
                || !CEO_JOINING_DATE.equals(employee.getDateOfJoining())
                || !ceoDob.equals(employee.getDateOfBirth())
                || !"FEMALE".equals(employee.getGender());

        if (!needsUpdate) {
            return;
        }

        employeeService.update(employee.getEmployeeId(), new EmployeeRequest(
                employee.getEmployeeCode(), // VRE-0001
                "Asha",
                null,
                "Rao",
                ceoDob,
                "FEMALE",
                employee.getGenderId(),
                employee.getMaritalStatusId(),
                employee.getPersonalEmail(),
                employee.getOfficialEmail(), // asha.rao@polar.org
                employee.getContactNumber(),
                CEO_JOINING_DATE,
                execDeptId,
                ceoDesigId,
                null, // CEO has no reporting manager
                employmentTypeId,
                workLocationId,
                demographicsFor("VRE-0001").qualification(),
                BigDecimal.valueOf(demographicsFor("VRE-0001").experienceYears()),
                employee.getProfilePhotoUrl(),
                null), principal);
        log.info("Demo baseline: updated CEO profile for {}", employee.getEmployeeCode());
    }

    private Map<String, UUID> ensureEmployees(
            AuthenticatedUser principal,
            Employee adminEmployee,
            Map<String, UUID> departments,
            Map<String, UUID> designations,
            UUID employmentTypeId,
            UUID workLocationId) {

        Map<String, UUID> employeeIds = new HashMap<>();
        LocalDate joiningDate = CEO_JOINING_DATE;

        // Define all 25 employees with their properties
        List<EmployeeSpec> specs = List.of(
                // Executive (1)
                new EmployeeSpec("VRE-0001", "Asha", null, "Rao", "asha.rao@polar.org", "+91 99999 99999",
                        departments.get(EXEC), designations.get(CEO), null, joiningDate),

                // Human Resources (3)
                new EmployeeSpec("VRE-0002", "Priya", null, "Sharma", "priya.sharma@polar.org", "+91 98888 11111",
                        departments.get(HR), designations.get(HRM), "VRE-0001", joiningDate.plusDays(1)),
                new EmployeeSpec("VRE-0003", "Rahul", null, "Verma", "rahul.verma@polar.org", "+91 98888 22222",
                        departments.get(HR), designations.get(HRE), "VRE-0002", joiningDate.plusDays(2)),
                new EmployeeSpec("VRE-0004", "Neha", null, "Gupta", "neha.gupta@polar.org", "+91 98888 33333",
                        departments.get(HR), designations.get(HRE), "VRE-0002", joiningDate.plusDays(3)),

                // Engineering (9)
                new EmployeeSpec("VRE-0005", "Rohan", null, "Desai", "rohan.desai@polar.org", "+91 97777 11111",
                        departments.get(ENGINEERING), designations.get(ENGM), "VRE-0001", joiningDate.plusDays(4)),
                new EmployeeSpec("VRE-0006", "Arjun", null, "Mehta", "arjun.mehta@polar.org", "+91 97777 22222",
                        departments.get(ENGINEERING), designations.get(SWE), "VRE-0005", joiningDate.plusDays(5)),
                new EmployeeSpec("VRE-0007", "Kavya", null, "Nair", "kavya.nair@polar.org", "+91 97777 33333",
                        departments.get(ENGINEERING), designations.get(SWE), "VRE-0005", joiningDate.plusDays(6)),
                new EmployeeSpec("VRE-0008", "Siddharth", null, "Iyer", "siddharth.iyer@polar.org", "+91 97777 44444",
                        departments.get(ENGINEERING), designations.get(SWE), "VRE-0005", joiningDate.plusDays(7)),
                new EmployeeSpec("VRE-0009", "Ananya", null, "Reddy", "ananya.reddy@polar.org", "+91 97777 55555",
                        departments.get(ENGINEERING), designations.get(SWE), "VRE-0005", joiningDate.plusDays(8)),
                new EmployeeSpec("VRE-0010", "Vikram", null, "Patel", "vikram.patel@polar.org", "+91 97777 66666",
                        departments.get(ENGINEERING), designations.get(SWE), "VRE-0005", joiningDate.plusDays(9)),
                new EmployeeSpec("VRE-0011", "Meera", null, "Krishnan", "meera.krishnan@polar.org", "+91 97777 77777",
                        departments.get(ENGINEERING), designations.get(SWE), "VRE-0005", joiningDate.plusDays(10)),
                new EmployeeSpec("VRE-0012", "Rohit", null, "Agarwal", "rohit.agarwal@polar.org", "+91 97777 88888",
                        departments.get(ENGINEERING), designations.get(QAE), "VRE-0005", joiningDate.plusDays(11)),
                new EmployeeSpec("VRE-0013", "Pooja", null, "Singh", "pooja.singh@polar.org", "+91 97777 99999",
                        departments.get(ENGINEERING), designations.get(QAE), "VRE-0005", joiningDate.plusDays(12)),

                // Sales (6)
                new EmployeeSpec("VRE-0014", "Vikram", null, "Singh", "vikram.singh@polar.org", "+91 96666 11111",
                        departments.get(SALES), designations.get(SM), "VRE-0001", joiningDate.plusDays(13)),
                new EmployeeSpec("VRE-0015", "Aditi", null, "Shah", "aditi.shah@polar.org", "+91 96666 22222",
                        departments.get(SALES), designations.get(SE), "VRE-0014", joiningDate.plusDays(14)),
                new EmployeeSpec("VRE-0016", "Karan", null, "Malhotra", "karan.malhotra@polar.org", "+91 96666 33333",
                        departments.get(SALES), designations.get(SE), "VRE-0014", joiningDate.plusDays(15)),
                new EmployeeSpec("VRE-0017", "Sneha", null, "Kapoor", "sneha.kapoor@polar.org", "+91 96666 44444",
                        departments.get(SALES), designations.get(SE), "VRE-0014", joiningDate.plusDays(16)),
                new EmployeeSpec("VRE-0018", "Rajesh", null, "Joshi", "rajesh.joshi@polar.org", "+91 96666 55555",
                        departments.get(SALES), designations.get(SE), "VRE-0014", joiningDate.plusDays(17)),
                new EmployeeSpec("VRE-0019", "Deepika", null, "Rao", "deepika.rao@polar.org", "+91 96666 66666",
                        departments.get(SALES), designations.get(SE), "VRE-0014", joiningDate.plusDays(18)),

                // Marketing (6)
                new EmployeeSpec("VRE-0020", "Sneha", null, "Patel", "sneha.patel@polar.org", "+91 95555 11111",
                        departments.get(MKT), designations.get(MM), "VRE-0001", joiningDate.plusDays(19)),
                new EmployeeSpec("VRE-0021", "Amit", null, "Chopra", "amit.chopra@polar.org", "+91 95555 22222",
                        departments.get(MKT), designations.get(MS), "VRE-0020", joiningDate.plusDays(20)),
                new EmployeeSpec("VRE-0022", "Riya", null, "Bansal", "riya.bansal@polar.org", "+91 95555 33333",
                        departments.get(MKT), designations.get(MS), "VRE-0020", joiningDate.plusDays(21)),
                new EmployeeSpec("VRE-0023", "Manish", null, "Verma", "manish.verma@polar.org", "+91 95555 44444",
                        departments.get(MKT), designations.get(MS), "VRE-0020", joiningDate.plusDays(22)),
                new EmployeeSpec("VRE-0024", "Priyanka", null, "Desai", "priyanka.desai@polar.org", "+91 95555 55555",
                        departments.get(MKT), designations.get(MS), "VRE-0020", joiningDate.plusDays(23)),
                new EmployeeSpec("VRE-0025", "Akash", null, "Gupta", "akash.gupta@polar.org", "+91 95555 66666",
                        departments.get(MKT), designations.get(MS), "VRE-0020", joiningDate.plusDays(24))
        );

        // Build a map of employee code -> employee ID for manager references
        Map<String, UUID> codeToId = new HashMap<>();
        codeToId.put("VRE-0001", adminEmployee.getEmployeeId()); // CEO already exists

        for (EmployeeSpec spec : specs) {
            String code = spec.employeeCode();
            if (code.equals("VRE-0001")) {
                employeeIds.put(code, adminEmployee.getEmployeeId());
                continue;
            }

            UUID managerId = codeToId.get(spec.reportingManagerCode());
            if (managerId == null) {
                log.warn("Demo baseline: manager {} not found for employee {}", spec.reportingManagerCode(), code);
                continue;
            }

            UUID employeeId = createOrGetEmployee(principal, spec, managerId, employmentTypeId, workLocationId);
            employeeIds.put(code, employeeId);
            codeToId.put(code, employeeId);
        }

        return employeeIds;
    }

    private UUID createOrGetEmployee(
            AuthenticatedUser principal,
            EmployeeSpec spec,
            UUID managerId,
            UUID employmentTypeId,
            UUID workLocationId) {

        UUID tenantId = principal.tenantId();

        // First check if employee already exists (outside transaction to avoid rollback issues)
        var existingPage = employeeService.list(principal, spec.employeeCode(), null, null, null, null, null, PageRequest.of(0, 1));
        if (!existingPage.content().isEmpty()) {
            UUID existingId = existingPage.content().get(0).employeeId();
            syncDemoDemographics(tenantId, existingId, spec.employeeCode(), principal);
            return existingId;
        }

        // Employee doesn't exist, create it within a transaction
        return transactionCallback.executeInTenant(tenantId, () -> {
            Demographic demographic = demographicsFor(spec.employeeCode());
            EmployeeRequest request = new EmployeeRequest(
                    spec.employeeCode(),
                    spec.firstName(),
                    spec.middleName(),
                    spec.lastName(),
                    demographic.dateOfBirth(),
                    demographic.gender(),
                    null, // genderId
                    null, // maritalStatusId
                    null, // personalEmail
                    spec.email(),
                    spec.contactNumber(),
                    joiningDateFor(spec.employeeCode()),
                    spec.departmentId(),
                    spec.designationId(),
                    managerId,
                    employmentTypeId,
                    workLocationId,
                    demographic.qualification(),
                    BigDecimal.valueOf(demographic.experienceYears()),
                    null, // profilePhotoUrl
                    null // employeeCategoryId
            );
            return employeeService.create(request, principal).employeeId();
        });
    }

    /**
     * Corrects the demographics and joining date of a seeded employee without
     * emitting an audit event for every baseline row. Direct SQL is used only
     * for this demo-baseline convergence step.
     */
    private void syncDemoDemographics(
            UUID tenantId, UUID employeeId, String employeeCode, AuthenticatedUser principal) {
        Demographic demographic = demographicsFor(employeeCode);
        transactionCallback.executeInTenant(tenantId, () -> {
            entityManager.createNativeQuery("""
                            UPDATE polar_emp.emp_employees
                            SET date_of_birth = ?1,
                                gender = ?2,
                                qualification = ?3,
                                work_experience_years = ?4,
                                date_of_joining = ?5,
                                updated_by = ?6,
                                updated_at = now(),
                                row_version = row_version + 1
                            WHERE employee_id = ?7
                              AND tenant_id = ?8
                              AND is_deleted = FALSE
                            """)
                    .setParameter(1, demographic.dateOfBirth())
                    .setParameter(2, demographic.gender())
                    .setParameter(3, demographic.qualification())
                    .setParameter(4, BigDecimal.valueOf(demographic.experienceYears()))
                    .setParameter(5, joiningDateFor(employeeCode))
                    .setParameter(6, principal.userId())
                    .setParameter(7, employeeId)
                    .setParameter(8, tenantId)
                    .executeUpdate();
            return null;
        });
    }

    private void ensureTenantUsersAndRoles(
            UUID tenantId,
            AuthenticatedUser principal,
            Map<String, UUID> employees,
            Map<String, UUID> departments,
            Map<String, UUID> designations) {

        // Role codes
        final String TENANT_ADMIN = "TENANT_ADMIN";
        final String HR_ADMIN = "HR_ADMIN";
        final String MANAGER = "MANAGER";
        final String EMPLOYEE = "EMPLOYEE";

        // Pre-fetch role IDs
        UUID tenantAdminRoleId = findRoleId(TENANT_ADMIN);
        UUID hrAdminRoleId = findRoleId(HR_ADMIN);
        UUID managerRoleId = findRoleId(MANAGER);
        UUID employeeRoleId = findRoleId(EMPLOYEE);

        // Define role assignments per employee code
        Map<String, String> roleAssignments = Map.ofEntries(
                Map.entry("VRE-0001", TENANT_ADMIN),   // CEO
                Map.entry("VRE-0002", HR_ADMIN),       // HR Manager
                Map.entry("VRE-0003", EMPLOYEE),       // HR Executive
                Map.entry("VRE-0004", EMPLOYEE),       // HR Executive
                Map.entry("VRE-0005", MANAGER),        // Engineering Manager
                Map.entry("VRE-0006", EMPLOYEE),       // SWE
                Map.entry("VRE-0007", EMPLOYEE),       // SWE
                Map.entry("VRE-0008", EMPLOYEE),       // SWE
                Map.entry("VRE-0009", EMPLOYEE),       // SWE
                Map.entry("VRE-0010", EMPLOYEE),       // SWE
                Map.entry("VRE-0011", EMPLOYEE),       // SWE
                Map.entry("VRE-0012", EMPLOYEE),       // QAE
                Map.entry("VRE-0013", EMPLOYEE),       // QAE
                Map.entry("VRE-0014", MANAGER),        // Sales Manager
                Map.entry("VRE-0015", EMPLOYEE),       // SE
                Map.entry("VRE-0016", EMPLOYEE),       // SE
                Map.entry("VRE-0017", EMPLOYEE),       // SE
                Map.entry("VRE-0018", EMPLOYEE),       // SE
                Map.entry("VRE-0019", EMPLOYEE),       // SE
                Map.entry("VRE-0020", MANAGER),        // Marketing Manager
                Map.entry("VRE-0021", EMPLOYEE),       // MS
                Map.entry("VRE-0022", EMPLOYEE),       // MS
                Map.entry("VRE-0023", EMPLOYEE),       // MS
                Map.entry("VRE-0024", EMPLOYEE),       // MS
                Map.entry("VRE-0025", EMPLOYEE)        // MS
        );

        transactionCallback.executeInTenant(tenantId, () -> {
            for (Map.Entry<String, UUID> entry : employees.entrySet()) {
                String empCode = entry.getKey();
                UUID employeeId = entry.getValue();

                // Get employee details
                Pageable pageable = PageRequest.of(0, 1);
                var page = employeeService.list(principal, empCode, null, null, null, null, null, pageable);
                EmployeeSummaryResponse employee = page.content().stream().findFirst().orElse(null);
                if (employee == null) {
                    log.warn("Demo baseline: employee {} not found for tenant user creation", empCode);
                    continue;
                }

                String email = employee.officialEmail();
                String roleCode = roleAssignments.get(empCode);

                // Check if tenant user already exists
                if (tenantUserRepository.existsByTenantIdAndEmailIgnoreCaseAndIsDeletedFalse(tenantId, email)) {
                    // User exists, ensure role assignment
                    TenantUser existingUser = tenantUserRepository
                            .findByTenantIdAndEmailIgnoreCaseAndIsDeletedFalse(tenantId, email)
                            .orElse(null);
                    if (existingUser != null) {
                        ensureRoleAssignment(tenantId, existingUser.getTenantUserId(), roleCode);
                        if (!existingUser.isEmailVerified()) {
                            existingUser.markEmailVerified();
                            tenantUserRepository.saveAndFlush(existingUser);
                        }
                    }
                    continue;
                }

                // Create tenant user
                TenantUser user = new TenantUser(
                        UUID.randomUUID(),
                        tenantId,
                        email,
                        passwordEncoder.encode(demoPassword),
                        employee.firstName() + " " + employee.lastName(),
                        TENANT_ADMIN.equals(roleCode), // isTenantAdmin flag
                        employeeId); // Use employeeId as actorId for creation
                // Demo accounts must be usable immediately; the demo seeder
                // provisions them already verified.
                user.markEmailVerified();

                tenantUserRepository.saveAndFlush(user);

                // Link employee to tenant user
                transactionCallback.executeInTenant(tenantId, () -> {
                    employeeRepository.findActiveById(employeeId)
                            .ifPresent(emp -> {
                                emp.linkTenantUser(user.getTenantUserId(), employeeId);
                                employeeRepository.saveAndFlush(emp);
                            });
                    return null;
                });

                // Assign role
                UUID roleId = switch (roleCode) {
                    case TENANT_ADMIN -> tenantAdminRoleId;
                    case HR_ADMIN -> hrAdminRoleId;
                    case MANAGER -> managerRoleId;
                    default -> employeeRoleId;
                };
                insertRoleAssignment(tenantId, user.getTenantUserId(), roleId, employeeId);

                log.info("Demo baseline: created tenant user {} with role {}", email, roleCode);
            }
            return null;
        });
    }

    private UUID findRoleId(String code) {
        Object result = entityManager
                .createNativeQuery("""
                        SELECT role_id
                        FROM polar_iam.iam_roles
                        WHERE code = ?1 AND tenant_id IS NULL AND is_deleted = FALSE
                        """)
                .setParameter(1, code)
                .getSingleResult();
        return UUID.fromString(result.toString());
    }

    private void ensureRoleAssignment(UUID tenantId, UUID tenantUserId, String roleCode) {
        UUID roleId = findRoleId(roleCode);
        // Check if assignment already exists
        List<?> existing = entityManager
                .createNativeQuery("""
                        SELECT 1 FROM polar_iam.iam_user_role_assignments
                        WHERE tenant_id = ?1 AND tenant_user_id = ?2 AND role_id = ?3 AND is_deleted = FALSE
                        """)
                .setParameter(1, tenantId)
                .setParameter(2, tenantUserId)
                .setParameter(3, roleId)
                .getResultList();
        if (existing.isEmpty()) {
            insertRoleAssignment(tenantId, tenantUserId, roleId, tenantUserId);
        }
    }

    private void insertRoleAssignment(UUID tenantId, UUID tenantUserId, UUID roleId, UUID actorId) {
        entityManager
                .createNativeQuery("""
                        INSERT INTO polar_iam.iam_user_role_assignments
                            (user_role_assignment_id, tenant_id, tenant_user_id, role_id, created_by, updated_by)
                        VALUES (?1, ?2, ?3, ?4, ?5, ?5)
                        """)
                .setParameter(1, UUID.randomUUID())
                .setParameter(2, tenantId)
                .setParameter(3, tenantUserId)
                .setParameter(4, roleId)
                .setParameter(5, actorId)
                .executeUpdate();
    }

    private void ensureTeams(
            AuthenticatedUser principal,
            Map<String, UUID> departments,
            Map<String, UUID> employees) {

        // Create teams for each department
        Map<String, String> teamSpecs = Map.of(
                "EXEC-CORE", "Executive Leadership",
                "HR-CORE", "Human Resources Core",
                "ENG-CORE", "Engineering Core",
                "SALES-CORE", "Sales Core",
                "MKT-CORE", "Marketing Core"
        );

        for (Map.Entry<String, String> entry : teamSpecs.entrySet()) {
            String teamCode = entry.getKey();
            String teamName = entry.getValue();
            String deptCode = teamCode.split("-")[0];

            UUID departmentId = departments.get(deptCode);
            if (departmentId == null) continue;

            // Find lead for this team (manager of the department)
            String leadCode = switch (deptCode) {
                case "EXEC" -> "VRE-0001";
                case "HR" -> "VRE-0002";
                case "ENG" -> "VRE-0005";
                case "SALES" -> "VRE-0014";
                case "MKT" -> "VRE-0020";
                default -> null;
            };

            UUID leadEmployeeId = leadCode != null ? employees.get(leadCode) : null;

            teamService.list(principal, null, null, PageRequest.of(0, 1000)).content().stream()
                    .filter(team -> teamCode.equalsIgnoreCase(team.teamCode()))
                    .findFirst()
                    .orElseGet(() -> {
                        TeamResponse created = teamService.create(new TeamRequest(
                                teamCode,
                                teamName,
                                null,
                                null,
                                departmentId,
                                leadEmployeeId,
                                "Demo " + teamName + " team"), principal);
                        log.info("Demo baseline: created team {}", teamName);
                        return created;
                    });
        }

        // Add members to teams
        Map<String, List<String>> teamMembers = Map.of(
                "EXEC-CORE", List.of("VRE-0001"),
                "HR-CORE", List.of("VRE-0002", "VRE-0003", "VRE-0004"),
                "ENG-CORE", List.of("VRE-0005", "VRE-0006", "VRE-0007", "VRE-0008", "VRE-0009", "VRE-0010", "VRE-0011", "VRE-0012", "VRE-0013"),
                "SALES-CORE", List.of("VRE-0014", "VRE-0015", "VRE-0016", "VRE-0017", "VRE-0018", "VRE-0019"),
                "MKT-CORE", List.of("VRE-0020", "VRE-0021", "VRE-0022", "VRE-0023", "VRE-0024", "VRE-0025")
        );

        for (Map.Entry<String, List<String>> entry : teamMembers.entrySet()) {
            String teamCode = entry.getKey();
            List<String> memberCodes = entry.getValue();

            UUID teamId = teamService.list(principal, null, null, PageRequest.of(0, 1000)).content().stream()
                    .filter(team -> teamCode.equalsIgnoreCase(team.teamCode()))
                    .map(TeamResponse::teamId)
                    .findFirst()
                    .orElse(null);

            if (teamId == null) continue;

            for (String memberCode : memberCodes) {
                UUID employeeId = employees.get(memberCode);
                if (employeeId == null) continue;

                String role = memberCode.equals(switch (teamCode) {
                    case "EXEC-CORE" -> "VRE-0001";
                    case "HR-CORE" -> "VRE-0002";
                    case "ENG-CORE" -> "VRE-0005";
                    case "SALES-CORE" -> "VRE-0014";
                    case "MKT-CORE" -> "VRE-0020";
                    default -> "";
                }) ? "LEAD" : "MEMBER";

                List<TeamMemberResponse> members = teamMemberService.list(teamId, principal);
                boolean alreadyMember = members.stream()
                        .anyMatch(m -> employeeId.equals(m.employeeId()) && m.effectiveTo() == null);
                if (!alreadyMember) {
                    teamMemberService.add(teamId, new TeamMemberRequest(
                            employeeId, role, LocalDate.now(), null), principal);
                    log.info("Demo baseline: added {} as {} to team {}", memberCode, role, teamCode);
                }
            }
        }
    }

    private UUID ensureShift(
            AuthenticatedUser principal, UUID workLocationId) {
        return shiftService.list(principal, null, null, null, PageRequest.of(0, 1000))
                .content().stream()
                .filter(shift -> SHIFT_CODE.equalsIgnoreCase(shift.shiftCode()))
                .map(ShiftResponse::shiftId)
                .findFirst()
                .orElseGet(() -> {
                    ShiftResponse created = shiftService.create(new ShiftRequest(
                            SHIFT_CODE,
                            SHIFT_NAME,
                            LocalTime.of(9, 0),
                            LocalTime.of(18, 0),
                            60,
                            10,
                            List.of(1, 2, 3, 4, 5),
                            workLocationId,
                            null, // No department restriction - applicable to all departments
                            "Demo general shift 09:00-18:00",
                            true), principal);
                    log.info("Demo baseline: created shift {}", SHIFT_NAME);
                    return created.shiftId();
                });
    }

    /**
     * Bulk baseline shift assignment. Direct inserts plus one summary audit
     * event replace 25 identical "Shift assigned" rows in Recent activity
     * (TA-20). Existing demo assignments are backdated so historical
     * attendance can resolve the shift.
     */
    private void ensureShiftAssignments(
            UUID tenantId,
            AuthenticatedUser principal,
            Map<String, UUID> employees,
            UUID shiftId) {
        int created = transactionCallback.executeInTenant(tenantId, () -> {
            int inserted = 0;
            for (UUID employeeId : employees.values()) {
                List<ShiftAssignment> history =
                        shiftAssignmentRepository.findHistory(employeeId);
                ShiftAssignment current = history.stream()
                        .filter(assignment -> assignment.getEffectiveTo() == null)
                        .findFirst()
                        .orElse(null);
                if (current == null) {
                    shiftAssignmentRepository.saveAndFlush(new ShiftAssignment(
                            tenantId,
                            employeeId,
                            shiftId,
                            SHIFT_EFFECTIVE_FROM,
                            null,
                            principal.userId(),
                            "Demo baseline shift assignment"));
                    inserted++;
                } else if (current.getEffectiveFrom().isAfter(SHIFT_EFFECTIVE_FROM)
                        && history.size() == 1) {
                    entityManager.createNativeQuery("""
                                    UPDATE polar_shift.shift_assignments
                                    SET effective_from = ?1,
                                        updated_by = ?2,
                                        updated_at = now(),
                                        row_version = row_version + 1
                                    WHERE shift_assignment_id = ?3
                                      AND tenant_id = ?4
                                    """)
                            .setParameter(1, SHIFT_EFFECTIVE_FROM)
                            .setParameter(2, principal.userId())
                            .setParameter(3, current.getShiftAssignmentId())
                            .setParameter(4, tenantId)
                            .executeUpdate();
                }
            }
            if (inserted > 0) {
                auditService.record("SHIFT_ASSIGNED", "SHIFT", shiftId,
                        Map.of("shiftCode", SHIFT_CODE, "employeeCount", employees.size()));
            }
            return inserted;
        });
        log.info("Demo baseline: shift {} assigned to {} employees ({} new)",
                SHIFT_NAME, employees.size(), created);
    }

    private void ensureLeaveBalancesForAll(
            AuthenticatedUser principal,
            Map<String, UUID> employees) {

        int year = LocalDate.now().getYear();
        // The initialize method creates balances for ALL employees in the tenant
        LeaveBalanceInitializeResponse result = leaveBalanceService.initialize(year, principal);
        if (result.created() > 0) {
            log.info("Demo baseline: initialized {} leave balances for {}", result.created(), year);
        }
    }

    private void ensureDemoLeaveRequests(
            UUID tenantId,
            AuthenticatedUser principal,
            Map<String, UUID> employees) {

        // Create a leave request for an employee (not the CEO) that the CEO can approve
        // Let's have an HR Executive apply for leave, which the HR Manager can approve
        UUID hrExecutiveId = employees.get("VRE-0003");
        if (hrExecutiveId == null) return;

        boolean hasAnyRequest = transactionCallback.executeInTenant(tenantId,
                () -> !leaveRequestRepository.findForEmployee(hrExecutiveId).isEmpty());
        if (hasAnyRequest) {
            return;
        }

        LeaveType casual = transactionCallback.executeInTenant(tenantId,
                () -> leaveTypeRepository.findActiveByCode("CASUAL").orElse(null));
        if (casual == null) {
            log.warn("Demo baseline: leave type CASUAL is missing; no sample leave request created");
            return;
        }

        LocalDate start = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        LocalDate end = start.plusDays(1);
        if (start.getYear() != LocalDate.now().getYear()) {
            LeaveBalanceInitializeResponse result =
                    leaveBalanceService.initialize(start.getYear(), principal);
            if (result.created() > 0) {
                log.info("Demo baseline: initialized {} leave balances for {}",
                        result.created(), start.getYear());
            }
        }

        try {
            // We need to apply as the HR Executive, so create a principal for them
            UUID hrExecTenantUserId = transactionCallback.executeInTenant(tenantId, () -> {
                Pageable pageable = PageRequest.of(0, 1);
                var page = employeeService.list(principal, "VRE-0003", null, null, null, null, null, pageable);
                EmployeeSummaryResponse emp = page.content().stream().findFirst().orElse(null);
                if (emp == null) return null;
                // Get the full employee entity to access tenantUserId
                return employeeRepository.findActiveById(emp.employeeId())
                        .map(Employee::getTenantUserId)
                        .orElse(null);
            });

            if (hrExecTenantUserId != null) {
                AuthenticatedUser hrExecPrincipal = new AuthenticatedUser(
                        hrExecTenantUserId,
                        tenantId,
                        "rahul.verma@polar.org",
                        List.of("EMPLOYEE"),
                        List.of());

                runAs(hrExecPrincipal, () -> {
                    leaveRequestService.apply(new LeaveApplyRequest(
                            casual.getLeaveTypeId(),
                            start,
                            end,
                            false,
                            null,
                            DEMO_LEAVE_REASON), hrExecPrincipal);
                    return null;
                });
                log.info("Demo baseline: applied sample casual leave {} to {} for employee VRE-0003", start, end);
            }
        } catch (BusinessException exception) {
            log.warn("Demo baseline: sample leave request was not created ({}): {}",
                    exception.getCode(), exception.getMessage());
        }
    }

    /**
     * Gives the sample Sick policy a two-stage manager-then-HR workflow so the
     * demo can show a request waiting at the HR stage.
     */
    private void ensureTwoStageSickWorkflow(AuthenticatedUser principal) {
        LeaveType sick = transactionCallback.executeInTenant(principal.tenantId(),
                () -> leaveTypeRepository.findActiveByCode("SICK").orElse(null));
        if (sick == null) {
            log.warn("Demo baseline: SICK leave type missing; two-stage workflow skipped");
            return;
        }
        LeavePolicyResponse policy = leavePolicyService.list(sick.getLeaveTypeId(), null, principal)
                .stream().findFirst().orElse(null);
        if (policy == null) {
            return;
        }
        if (!policy.requiresHrFinalApproval()) {
            leavePolicyService.update(policy.leavePolicyId(), new LeavePolicyRequest(
                    policy.leaveTypeId(),
                    policy.leaveCategoryId(),
                    policy.annualEntitlementDays(),
                    policy.accrualFrequency(),
                    policy.carryForwardEnabled(),
                    policy.maxCarryForwardDays(),
                    policy.maxConsecutiveDays(),
                    policy.halfDayAllowed(),
                    policy.allowsNegativeBalance(),
                    policy.requiresManagerApproval(),
                    true,
                    policy.applicableWorkLocationId(),
                    policy.effectiveFrom(),
                    policy.effectiveTo(),
                    policy.active(),
                    policy.applicableEmployeeCategoryId(),
                    policy.applicableEstablishmentTypeId(),
                    policy.applicableState(),
                    policy.sandwichRuleEnabled()), principal);
        }
        LeaveWorkflowResponse workflow = leaveWorkflowService.get(
                policy.leavePolicyId(), principal);
        if (workflow.stages() != null && workflow.stages().size() >= 2) {
            return;
        }
        leaveWorkflowService.update(policy.leavePolicyId(),
                new LeaveWorkflowUpdateRequest(
                        workflow.workflowTemplateId(),
                        List.of(
                                new LeaveWorkflowStageRequest(1,
                                        "Reporting manager approval",
                                        "MANAGER",
                                        objectMapper.createObjectNode(),
                                        true, 48, false),
                                new LeaveWorkflowStageRequest(2,
                                        "HR approval",
                                        "HR",
                                        objectMapper.createObjectNode(),
                                        true, 48, false))),
                principal);
        log.info("Demo baseline: Sick leave now uses a manager + HR workflow");
    }

    private void ensureHolidays(
            UUID tenantId, AuthenticatedUser principal, UUID workLocationId) {
        List<HolidaySpec> holidays = List.of(
                new HolidaySpec(LocalDate.of(2026, 12, 25), "Christmas Day", null,
                        "Christmas holiday"),
                new HolidaySpec(LocalDate.of(2027, 1, 1), "New Year's Day", null,
                        "New Year holiday"),
                new HolidaySpec(LocalDate.of(2027, 1, 26), "Republic Day", null,
                        "National holiday"),
                new HolidaySpec(LocalDate.of(2027, 3, 4), "Holi", null,
                        "Festival of colours"),
                new HolidaySpec(LocalDate.of(2027, 4, 14), "Dr. Ambedkar Jayanti", null,
                        "National holiday"),
                new HolidaySpec(LocalDate.of(2027, 8, 15), "Independence Day", null,
                        "National holiday"),
                new HolidaySpec(LocalDate.of(2027, 10, 21), "Diwali", null,
                        "Festival of lights"),
                new HolidaySpec(LocalDate.of(2027, 2, 19),
                        "Chhatrapati Shivaji Maharaj Jayanti", workLocationId,
                        "Hyderabad location holiday"));

        int created = transactionCallback.executeInTenant(tenantId, () -> {
            int inserted = 0;
            for (HolidaySpec spec : holidays) {
                boolean exists = attendanceHolidayRepository
                        .findForRange(spec.date(), spec.date()).stream()
                        .anyMatch(holiday -> java.util.Objects.equals(
                                holiday.getApplicableWorkLocationId(),
                                spec.workLocationId()));
                if (exists) {
                    continue;
                }
                attendanceHolidayRepository.saveAndFlush(new AttendanceHoliday(
                        tenantId,
                        spec.date(),
                        spec.name(),
                        spec.workLocationId(),
                        null,
                        null,
                        null,
                        null,
                        spec.description(),
                        "PUBLIC",
                        principal.userId()));
                inserted++;
            }
            return inserted;
        });
        if (created > 0) {
            log.info("Demo baseline: seeded {} holidays", created);
        }
    }

    /**
     * Seeds the last ten working days for every employee with a realistic mix:
     * mostly present, some late arrivals, one half-day, one absence and one
     * work-from-home day. Records link the GEN shift snapshot directly.
     */
    private void ensureAttendanceHistory(
            UUID tenantId,
            AuthenticatedUser principal,
            Map<String, UUID> employees,
            UUID shiftId,
            UUID workLocationId) {
        List<LocalDate> dates = recentWorkingDates(DEMO_ATTENDANCE_DAYS);
        int created = transactionCallback.executeInTenant(tenantId, () -> {
            int inserted = 0;
            for (Map.Entry<String, UUID> entry : employees.entrySet()) {
                int number = employeeNumber(entry.getKey());
                UUID employeeId = entry.getValue();
                for (int dayIndex = 0; dayIndex < dates.size(); dayIndex++) {
                    LocalDate date = dates.get(dayIndex);
                    // PA-07: only insert missing rows. Existing rows may hold
                    // HR corrections or self punches and must not be rewritten.
                    if (attendanceRecordRepository
                            .findActiveByEmployeeAndDate(employeeId, date)
                            .isPresent()) {
                        continue;
                    }
                    if (!attendanceHolidayRepository.findForRange(date, date).isEmpty()) {
                        continue;
                    }
                    AttendanceRecord record = new AttendanceRecord(
                            tenantId, employeeId, date, principal.userId());
                    Instant expectedStart = LocalDateTime.of(date, LocalTime.of(9, 0))
                            .atZone(DEMO_ZONE).toInstant();
                    Instant expectedEnd = LocalDateTime.of(date, LocalTime.of(18, 0))
                            .atZone(DEMO_ZONE).toInstant();
                    record.applySnapshot(
                            shiftId, SHIFT_CODE, SHIFT_NAME,
                            LocalTime.of(9, 0), LocalTime.of(18, 0), false,
                            expectedStart, expectedEnd, 60);

                    String status;
                    Instant checkIn = null;
                    Instant checkOut = null;
                    Integer workedMinutes = null;
                    int lateMinutes = 0;
                    if (number == 11 && dayIndex == 0) {
                        status = AttendanceRecord.STATUS_ABSENT;
                    } else if (number == 12 && dayIndex == 0) {
                        status = AttendanceRecord.STATUS_HALF_DAY;
                        checkIn = expectedStart;
                        checkOut = LocalDateTime.of(date, LocalTime.of(13, 30))
                                .atZone(DEMO_ZONE).toInstant();
                        workedMinutes = 210;
                    } else if (number == 6 && dayIndex == 1) {
                        status = AttendanceRecord.STATUS_WORK_FROM_HOME;
                        checkIn = LocalDateTime.of(date, LocalTime.of(9, 5))
                                .atZone(DEMO_ZONE).toInstant();
                        checkOut = LocalDateTime.of(date, LocalTime.of(18, 10))
                                .atZone(DEMO_ZONE).toInstant();
                        workedMinutes = 485;
                    } else {
                        status = AttendanceRecord.STATUS_PRESENT;
                        int lateOffset = number % 7 == 3 ? 37 : 2;
                        checkIn = LocalDateTime.of(date, LocalTime.of(9, 0))
                                .plusMinutes(lateOffset)
                                .atZone(DEMO_ZONE).toInstant();
                        checkOut = LocalDateTime.of(date, LocalTime.of(18, 5))
                                .atZone(DEMO_ZONE).toInstant();
                        lateMinutes = lateOffset > 10 ? lateOffset - 10 : 0;
                        workedMinutes = (int) java.time.Duration.between(
                                checkIn, checkOut).toMinutes() - 60;
                    }
                    record.applyValues(
                            status, checkIn, checkOut,
                            checkIn == null ? null : AttendanceRecord.SOURCE_HR_MANUAL,
                            checkOut == null ? null : AttendanceRecord.SOURCE_HR_MANUAL,
                            workedMinutes, lateMinutes, 0,
                            "Demo baseline attendance", principal.userId());
                    attendanceRecordRepository.saveAndFlush(record);
                    inserted++;
                }
            }
            return inserted;
        });
        if (created > 0) {
            log.info("Demo baseline: inserted {} missing attendance records", created);
        }
    }

    private void ensurePendingApprovalStories(
            UUID tenantId,
            AuthenticatedUser principal,
            Map<String, UUID> employees) {
        LeaveType casual = transactionCallback.executeInTenant(tenantId,
                () -> leaveTypeRepository.findActiveByCode("CASUAL").orElse(null));
        LeaveType sick = transactionCallback.executeInTenant(tenantId,
                () -> leaveTypeRepository.findActiveByCode("SICK").orElse(null));
        if (casual == null || sick == null) {
            log.warn("Demo baseline: CASUAL/SICK leave types missing; pending stories skipped");
            return;
        }

        LocalDate first = nextWeekday(LocalDate.now(DEMO_ZONE).plusDays(7));
        List<PendingStory> stories = List.of(
                new PendingStory("VRE-0006", casual.getLeaveTypeId(), first,
                        "Family function in Bengaluru", false),
                new PendingStory("VRE-0015", sick.getLeaveTypeId(),
                        nextWeekday(first.plusDays(7)), "Viral fever, doctor advised rest", true),
                new PendingStory("VRE-0021", sick.getLeaveTypeId(),
                        nextWeekday(first.plusDays(14)), "Medical check-up and recovery", true));

        cancelStalePendingLeaveRequests(tenantId, principal, stories, employees);

        for (PendingStory story : stories) {
            UUID employeeId = employees.get(story.employeeCode());
            if (employeeId == null) {
                continue;
            }
            LocalDate start = story.startDate();
            LocalDate end = storyEnd(start);
            boolean alreadyPending = transactionCallback.executeInTenant(tenantId,
                    () -> leaveRequestRepository.findForEmployee(employeeId).stream()
                            .anyMatch(request -> LeaveRequest.STATUS_PENDING.equals(
                                    request.getRequestStatus())
                                    && start.equals(request.getStartDate())
                                    && end.equals(request.getEndDate())));
            if (alreadyPending) {
                continue;
            }
            if (start.getYear() != LocalDate.now(DEMO_ZONE).getYear()) {
                leaveBalanceService.initialize(start.getYear(), principal);
            }
            AuthenticatedUser employee = employeePrincipal(tenantId, employeeId, "EMPLOYEE");
            if (employee == null) {
                continue;
            }
            try {
                LeaveRequest created = transactionCallback.executeInTenant(tenantId, () -> {
                    runAs(employee, () -> leaveRequestService.apply(new LeaveApplyRequest(
                            story.leaveTypeId(), start, end, false, null,
                            story.reason()), employee));
                    return leaveRequestRepository.findForEmployee(employeeId).stream()
                            .filter(request -> LeaveRequest.STATUS_PENDING.equals(
                                    request.getRequestStatus()))
                            .findFirst()
                            .orElse(null);
                });
                if (created != null && story.hrStage()) {
                    UUID managerId = transactionCallback.executeInTenant(tenantId,
                            () -> employeeRepository.findActiveById(employeeId)
                                    .map(employeeEntity -> employeeEntity.getReportingManagerId())
                                    .orElse(null));
                    AuthenticatedUser manager = managerId == null ? null
                            : employeePrincipal(tenantId, managerId, "MANAGER");
                    if (manager != null) {
                        runAs(manager, () -> leaveRequestService.approve(
                                created.getLeaveRequestId(),
                                new LeaveReviewRequest("Approved by reporting manager"),
                                manager));
                    }
                }
            } catch (BusinessException exception) {
                log.warn("Demo baseline: pending leave story for {} skipped ({}): {}",
                        story.employeeCode(), exception.getCode(), exception.getMessage());
            }
        }
    }

    /**
     * Older demo seeds left unrelated pending leave requests behind. The demo
     * contract is exactly three approval stories, so any other pending request
     * in the tenant is cancelled once. The update is idempotent because only
     * pending rows are touched.
     */
    private void cancelStalePendingLeaveRequests(
            UUID tenantId,
            AuthenticatedUser principal,
            List<PendingStory> stories,
            Map<String, UUID> employees) {
        Set<String> expected = new HashSet<>();
        for (PendingStory story : stories) {
            UUID employeeId = employees.get(story.employeeCode());
            if (employeeId != null) {
                expected.add(storyKey(employeeId, story.startDate(), storyEnd(story.startDate())));
            }
        }
        int cancelled = transactionCallback.executeInTenant(tenantId, () -> {
            @SuppressWarnings("unchecked")
            List<Object[]> rows = entityManager.createNativeQuery("""
                    SELECT leave_request_id, employee_id, start_date, end_date
                    FROM polar_lev.lev_leave_requests
                    WHERE tenant_id = ?1 AND request_status = 'PENDING'
                    """)
                    .setParameter(1, tenantId)
                    .getResultList();
            int count = 0;
            for (Object[] row : rows) {
                UUID requestId = UUID.fromString(row[0].toString());
                UUID employeeId = UUID.fromString(row[1].toString());
                LocalDate start = LocalDate.parse(row[2].toString());
                LocalDate end = LocalDate.parse(row[3].toString());
                if (expected.contains(storyKey(employeeId, start, end))) {
                    continue;
                }
                count += entityManager.createNativeQuery("""
                        UPDATE polar_lev.lev_leave_requests
                        SET request_status = 'CANCELLED',
                            cancelled_at = now(),
                            cancelled_by = ?1,
                            cancellation_reason = ?2,
                            current_stage_order = NULL,
                            updated_at = now(),
                            updated_by = ?1
                        WHERE leave_request_id = ?3 AND tenant_id = ?4
                        """)
                        .setParameter(1, principal.userId())
                        .setParameter(2, "Superseded by refreshed demo baseline")
                        .setParameter(3, requestId)
                        .setParameter(4, tenantId)
                        .executeUpdate();
            }
            return count;
        });
        if (cancelled > 0) {
            log.info("Demo baseline: cancelled {} stale pending leave request(s)", cancelled);
        }
    }

    static LocalDate storyEnd(LocalDate start) {
        LocalDate end = start.plusDays(1);
        while (end.getDayOfWeek() == DayOfWeek.SATURDAY
                || end.getDayOfWeek() == DayOfWeek.SUNDAY) {
            end = end.plusDays(1);
        }
        // Leave requests must start and end in the same calendar year; near
        // year-end keep the story on its start day instead of crossing over.
        if (end.getYear() != start.getYear()) {
            return start;
        }
        return end;
    }

    private String storyKey(UUID employeeId, LocalDate start, LocalDate end) {
        return employeeId + "|" + start + "|" + end;
    }

    private void ensurePendingRegularization(
            UUID tenantId,
            AuthenticatedUser principal,
            Map<String, UUID> employees) {
        UUID employeeId = employees.get("VRE-0009");
        if (employeeId == null) {
            return;
        }
        AuthenticatedUser employee = employeePrincipal(tenantId, employeeId, "EMPLOYEE");
        if (employee == null) {
            return;
        }
        LocalDate date = previousWorkingDate(LocalDate.now(DEMO_ZONE).minusDays(1));
        try {
            runAs(employee, () -> regularizationService.create(
                    new AttendanceRegularizationCreateRequest(
                            date,
                            LocalDateTime.of(date, LocalTime.of(9, 15)),
                            null,
                            "Forgot to punch in on time (demo baseline)"),
                    employee));
            log.info("Demo baseline: seeded one pending regularization for {}", date);
        } catch (BusinessException exception) {
            log.debug("Demo baseline: regularization not seeded ({}): {}",
                    exception.getCode(), exception.getMessage());
        }
    }

    private AuthenticatedUser employeePrincipal(
            UUID tenantId, UUID employeeId, String role) {
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = employeeRepository.findActiveById(employeeId).orElse(null);
            if (employee == null || employee.getTenantUserId() == null) {
                return null;
            }
            return new AuthenticatedUser(
                    employee.getTenantUserId(),
                    tenantId,
                    employee.getOfficialEmail(),
                    List.of(role),
                    List.of());
        });
    }

    private List<LocalDate> recentWorkingDates(int count) {
        List<LocalDate> dates = new ArrayList<>();
        LocalDate cursor = LocalDate.now(DEMO_ZONE);
        while (dates.size() < count) {
            if (cursor.getDayOfWeek() != DayOfWeek.SATURDAY
                    && cursor.getDayOfWeek() != DayOfWeek.SUNDAY) {
                dates.add(cursor);
            }
            cursor = cursor.minusDays(1);
        }
        return dates;
    }

    private LocalDate previousWorkingDate(LocalDate date) {
        LocalDate cursor = date;
        while (cursor.getDayOfWeek() == DayOfWeek.SATURDAY
                || cursor.getDayOfWeek() == DayOfWeek.SUNDAY) {
            cursor = cursor.minusDays(1);
        }
        return cursor;
    }

    private LocalDate nextWeekday(LocalDate date) {
        LocalDate cursor = date;
        while (cursor.getDayOfWeek() == DayOfWeek.SATURDAY
                || cursor.getDayOfWeek() == DayOfWeek.SUNDAY) {
            cursor = cursor.plusDays(1);
        }
        return cursor;
    }

    private int employeeNumber(String employeeCode) {
        return Integer.parseInt(employeeCode.substring(employeeCode.length() - 4));
    }

    private LocalDate joiningDateFor(String employeeCode) {
        if ("VRE-0001".equals(employeeCode)) {
            return CEO_JOINING_DATE;
        }
        int number = employeeNumber(employeeCode);
        if (MANAGER_CODES.contains(employeeCode)) {
            return MANAGER_JOINING_DATE.plusDays(number * 3L);
        }
        return STAFF_JOINING_DATE.plusDays(number * 9L);
    }

    private Demographic demographicsFor(String employeeCode) {
        int number = employeeNumber(employeeCode);
        String gender = Set.of(1, 2, 4, 7, 9, 11, 13, 15, 17, 19, 20, 22, 24)
                .contains(number) ? "FEMALE" : "MALE";
        int birthYear = number == 1 ? 1985
                : MANAGER_CODES.contains(employeeCode) ? 1987 + (number % 3)
                : 1992 + (number % 7);
        LocalDate dob = LocalDate.of(
                birthYear,
                1 + (number % 12),
                1 + ((number * 7) % 27));
        String qualification = switch (number % 6) {
            case 0 -> "B.Com";
            case 1 -> "B.Tech";
            case 2 -> "MBA";
            case 3 -> "M.Tech";
            case 4 -> "B.Sc";
            default -> "MCA";
        };
        int experience = MANAGER_CODES.contains(employeeCode) || number == 1
                ? 10 + (number % 6)
                : 2 + (number % 7);
        return new Demographic(dob, gender, qualification, experience);
    }

    private void runAs(AuthenticatedUser principal, Runnable action) {
        runAs(principal, () -> {
            action.run();
            return null;
        });
    }

    private <T> T runAs(AuthenticatedUser principal, Supplier<T> action) {
        Authentication previous = SecurityContextHolder.getContext().getAuthentication();
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        for (String role : principal.roles()) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
            if ("TENANT_ADMIN".equals(role) || "HR_ADMIN".equals(role)) {
                authorities.add(new SimpleGrantedAuthority("LEAVE_REQUEST_APPROVE"));
                authorities.add(new SimpleGrantedAuthority("LEAVE_REQUEST_OVERRIDE"));
                authorities.add(new SimpleGrantedAuthority("LEAVE_REQUEST_READ"));
                authorities.add(new SimpleGrantedAuthority("ATTENDANCE_READ"));
            } else if ("MANAGER".equals(role)) {
                authorities.add(new SimpleGrantedAuthority("LEAVE_REQUEST_APPROVE"));
                authorities.add(new SimpleGrantedAuthority("LEAVE_REQUEST_READ_TEAM"));
            }
        }
        if (authorities.isEmpty()) {
            authorities.add(new SimpleGrantedAuthority("ROLE_TENANT_ADMIN"));
        }
        UsernamePasswordAuthenticationToken authentication =
                UsernamePasswordAuthenticationToken.authenticated(
                        principal,
                        null,
                        authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);
        try {
            return action.get();
        } finally {
            if (previous == null) {
                SecurityContextHolder.clearContext();
            } else {
                SecurityContextHolder.getContext().setAuthentication(previous);
            }
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private record MasterCode(String code, String name) {
    }

    private record Demographic(
            LocalDate dateOfBirth,
            String gender,
            String qualification,
            int experienceYears) {
    }

    private record HolidaySpec(
            LocalDate date,
            String name,
            UUID workLocationId,
            String description) {
    }

    private record PendingStory(
            String employeeCode,
            UUID leaveTypeId,
            LocalDate startDate,
            String reason,
            boolean hrStage) {
    }

    private record EmployeeSpec(
            String employeeCode,
            String firstName,
            String middleName,
            String lastName,
            String email,
            String contactNumber,
            UUID departmentId,
            UUID designationId,
            String reportingManagerCode,
            LocalDate dateOfJoining) {
    }
}