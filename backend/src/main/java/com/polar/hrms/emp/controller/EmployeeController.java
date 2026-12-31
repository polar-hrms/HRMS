package com.polar.hrms.emp.controller;

import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.common.sort.AllowedSort;
import com.polar.hrms.emp.dto.EmployeeBulkUpdateRequest;
import com.polar.hrms.emp.dto.EmployeeBulkUpdateResponse;
import com.polar.hrms.emp.dto.EmployeeDetailResponse;
import com.polar.hrms.emp.dto.EmployeeImportJobResponse;
import com.polar.hrms.emp.dto.EmployeeProvisionResponse;
import com.polar.hrms.emp.dto.EmployeeRequest;
import com.polar.hrms.emp.dto.EmployeeStatusUpdateRequest;
import com.polar.hrms.emp.dto.EmployeeSummaryResponse;
import com.polar.hrms.emp.service.EmployeeBulkUpdateService;
import com.polar.hrms.emp.service.EmployeeImportService;
import com.polar.hrms.emp.service.EmployeeService;
import com.polar.hrms.emp.service.EmployeeUserProvisioningService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/employees")
public class EmployeeController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "name", "firstName",
            "code", "employeeCode",
            "department", "departmentId",
            "designation", "designationId",
            "status", "employmentStatus",
            "joiningDate", "dateOfJoining");

    private final EmployeeService employeeService;
    private final EmployeeUserProvisioningService provisioningService;
    private final EmployeeImportService importService;
    private final EmployeeBulkUpdateService bulkUpdateService;

    public EmployeeController(
            EmployeeService employeeService,
            EmployeeUserProvisioningService provisioningService,
            EmployeeImportService importService,
            EmployeeBulkUpdateService bulkUpdateService) {
        this.employeeService = employeeService;
        this.provisioningService = provisioningService;
        this.importService = importService;
        this.bulkUpdateService = bulkUpdateService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('EMPLOYEE_READ')")
    public PageResponse<EmployeeSummaryResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(required = false) UUID designationId,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) String employmentStatus,
            @RequestParam(required = false) UUID reportingManagerId,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeService.list(
                principal,
                q,
                departmentId,
                designationId,
                branchId,
                employmentStatus,
                reportingManagerId,
                PageRequest.of(
                        Math.max(page, 0),
                        Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                        AllowedSort.resolve(
                                sort,
                                direction,
                                SORTABLE_FIELDS,
                                Sort.by(Sort.Order.asc("firstName"), Sort.Order.asc("lastName")))));
    }

    @GetMapping("/me")
    @PreAuthorize("hasAuthority('EMPLOYEE_READ_SELF')")
    public EmployeeDetailResponse me(@AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeService.me(principal);
    }

    @GetMapping("/me/team")
    @PreAuthorize("hasAuthority('EMPLOYEE_READ_TEAM')")
    public List<EmployeeSummaryResponse> myTeam(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeService.myTeam(principal);
    }

    @GetMapping("/import/template")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public ResponseEntity<byte[]> importTemplate(
            @RequestParam(defaultValue = "csv") String format,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        byte[] body = importService.template(format, principal);
        boolean xlsx = "xlsx".equalsIgnoreCase(format);
        String filename = "employee-import-template." + (xlsx ? "xlsx" : "csv");
        MediaType contentType = xlsx
                ? MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                : MediaType.parseMediaType("text/csv");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + filename + "\"")
                .contentType(contentType)
                .body(body);
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public EmployeeImportJobResponse importEmployees(
            @RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "VALIDATE_ONLY") String mode,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return importService.importEmployees(file, mode, principal);
    }

    @GetMapping("/import/{jobId}")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public EmployeeImportJobResponse importJob(
            @PathVariable UUID jobId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return importService.getJob(jobId, principal);
    }

    @GetMapping("/import/{jobId}/errors")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public ResponseEntity<byte[]> importErrors(
            @PathVariable UUID jobId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"employee-import-errors.csv\"")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(importService.errorReportCsv(jobId, principal));
    }

    @PostMapping("/bulk-update")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public EmployeeBulkUpdateResponse bulkUpdate(
            @Valid @RequestBody EmployeeBulkUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return bulkUpdateService.bulkUpdate(request, principal);
    }

    @GetMapping("/{employeeId}")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_READ_SELF','EMPLOYEE_READ_TEAM')")
    public EmployeeDetailResponse get(
            @PathVariable UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeService.get(employeeId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public EmployeeDetailResponse create(
            @Valid @RequestBody EmployeeRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeService.create(request, principal);
    }

    @PutMapping("/{employeeId}")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public EmployeeDetailResponse update(
            @PathVariable UUID employeeId,
            @Valid @RequestBody EmployeeRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeService.update(employeeId, request, principal);
    }

    @PatchMapping("/{employeeId}/status")
    @PreAuthorize("hasAuthority('EMPLOYEE_STATUS_WRITE')")
    public EmployeeDetailResponse updateStatus(
            @PathVariable UUID employeeId,
            @Valid @RequestBody EmployeeStatusUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeService.updateStatus(employeeId, request, principal);
    }

    @DeleteMapping("/{employeeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public void delete(
            @PathVariable UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        employeeService.delete(employeeId, principal);
    }

    @PostMapping("/{employeeId}/provision-user")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_PROVISION_USER')")
    public EmployeeProvisionResponse provisionUser(
            @PathVariable UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return provisioningService.provision(employeeId, principal);
    }

    @PostMapping("/{employeeId}/deprovision-user")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('EMPLOYEE_PROVISION_USER')")
    public void deprovisionUser(
            @PathVariable UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        provisioningService.deprovision(employeeId, principal);
    }
}
