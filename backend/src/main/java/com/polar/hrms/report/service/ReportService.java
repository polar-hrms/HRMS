package com.polar.hrms.report.service;

import com.polar.hrms.att.entity.AttendanceRecord;
import com.polar.hrms.att.entity.AttendanceRegularizationRequest;
import com.polar.hrms.att.entity.OvertimeEntry;
import com.polar.hrms.att.repository.AttendanceRecordRepository;
import com.polar.hrms.att.repository.AttendanceRegularizationRequestRepository;
import com.polar.hrms.att.repository.OvertimeEntryRepository;
import com.polar.hrms.audit.dto.AuditEventResponse;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.entity.EmployeeDocument;
import com.polar.hrms.emp.entity.EmployeeLifecycleEvent;
import com.polar.hrms.emp.repository.EmployeeDocumentRepository;
import com.polar.hrms.emp.repository.EmployeeLifecycleEventRepository;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.lev.entity.LeaveBalance;
import com.polar.hrms.lev.entity.LeaveType;
import com.polar.hrms.lev.repository.LeaveBalanceRepository;
import com.polar.hrms.lev.repository.LeaveTypeRepository;
import com.polar.hrms.org.entity.CustomFieldDefinition;
import com.polar.hrms.org.entity.Department;
import com.polar.hrms.org.entity.WorkLocation;
import com.polar.hrms.org.repository.DepartmentRepository;
import com.polar.hrms.org.repository.WorkLocationRepository;
import com.polar.hrms.report.dto.ReportResponse;
import com.polar.hrms.report.dto.ReportResponse.ReportCatalogueItem;
import com.polar.hrms.report.dto.ReportResponse.ReportColumn;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.shift.entity.Shift;
import com.polar.hrms.shift.entity.ShiftAssignment;
import com.polar.hrms.shift.repository.ShiftAssignmentRepository;
import com.polar.hrms.shift.repository.ShiftRepository;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * GAP-M9-01: standard reports hub. Each report reuses the existing module
 * permissions and employee object scope. Managers only receive rows for their
 * reporting chain; tenant-wide readers receive the filtered tenant workforce.
 */
@Service
public class ReportService {

    private static final int MAX_RANGE_DAYS = 366;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int EXPORT_MAX_ROWS = 5000;

    private static final String EMPLOYEE_READ = "EMPLOYEE_READ";
    private static final String EMPLOYEE_READ_TEAM = "EMPLOYEE_READ_TEAM";
    private static final String ATTENDANCE_READ = "ATTENDANCE_READ";
    private static final String ATTENDANCE_TEAM_READ = "ATTENDANCE_TEAM_READ";
    private static final String LEAVE_BALANCE_READ = "LEAVE_BALANCE_READ";
    private static final String LEAVE_BALANCE_READ_TEAM = "LEAVE_BALANCE_READ_TEAM";
    private static final String SHIFT_ASSIGNMENT_READ = "SHIFT_ASSIGNMENT_READ";
    private static final String AUDIT_LOG_READ = "AUDIT_LOG_READ";

    private enum StatusMode {
        EMPLOYMENT_STATUS,
        ATTENDANCE_STATUS,
        OVERTIME_STATUS,
        REGULARIZATION_STATUS,
        ACTION,
        NONE
    }

    private record ReportDef(
            String code,
            String title,
            String description,
            String category,
            String tenantPermission,
            String teamPermission,
            StatusMode statusMode,
            List<ReportColumn> columns) {
    }

    private static final List<ReportDef> REPORTS = List.of(
            new ReportDef("HEADCOUNT", "Headcount",
                    "Employee master list with status, department and location.",
                    "People", EMPLOYEE_READ, EMPLOYEE_READ_TEAM,
                    StatusMode.EMPLOYMENT_STATUS,
                    List.of(
                            col("employeeCode", "Employee code", "string"),
                            col("employeeName", "Employee", "string"),
                            col("departmentName", "Department", "string"),
                            col("workLocationName", "Work location", "string"),
                            col("employmentStatus", "Status", "string"),
                            col("dateOfJoining", "Joining date", "date"))),
            new ReportDef("JOINING_LEAVING", "Joining and leaving",
                    "Joiners and separation events in the selected date range.",
                    "People", EMPLOYEE_READ, EMPLOYEE_READ_TEAM,
                    StatusMode.NONE,
                    List.of(
                            col("event", "Event", "string"),
                            col("employeeCode", "Employee code", "string"),
                            col("employeeName", "Employee", "string"),
                            col("departmentName", "Department", "string"),
                            col("workLocationName", "Work location", "string"),
                            col("effectiveDate", "Effective date", "date"))),
            new ReportDef("ATTENDANCE_REGISTER", "Attendance register",
                    "Stored attendance records with status, marks and worked minutes.",
                    "Time", ATTENDANCE_READ, ATTENDANCE_TEAM_READ,
                    StatusMode.ATTENDANCE_STATUS,
                    List.of(
                            col("employeeCode", "Employee code", "string"),
                            col("employeeName", "Employee", "string"),
                            col("attendanceDate", "Date", "date"),
                            col("status", "Status", "string"),
                            col("workedMinutes", "Worked minutes", "number"),
                            col("lateMinutes", "Late minutes", "number"))),
            new ReportDef("LEAVE_UTILISATION", "Leave utilisation",
                    "Leave balances by employee and leave type for the year.",
                    "Time", LEAVE_BALANCE_READ, LEAVE_BALANCE_READ_TEAM,
                    StatusMode.NONE,
                    List.of(
                            col("employeeCode", "Employee code", "string"),
                            col("employeeName", "Employee", "string"),
                            col("leaveTypeCode", "Leave type", "string"),
                            col("leaveTypeName", "Leave type name", "string"),
                            col("balanceYear", "Year", "number"),
                            col("openingDays", "Opening", "number"),
                            col("accruedDays", "Accrued", "number"),
                            col("usedDays", "Used", "number"),
                            col("balanceDays", "Balance", "number"))),
            new ReportDef("OVERTIME", "Overtime",
                    "Overtime entries with type, minutes and approval status.",
                    "Time", ATTENDANCE_READ, ATTENDANCE_TEAM_READ,
                    StatusMode.OVERTIME_STATUS,
                    List.of(
                            col("employeeCode", "Employee code", "string"),
                            col("employeeName", "Employee", "string"),
                            col("attendanceDate", "Date", "date"),
                            col("otMinutes", "OT minutes", "number"),
                            col("otType", "Type", "string"),
                            col("approvalStatus", "Status", "string"),
                            col("rejectionReason", "Reason", "string"))),
            new ReportDef("REGULARIZATION", "Regularization",
                    "Attendance regularization requests and review status.",
                    "Time", ATTENDANCE_READ, ATTENDANCE_TEAM_READ,
                    StatusMode.REGULARIZATION_STATUS,
                    List.of(
                            col("employeeCode", "Employee code", "string"),
                            col("employeeName", "Employee", "string"),
                            col("attendanceDate", "Date", "date"),
                            col("requestStatus", "Status", "string"),
                            col("reason", "Reason", "string"),
                            col("reviewRemarks", "Review remarks", "string"))),
            new ReportDef("SHIFT_ROSTER", "Shift roster",
                    "Effective shift assignments overlapping the selected range.",
                    "Time", SHIFT_ASSIGNMENT_READ, SHIFT_ASSIGNMENT_READ,
                    StatusMode.NONE,
                    List.of(
                            col("employeeCode", "Employee code", "string"),
                            col("employeeName", "Employee", "string"),
                            col("shiftCode", "Shift code", "string"),
                            col("shiftName", "Shift", "string"),
                            col("effectiveFrom", "From", "date"),
                            col("effectiveTo", "To", "date"),
                            col("changeReason", "Reason", "string"))),
            new ReportDef("DOCUMENT_EXPIRY", "Document expiry",
                    "Employee documents expiring in the selected range.",
                    "Compliance", EMPLOYEE_READ, EMPLOYEE_READ_TEAM,
                    StatusMode.NONE,
                    List.of(
                            col("employeeCode", "Employee code", "string"),
                            col("employeeName", "Employee", "string"),
                            col("documentType", "Document type", "string"),
                            col("documentName", "Document", "string"),
                            col("expiryDate", "Expiry date", "date"),
                            col("daysUntilExpiry", "Days until expiry", "number"))),
            new ReportDef("AUDIT", "Audit events",
                    "Append-only audit events filtered by date range and action.",
                    "Compliance", AUDIT_LOG_READ, null,
                    StatusMode.ACTION,
                    List.of(
                            col("auditId", "Audit ID", "string"),
                            col("occurredAt", "Occurred", "datetime"),
                            col("actorType", "Actor type", "string"),
                            col("actorName", "Actor", "string"),
                            col("action", "Action", "string"),
                            col("entityType", "Entity type", "string"),
                            col("entityId", "Entity ID", "string"),
                            col("requestId", "Request ID", "string")))
    );

    private final EmployeeRepository employeeRepository;
    private final WorkLocationRepository workLocationRepository;
    private final DepartmentRepository departmentRepository;
    private final AttendanceRecordRepository recordRepository;
    private final OvertimeEntryRepository overtimeRepository;
    private final AttendanceRegularizationRequestRepository regularizationRepository;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final ShiftAssignmentRepository assignmentRepository;
    private final ShiftRepository shiftRepository;
    private final EmployeeDocumentRepository documentRepository;
    private final EmployeeLifecycleEventRepository lifecycleRepository;
    private final AuditService auditService;
    private final ExportService exportService;
    private final AuditActor auditActor;
    private final TenantAwareTransactionCallback transactionCallback;

    @org.springframework.beans.factory.annotation.Autowired
    private com.polar.hrms.org.service.CustomFieldService customFieldService;

    public ReportService(
            EmployeeRepository employeeRepository,
            WorkLocationRepository workLocationRepository,
            DepartmentRepository departmentRepository,
            AttendanceRecordRepository recordRepository,
            OvertimeEntryRepository overtimeRepository,
            AttendanceRegularizationRequestRepository regularizationRepository,
            LeaveBalanceRepository leaveBalanceRepository,
            LeaveTypeRepository leaveTypeRepository,
            ShiftAssignmentRepository assignmentRepository,
            ShiftRepository shiftRepository,
            EmployeeDocumentRepository documentRepository,
            EmployeeLifecycleEventRepository lifecycleRepository,
            AuditService auditService,
            ExportService exportService,
            AuditActor auditActor,
            TenantAwareTransactionCallback transactionCallback) {
        this.employeeRepository = employeeRepository;
        this.workLocationRepository = workLocationRepository;
        this.departmentRepository = departmentRepository;
        this.recordRepository = recordRepository;
        this.overtimeRepository = overtimeRepository;
        this.regularizationRepository = regularizationRepository;
        this.leaveBalanceRepository = leaveBalanceRepository;
        this.leaveTypeRepository = leaveTypeRepository;
        this.assignmentRepository = assignmentRepository;
        this.shiftRepository = shiftRepository;
        this.documentRepository = documentRepository;
        this.lifecycleRepository = lifecycleRepository;
        this.auditService = auditService;
        this.exportService = exportService;
        this.auditActor = auditActor;
        this.transactionCallback = transactionCallback;
    }

    public List<ReportCatalogueItem> catalogue(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        List<ReportCatalogueItem> items = new ArrayList<>();
        for (ReportDef def : REPORTS) {
            if (has(principal, def.tenantPermission())
                    || (def.teamPermission() != null && has(principal, def.teamPermission()))) {
                items.add(new ReportCatalogueItem(
                        def.code(), def.title(), def.description(), def.category()));
            }
        }
        if (tenantId == null) {
            return List.of();
        }
        return items;
    }

    public ReportResponse view(
            String code,
            LocalDate from,
            LocalDate to,
            UUID branchId,
            UUID departmentId,
            UUID workLocationId,
            UUID shiftId,
            String status,
            String q,
            int page,
            int size,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return transactionCallback.executeInTenant(tenantId, () -> {
            ReportDef def = requireDef(code);
            Scope scope = resolveScope(def, principal);
            LocalDate rangeFrom = from;
            LocalDate rangeTo = to;
            LocalDate today = LocalDate.now();
            if (rangeFrom == null) {
                rangeFrom = def.code().equals("HEADCOUNT")
                        ? today.withDayOfMonth(1) : today.minusDays(30);
            }
            if (rangeTo == null) {
                rangeTo = today;
            }
            validateRange(rangeFrom, rangeTo);
            List<Map<String, Object>> rows = buildRows(
                    tenantId, def, scope, rangeFrom, rangeTo,
                    branchId, departmentId, workLocationId, shiftId,
                    normalize(status), normalize(q), principal);
            long total = rows.size();
            int totalPages = total == 0
                    ? 0 : (int) Math.ceil((double) total / safeSize);
            int start = Math.min(safePage * safeSize, rows.size());
            int end = Math.min(start + safeSize, rows.size());
            List<Map<String, Object>> content = rows.subList(start, end);
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("reportCode", def.code());
            metadata.put("from", rangeFrom.toString());
            metadata.put("to", rangeTo.toString());
            metadata.put("rowCount", total);
            addFilterMetadata(metadata, branchId, departmentId, workLocationId,
                    shiftId, status);
            auditService.record("REPORT_VIEWED", "REPORT", null, metadata);
            return new ReportResponse(
                    def.code(), def.title(), def.description(),
                    rangeFrom, rangeTo, columnsFor(def), content,
                    safePage, safeSize, total, totalPages);
        });
    }

    public ExportService.ExportFile export(
            String code,
            LocalDate from,
            LocalDate to,
            UUID branchId,
            UUID departmentId,
            UUID workLocationId,
            UUID shiftId,
            String status,
            String q,
            String format,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            ReportDef def = requireDef(code);
            Scope scope = resolveScope(def, principal);
            LocalDate today = LocalDate.now();
            LocalDate rangeFrom = from == null
                    ? (def.code().equals("HEADCOUNT")
                            ? today.withDayOfMonth(1) : today.minusDays(30))
                    : from;
            LocalDate rangeTo = to == null ? today : to;
            validateRange(rangeFrom, rangeTo);
            List<Map<String, Object>> rows = buildRows(
                    tenantId, def, scope, rangeFrom, rangeTo,
                    branchId, departmentId, workLocationId, shiftId,
                    normalize(status), normalize(q), principal);
            if (rows.size() > EXPORT_MAX_ROWS) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "EXPORT_TOO_LARGE",
                        "Export exceeds the maximum row limit of " + EXPORT_MAX_ROWS);
            }
            List<ReportColumn> exportColumns = columnsFor(def);
            List<String> headers = exportColumns.stream()
                    .map(ReportColumn::key).toList();
            List<List<?>> values = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                List<Object> line = new ArrayList<>();
                for (ReportColumn column : exportColumns) {
                    line.add(row.get(column.key()));
                }
                values.add(line);
            }
            ExportService.ExportFile file = exportService.export(
                    format,
                    "report-" + def.code().toLowerCase(Locale.ROOT)
                            + "-" + rangeFrom + "-to-" + rangeTo,
                    def.title(),
                    headers,
                    values);
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("reportCode", def.code());
            metadata.put("from", rangeFrom.toString());
            metadata.put("to", rangeTo.toString());
            metadata.put("format", file.filename().endsWith(".xlsx") ? "xlsx" : "csv");
            metadata.put("rowCount", rows.size());
            addFilterMetadata(metadata, branchId, departmentId, workLocationId,
                    shiftId, status);
            auditService.record("REPORT_EXPORTED", "REPORT", null, metadata);
            return file;
        });
    }

    private List<Map<String, Object>> buildRows(
            UUID tenantId,
            ReportDef def,
            Scope scope,
            LocalDate from,
            LocalDate to,
            UUID branchId,
            UUID departmentId,
            UUID workLocationId,
            UUID shiftId,
            String status,
            String q,
            AuthenticatedUser principal) {
        if ("AUDIT".equals(def.code())) {
            return auditRows(tenantId, from, to, status);
        }
        Map<UUID, Employee> allEmployees = new HashMap<>();
        for (Employee employee : employeeRepository.findAttendanceWorkforce(
                LocalDate.of(9999, 12, 31))) {
            allEmployees.put(employee.getEmployeeId(), employee);
        }
        Map<UUID, WorkLocation> locations = new HashMap<>();
        Map<UUID, Department> departments = new HashMap<>();
        Map<UUID, Employee> employees = new LinkedHashMap<>();
        for (Employee employee : allEmployees.values()) {
            if (scope.readableIds() != null
                    && !scope.readableIds().contains(employee.getEmployeeId())) {
                continue;
            }
            WorkLocation location = employee.getWorkLocationId() == null
                    ? null : locations.computeIfAbsent(employee.getWorkLocationId(),
                            key -> workLocationRepository.findActiveById(key).orElse(null));
            if (departmentId != null
                    && !departmentId.equals(employee.getDepartmentId())) {
                continue;
            }
            if (workLocationId != null
                    && !workLocationId.equals(employee.getWorkLocationId())) {
                continue;
            }
            if (branchId != null && (location == null
                    || !branchId.equals(location.getBranchId()))) {
                continue;
            }
            if (q != null && !matchesQuery(employee, q)) {
                continue;
            }
            employees.put(employee.getEmployeeId(), employee);
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        switch (def.code()) {
            case "HEADCOUNT" -> {
                List<com.polar.hrms.org.entity.CustomFieldDefinition> customDefs =
                        customFieldService.activeDefinitions();
                Map<UUID, Map<String, String>> customValues =
                        customFieldService.valuesForEmployees(employees.keySet());
                for (Employee employee : employees.values()) {
                    if (status != null && !status.equals(employee.getEmploymentStatus())) {
                        continue;
                    }
                    Map<String, Object> row = employeeRow(employee, locations, departments);
                    Map<String, String> employeeValues = customValues.getOrDefault(
                            employee.getEmployeeId(), Map.of());
                    for (com.polar.hrms.org.entity.CustomFieldDefinition customDef : customDefs) {
                        row.put("cf_" + customDef.getFieldKey(),
                                employeeValues.get(customDef.getFieldKey()));
                    }
                    rows.add(row);
                }
            }
            case "JOINING_LEAVING" -> {
                for (Employee employee : employees.values()) {
                    if (employee.getDateOfJoining() != null
                            && !employee.getDateOfJoining().isBefore(from)
                            && !employee.getDateOfJoining().isAfter(to)) {
                        Map<String, Object> row = employeeRow(
                                employee, locations, departments);
                        row.put("event", "JOINING");
                        row.put("effectiveDate", employee.getDateOfJoining());
                        rows.add(row);
                    }
                }
                for (EmployeeLifecycleEvent event : lifecycleRepository
                        .findByEventTypeAndEffectiveDateBetween("SEPARATION", from, to)) {
                    Employee employee = employees.get(event.getEmployeeId());
                    if (employee == null) {
                        continue;
                    }
                    Map<String, Object> row = employeeRow(
                            employee, locations, departments);
                    row.put("event", "LEAVING");
                    row.put("effectiveDate", event.getEffectiveDate());
                    rows.add(row);
                }
                rows.sort(Comparator.comparing(
                        row -> String.valueOf(row.get("effectiveDate")),
                        Comparator.reverseOrder()));
            }
            case "ATTENDANCE_REGISTER" -> {
                for (Employee employee : employees.values()) {
                    for (AttendanceRecord record : recordRepository.findForEmployee(
                            employee.getEmployeeId(), from, to)) {
                        if (status != null && !status.equals(
                                record.getAttendanceStatus())) {
                            continue;
                        }
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("employeeId", employee.getEmployeeId());
                        row.put("employeeCode", employee.getEmployeeCode());
                        row.put("employeeName", name(employee));
                        row.put("attendanceDate", record.getAttendanceDate());
                        row.put("status", record.getAttendanceStatus());
                        row.put("workedMinutes", record.getWorkedMinutes());
                        row.put("lateMinutes", record.getLateMinutes());
                        rows.add(row);
                    }
                }
                rows.sort(Comparator.comparing(
                        (Map<String, Object> row) ->
                                String.valueOf(row.get("attendanceDate")))
                        .thenComparing(row -> String.valueOf(row.get("employeeCode")))
                        .reversed());
            }
            case "LEAVE_UTILISATION" -> {
                Map<UUID, LeaveType> types = new HashMap<>();
                for (LeaveType type : leaveTypeRepository.findAllVisible(false)) {
                    types.put(type.getLeaveTypeId(), type);
                }
                for (LeaveBalance balance : leaveBalanceRepository.searchTenant(
                        to.getYear(), null, null)) {
                    Employee employee = employees.get(balance.getEmployeeId());
                    if (employee == null) {
                        continue;
                    }
                    LeaveType type = types.get(balance.getLeaveTypeId());
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("employeeId", employee.getEmployeeId());
                    row.put("employeeCode", employee.getEmployeeCode());
                    row.put("employeeName", name(employee));
                    row.put("leaveTypeCode", type == null ? null : type.getLeaveTypeCode());
                    row.put("leaveTypeName", type == null ? null : type.getLeaveTypeName());
                    row.put("balanceYear", balance.getBalanceYear());
                    row.put("openingDays", balance.getOpeningDays());
                    row.put("accruedDays", balance.getAccruedDays());
                    row.put("usedDays", balance.getUsedDays());
                    row.put("balanceDays", balance.getBalanceDays());
                    rows.add(row);
                }
            }
            case "OVERTIME" -> {
                for (OvertimeEntry entry : overtimeRepository.search(
                        null, from, to, status)) {
                    Employee employee = employees.get(entry.getEmployeeId());
                    if (employee == null) {
                        continue;
                    }
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("employeeId", employee.getEmployeeId());
                    row.put("employeeCode", employee.getEmployeeCode());
                    row.put("employeeName", name(employee));
                    row.put("attendanceDate", entry.getAttendanceDate());
                    row.put("otMinutes", entry.getOtMinutes());
                    row.put("otType", entry.getOtType());
                    row.put("approvalStatus", entry.getApprovalStatus());
                    row.put("rejectionReason", entry.getRejectionReason());
                    rows.add(row);
                }
            }
            case "REGULARIZATION" -> {
                for (AttendanceRegularizationRequest request : regularizationRepository
                        .searchTenant(status, null, from, to,
                                PageRequest.of(0, EXPORT_MAX_ROWS,
                                        Sort.by(Sort.Direction.DESC, "attendanceDate")))
                        .getContent()) {
                    Employee employee = employees.get(request.getEmployeeId());
                    if (employee == null) {
                        continue;
                    }
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("employeeId", employee.getEmployeeId());
                    row.put("employeeCode", employee.getEmployeeCode());
                    row.put("employeeName", name(employee));
                    row.put("attendanceDate", request.getAttendanceDate());
                    row.put("requestStatus", request.getRequestStatus());
                    row.put("reason", request.getReason());
                    row.put("reviewRemarks", request.getReviewRemarks());
                    rows.add(row);
                }
            }
            case "SHIFT_ROSTER" -> {
                Map<UUID, Shift> shifts = new HashMap<>();
                for (Employee employee : employees.values()) {
                    for (ShiftAssignment assignment : assignmentRepository
                            .findHistory(employee.getEmployeeId())) {
                        if (assignment.getEffectiveFrom().isAfter(to)
                                || (assignment.getEffectiveTo() != null
                                && assignment.getEffectiveTo().isBefore(from))) {
                            continue;
                        }
                        if (shiftId != null && !shiftId.equals(assignment.getShiftId())) {
                            continue;
                        }
                        Shift shift = shifts.computeIfAbsent(assignment.getShiftId(),
                                key -> shiftRepository.findById(key).orElse(null));
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("employeeId", employee.getEmployeeId());
                        row.put("employeeCode", employee.getEmployeeCode());
                        row.put("employeeName", name(employee));
                        row.put("shiftCode", shift == null ? null : shift.getShiftCode());
                        row.put("shiftName", shift == null ? null : shift.getShiftName());
                        row.put("effectiveFrom", assignment.getEffectiveFrom());
                        row.put("effectiveTo", assignment.getEffectiveTo());
                        row.put("changeReason", assignment.getChangeReason());
                        rows.add(row);
                    }
                }
            }
            case "DOCUMENT_EXPIRY" -> {
                LocalDate today = LocalDate.now();
                for (Employee employee : employees.values()) {
                    for (EmployeeDocument document : documentRepository
                            .findActiveByEmployeeId(employee.getEmployeeId())) {
                        if (document.getExpiryDate() == null
                                || document.getExpiryDate().isBefore(from)
                                || document.getExpiryDate().isAfter(to)) {
                            continue;
                        }
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("employeeId", employee.getEmployeeId());
                        row.put("employeeCode", employee.getEmployeeCode());
                        row.put("employeeName", name(employee));
                        row.put("documentType", document.getDocumentType());
                        row.put("documentName", document.getDocumentName());
                        row.put("expiryDate", document.getExpiryDate());
                        row.put("daysUntilExpiry", ChronoUnit.DAYS.between(
                                today, document.getExpiryDate()));
                        rows.add(row);
                    }
                }
                rows.sort(Comparator.comparing(
                        row -> String.valueOf(row.get("expiryDate"))));
            }
            default -> throw notFound();
        }
        return rows;
    }

    private List<Map<String, Object>> auditRows(
            UUID tenantId, LocalDate from, LocalDate to, String action) {
        Instant fromInstant = from.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant toInstant = to.atTime(LocalTime.MAX).toInstant(ZoneOffset.UTC);
        List<AuditEventResponse> events = auditService.tenantEvents(
                tenantId, action, null, null, fromInstant, toInstant,
                PageRequest.of(0, EXPORT_MAX_ROWS,
                        Sort.by(Sort.Direction.DESC, "occurredAt"))).content();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (AuditEventResponse event : events) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("auditId", event.auditId());
            row.put("occurredAt", event.occurredAt());
            row.put("actorType", event.actorType());
            row.put("actorName", event.actorName());
            row.put("action", event.action());
            row.put("entityType", event.entityType());
            row.put("entityId", event.entityId());
            row.put("requestId", event.requestId());
            rows.add(row);
        }
        return rows;
    }

    private List<ReportColumn> columnsFor(ReportDef def) {
        if (!"HEADCOUNT".equals(def.code()) || customFieldService == null) {
            return def.columns();
        }
        List<CustomFieldDefinition> customDefs = customFieldService.activeDefinitions();
        if (customDefs.isEmpty()) {
            return def.columns();
        }
        List<ReportColumn> columns = new ArrayList<>(def.columns());
        for (CustomFieldDefinition customDef : customDefs) {
            String type = switch (customDef.getFieldType()) {
                case "NUMBER" -> "number";
                case "DATE" -> "date";
                default -> "string";
            };
            columns.add(col("cf_" + customDef.getFieldKey(), customDef.getLabel(), type));
        }
        return columns;
    }

    private Map<String, Object> employeeRow(
            Employee employee,
            Map<UUID, WorkLocation> locations,
            Map<UUID, Department> departments) {
        WorkLocation location = employee.getWorkLocationId() == null
                ? null : locations.computeIfAbsent(employee.getWorkLocationId(),
                        key -> workLocationRepository.findActiveById(key).orElse(null));
        Department department = employee.getDepartmentId() == null
                ? null : departments.computeIfAbsent(employee.getDepartmentId(),
                        key -> departmentRepository.findActiveById(key).orElse(null));
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("employeeId", employee.getEmployeeId());
        row.put("employeeCode", employee.getEmployeeCode());
        row.put("employeeName", name(employee));
        row.put("departmentName", department == null ? null : department.getDepartmentName());
        row.put("workLocationName", location == null ? null : location.getWorkLocationName());
        row.put("employmentStatus", employee.getEmploymentStatus());
        row.put("dateOfJoining", employee.getDateOfJoining());
        return row;
    }

    /** True when the principal may view or export the given report code. */
    public boolean canView(String code, AuthenticatedUser principal) {
        String normalized = normalize(code);
        return catalogue(principal).stream()
                .anyMatch(item -> item.code().equals(normalized));
    }

    public String reportTitle(String code) {
        return requireDef(code).title();
    }

    public String reportFormat(String format) {
        String normalized = normalize(format);
        if (!"CSV".equals(normalized) && !"XLSX".equals(normalized)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Report format must be CSV or XLSX");
        }
        return normalized;
    }

    private Scope resolveScope(ReportDef def, AuthenticatedUser principal) {
        if (has(principal, def.tenantPermission())) {
            return new Scope(null);
        }
        if (def.teamPermission() != null && has(principal, def.teamPermission())) {
            Employee self = employeeRepository
                    .findActiveByTenantUserId(principal.userId())
                    .or(() -> employeeRepository.findActiveByOfficialEmail(principal.email()))
                    .orElse(null);
            if (self == null) {
                return new Scope(Set.of());
            }
            Set<UUID> ids = new HashSet<>(employeeRepository.findReportIdsRecursive(
                    self.getEmployeeId()));
            return new Scope(ids);
        }
        throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                "You do not have permission to view this report");
    }

    private ReportDef requireDef(String code) {
        String normalized = normalize(code);
        return REPORTS.stream()
                .filter(def -> def.code().equals(normalized))
                .findFirst()
                .orElseThrow(this::notFound);
    }

    private BusinessException notFound() {
        return new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                "Report not found");
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Report end date cannot be before the start date");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Report date range cannot exceed " + MAX_RANGE_DAYS + " days");
        }
    }

    private void addFilterMetadata(
            Map<String, Object> metadata,
            UUID branchId,
            UUID departmentId,
            UUID workLocationId,
            UUID shiftId,
            String status) {
        if (branchId != null) {
            metadata.put("branchId", branchId.toString());
        }
        if (departmentId != null) {
            metadata.put("departmentId", departmentId.toString());
        }
        if (workLocationId != null) {
            metadata.put("workLocationId", workLocationId.toString());
        }
        if (shiftId != null) {
            metadata.put("shiftId", shiftId.toString());
        }
        if (status != null && !status.isBlank()) {
            metadata.put("status", status.trim());
        }
    }

    private boolean matchesQuery(Employee employee, String q) {
        String needle = q.toLowerCase(Locale.ROOT);
        return contains(employee.getFirstName(), needle)
                || contains(employee.getMiddleName(), needle)
                || contains(employee.getLastName(), needle)
                || contains(employee.getEmployeeCode(), needle);
    }

    private boolean contains(String value, String needle) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needle);
    }

    private String name(Employee employee) {
        StringBuilder name = new StringBuilder(employee.getFirstName());
        if (employee.getMiddleName() != null && !employee.getMiddleName().isBlank()) {
            name.append(' ').append(employee.getMiddleName());
        }
        name.append(' ').append(employee.getLastName());
        return name.toString().trim();
    }

    private boolean has(AuthenticatedUser principal, String permission) {
        return principal != null && principal.permissions() != null
                && principal.permissions().contains(permission);
    }

    private String normalize(String value) {
        return value == null || value.isBlank()
                ? null : value.trim().toUpperCase(Locale.ROOT);
    }

    private static ReportColumn col(String key, String label, String type) {
        return new ReportColumn(key, label, type);
    }

    private record Scope(Set<UUID> readableIds) {
    }
}
