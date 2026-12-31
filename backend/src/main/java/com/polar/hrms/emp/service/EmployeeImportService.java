package com.polar.hrms.emp.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.EmployeeImportJobResponse;
import com.polar.hrms.emp.dto.EmployeeRequest;
import com.polar.hrms.emp.entity.EmployeeImportJob;
import com.polar.hrms.emp.entity.EmployeeImportRowError;
import com.polar.hrms.emp.repository.EmployeeImportJobRepository;
import com.polar.hrms.emp.repository.EmployeeImportRowErrorRepository;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.emp.validation.EmpValidation;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.notif.service.WorkflowNotifier;
import com.polar.hrms.org.repository.DepartmentRepository;
import com.polar.hrms.org.repository.DesignationRepository;
import com.polar.hrms.org.repository.EmployeeCategoryRepository;
import com.polar.hrms.org.repository.EmploymentTypeRepository;
import com.polar.hrms.org.repository.WorkLocationRepository;
import com.polar.hrms.platform.service.TenantSubscriptionService;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * GAP-M4-01: validates and commits employee import files with row-level
 * errors, duplicate detection and tenant-scoped reference checks.
 */
@Service
public class EmployeeImportService {

    private static final String EMAIL_PATTERN = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$";
    private static final String MOBILE_PATTERN =
            "^(?:\\+91|0091|0)?[ -]?[6-9][0-9]{4}[ -]?[0-9]{5}$";
    private static final Set<String> GENDERS = Set.of("MALE", "FEMALE", "OTHER");

    private final EmployeeImportParser parser;
    private final EmployeeImportJobRepository jobRepository;
    private final EmployeeImportRowErrorRepository errorRepository;
    private final EmployeeService employeeService;
    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final EmploymentTypeRepository employmentTypeRepository;
    private final WorkLocationRepository workLocationRepository;
    private final EmployeeCategoryRepository employeeCategoryRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final WorkflowNotifier workflowNotifier;
    private final TenantSubscriptionService subscriptionService;
    private final int joiningLookaheadDays;

    public EmployeeImportService(
            EmployeeImportParser parser,
            EmployeeImportJobRepository jobRepository,
            EmployeeImportRowErrorRepository errorRepository,
            EmployeeService employeeService,
            EmployeeRepository employeeRepository,
            DepartmentRepository departmentRepository,
            DesignationRepository designationRepository,
            EmploymentTypeRepository employmentTypeRepository,
            WorkLocationRepository workLocationRepository,
            EmployeeCategoryRepository employeeCategoryRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            WorkflowNotifier workflowNotifier,
            TenantSubscriptionService subscriptionService,
            @Value("${app.employee.date-of-joining-lookahead-days:30}") int joiningLookaheadDays) {
        this.parser = parser;
        this.jobRepository = jobRepository;
        this.errorRepository = errorRepository;
        this.employeeService = employeeService;
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.employmentTypeRepository = employmentTypeRepository;
        this.workLocationRepository = workLocationRepository;
        this.employeeCategoryRepository = employeeCategoryRepository;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.workflowNotifier = workflowNotifier;
        this.subscriptionService = subscriptionService;
        this.joiningLookaheadDays = joiningLookaheadDays;
    }

    public EmployeeImportJobResponse importEmployees(
            MultipartFile file, String modeValue, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String mode = normalizeMode(modeValue);
        EmployeeImportParser.ParsedImport parsed = parser.parse(file);
        int totalRows = parsed.rows().size();

        EmployeeImportJob job = transactionCallback.executeInTenant(tenantId, () -> {
            EmployeeImportJob created = new EmployeeImportJob(
                    tenantId, parsed.fileName(), parsed.format(), mode, totalRows, actorId);
            jobRepository.saveAndFlush(created);
            auditService.record("EMPLOYEE_IMPORT_STARTED", "EMPLOYEE_IMPORT",
                    created.getImportJobId(),
                    Map.of(
                            "fileName", parsed.fileName(),
                            "format", parsed.format(),
                            "mode", mode,
                            "totalRows", totalRows));
            return created;
        });
        UUID jobId = job.getImportJobId();

        List<RowIssue> issues = new ArrayList<>();
        List<PreparedRow> prepared = new ArrayList<>();
        try {
            transactionCallback.executeInTenant(tenantId, () -> {
                validateRows(tenantId, parsed.rows(), prepared, issues);
                return null;
            });
        } catch (RuntimeException exception) {
            transactionCallback.executeInTenant(tenantId, () -> {
                EmployeeImportJob failed = jobRepository.findActive(tenantId, jobId)
                        .orElseThrow();
                failed.fail(exception.getMessage(), 0, 0, 0, actorId);
                jobRepository.saveAndFlush(failed);
                return null;
            });
            throw exception;
        }

        int imported = 0;
        if (EmployeeImportJob.MODE_COMMIT.equals(mode)) {
            try {
                transactionCallback.executeInTenant(tenantId, () -> {
                    subscriptionService.requireCapacityFor(
                            tenantId, "MAX_EMPLOYEES", prepared.size());
                    return null;
                });
            } catch (RuntimeException exception) {
                failJob(tenantId, jobId, actorId, exception.getMessage());
                throw exception;
            }
            for (PreparedRow row : prepared) {
                try {
                    employeeService.create(row.request(), principal);
                    imported++;
                } catch (RuntimeException exception) {
                    issues.add(new RowIssue(row.rowNumber(), null, messageOf(exception)));
                }
            }
        }

        int importedCount = imported;
        return transactionCallback.executeInTenant(tenantId, () -> {
            EmployeeImportJob loaded = jobRepository.findActive(tenantId, jobId).orElseThrow();
            for (RowIssue issue : issues) {
                errorRepository.save(new EmployeeImportRowError(
                        tenantId, jobId, issue.rowNumber(), issue.column(), issue.message(), actorId));
            }
            errorRepository.flush();

            int invalidRows = (int) issues.stream()
                    .map(RowIssue::rowNumber)
                    .distinct()
                    .count();
            int validRows = Math.max(0, totalRows - invalidRows);
            loaded.complete(validRows, invalidRows, importedCount, actorId);
            jobRepository.saveAndFlush(loaded);

            auditService.record("EMPLOYEE_IMPORT_COMPLETED", "EMPLOYEE_IMPORT", jobId,
                    Map.of(
                            "mode", mode,
                            "totalRows", totalRows,
                            "validRows", validRows,
                            "invalidRows", invalidRows,
                            "importedRows", importedCount,
                            "status", loaded.getJobStatus()));
            workflowNotifier.notifyHrAndAdmins(
                    tenantId,
                    "EMPLOYEE_IMPORT_COMPLETED",
                    "EMPLOYEE_IMPORT",
                    jobId,
                    "/dashboard/employees/import",
                    Map.of(
                            "fileName", parsed.fileName(),
                            "importedRows", String.valueOf(importedCount),
                            "invalidRows", String.valueOf(invalidRows)));
            return toResponse(loaded, errorRepository.findForJob(tenantId, jobId));
        });
    }

    private void failJob(UUID tenantId, UUID jobId, UUID actorId, String message) {
        transactionCallback.executeInTenant(tenantId, () -> {
            EmployeeImportJob failed = jobRepository.findActive(tenantId, jobId)
                    .orElseThrow();
            failed.fail(message, 0, 0, 0, actorId);
            jobRepository.saveAndFlush(failed);
            return null;
        });
    }

    public EmployeeImportJobResponse getJob(UUID jobId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            EmployeeImportJob job = jobRepository.findActive(tenantId, jobId)
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.NOT_FOUND, "NOT_FOUND", "Import job not found"));
            return toResponse(job, errorRepository.findForJob(tenantId, jobId));
        });
    }

    public byte[] errorReportCsv(UUID jobId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            EmployeeImportJob job = jobRepository.findActive(tenantId, jobId)
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.NOT_FOUND, "NOT_FOUND", "Import job not found"));
            StringBuilder csv = new StringBuilder("rowNumber,column,message\n");
            for (EmployeeImportRowError error : errorRepository.findForJob(
                    tenantId, job.getImportJobId())) {
                csv.append(error.getRowNumber()).append(',')
                        .append(EmployeeImportParser.csvEscape(error.getColumnName())).append(',')
                        .append(EmployeeImportParser.csvEscape(error.getMessage())).append('\n');
            }
            return csv.toString().getBytes(StandardCharsets.UTF_8);
        });
    }

    public byte[] template(String formatValue, AuthenticatedUser principal) {
        auditActor.requireTenantId(principal);
        String format = formatValue == null ? "csv" : formatValue.trim().toLowerCase(Locale.ROOT);
        return switch (format) {
            case "csv" -> parser.templateCsv();
            case "xlsx" -> parser.templateXlsx();
            default -> throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Template format must be csv or xlsx");
        };
    }

    private void validateRows(
            UUID tenantId,
            List<EmployeeImportParser.ParsedRow> rows,
            List<PreparedRow> prepared,
            List<RowIssue> issues) {
        Set<String> seenEmails = new HashSet<>();
        Set<String> seenCodes = new HashSet<>();
        for (EmployeeImportParser.ParsedRow row : rows) {
            List<RowIssue> rowIssues = new ArrayList<>();
            Map<String, String> values = new LinkedHashMap<>(row.values());

            String firstName = normalize(values.get("firstName"));
            if (firstName == null) {
                rowIssues.add(new RowIssue(row.rowNumber(), "firstName", "First name is required"));
            } else if (firstName.length() > 100) {
                rowIssues.add(new RowIssue(row.rowNumber(), "firstName",
                        "First name supports up to 100 characters"));
            }
            String lastName = normalize(values.get("lastName"));
            if (lastName == null) {
                rowIssues.add(new RowIssue(row.rowNumber(), "lastName", "Last name is required"));
            } else if (lastName.length() > 100) {
                rowIssues.add(new RowIssue(row.rowNumber(), "lastName",
                        "Last name supports up to 100 characters"));
            }
            String middleName = normalize(values.get("middleName"));
            if (middleName != null && middleName.length() > 100) {
                rowIssues.add(new RowIssue(row.rowNumber(), "middleName",
                        "Middle name supports up to 100 characters"));
            }

            String officialEmail = normalizeEmail(values.get("officialEmail"));
            if (officialEmail == null) {
                rowIssues.add(new RowIssue(row.rowNumber(), "officialEmail",
                        "Official email is required"));
            } else if (!officialEmail.matches(EMAIL_PATTERN) || officialEmail.length() > 255) {
                rowIssues.add(new RowIssue(row.rowNumber(), "officialEmail",
                        "Official email must be a valid email address"));
            } else if (!seenEmails.add(officialEmail)) {
                rowIssues.add(new RowIssue(row.rowNumber(), "officialEmail",
                        "Duplicate official email in this file"));
            } else if (employeeRepository.existsActiveOfficialEmail(officialEmail)) {
                rowIssues.add(new RowIssue(row.rowNumber(), "officialEmail",
                        "Official email already exists in this tenant"));
            }

            String personalEmail = normalizeEmail(values.get("personalEmail"));
            if (personalEmail != null
                    && (!personalEmail.matches(EMAIL_PATTERN) || personalEmail.length() > 255)) {
                rowIssues.add(new RowIssue(row.rowNumber(), "personalEmail",
                        "Personal email must be a valid email address"));
            }

            String contactNumber = normalize(values.get("contactNumber"));
            if (contactNumber != null
                    && (contactNumber.length() > 30 || !contactNumber.matches(MOBILE_PATTERN))) {
                rowIssues.add(new RowIssue(row.rowNumber(), "contactNumber",
                        "Contact number must be a valid Indian mobile number"));
            }

            String employeeCode = normalize(values.get("employeeCode"));
            if (employeeCode != null) {
                employeeCode = EmpValidation.normalizeCode(employeeCode);
                if (employeeCode.length() > 40) {
                    rowIssues.add(new RowIssue(row.rowNumber(), "employeeCode",
                            "Employee code supports up to 40 characters"));
                } else if (!seenCodes.add(employeeCode)) {
                    rowIssues.add(new RowIssue(row.rowNumber(), "employeeCode",
                            "Duplicate employee code in this file"));
                } else if (employeeRepository.existsActiveCode(employeeCode)) {
                    rowIssues.add(new RowIssue(row.rowNumber(), "employeeCode",
                            "Employee code already exists in this tenant"));
                }
            }

            String gender = normalize(values.get("gender"));
            if (gender != null) {
                gender = gender.toUpperCase(Locale.ROOT);
                if (!GENDERS.contains(gender)) {
                    rowIssues.add(new RowIssue(row.rowNumber(), "gender",
                            "Gender must be MALE, FEMALE or OTHER"));
                }
            }

            LocalDate dateOfBirth = parseDate(
                    values.get("dateOfBirth"), "dateOfBirth", row.rowNumber(), rowIssues);
            if (dateOfBirth != null && !dateOfBirth.isBefore(LocalDate.now())) {
                rowIssues.add(new RowIssue(row.rowNumber(), "dateOfBirth",
                        "Date of birth must be in the past"));
            }

            LocalDate dateOfJoining = parseDate(
                    values.get("dateOfJoining"), "dateOfJoining", row.rowNumber(), rowIssues);
            if (dateOfJoining == null && normalize(values.get("dateOfJoining")) == null) {
                rowIssues.add(new RowIssue(row.rowNumber(), "dateOfJoining",
                        "Date of joining is required"));
            } else if (dateOfJoining != null) {
                try {
                    EmpValidation.validateJoiningDate(dateOfJoining, joiningLookaheadDays);
                } catch (BusinessException exception) {
                    rowIssues.add(new RowIssue(row.rowNumber(), "dateOfJoining",
                            exception.getMessage()));
                }
            }

            UUID departmentId = parseUuid(values.get("departmentId"), "departmentId",
                    row.rowNumber(), rowIssues);
            if (departmentId != null && departmentRepository.findActiveById(departmentId).isEmpty()) {
                rowIssues.add(new RowIssue(row.rowNumber(), "departmentId",
                        "Department does not exist in this tenant"));
            }
            UUID designationId = parseUuid(values.get("designationId"), "designationId",
                    row.rowNumber(), rowIssues);
            if (designationId != null && designationRepository.findActiveById(designationId).isEmpty()) {
                rowIssues.add(new RowIssue(row.rowNumber(), "designationId",
                        "Designation does not exist in this tenant"));
            }
            UUID employmentTypeId = parseUuid(values.get("employmentTypeId"), "employmentTypeId",
                    row.rowNumber(), rowIssues);
            if (employmentTypeId != null
                    && employmentTypeRepository.findActiveById(employmentTypeId).isEmpty()) {
                rowIssues.add(new RowIssue(row.rowNumber(), "employmentTypeId",
                        "Employment type does not exist in this tenant"));
            }
            UUID workLocationId = parseUuid(values.get("workLocationId"), "workLocationId",
                    row.rowNumber(), rowIssues);
            if (workLocationId != null
                    && workLocationRepository.findActiveById(workLocationId).isEmpty()) {
                rowIssues.add(new RowIssue(row.rowNumber(), "workLocationId",
                        "Work location does not exist in this tenant"));
            }
            UUID employeeCategoryId = parseUuid(
                    values.get("employeeCategoryId"), "employeeCategoryId",
                    row.rowNumber(), rowIssues);
            if (employeeCategoryId != null
                    && employeeCategoryRepository.findActiveById(employeeCategoryId).isEmpty()) {
                rowIssues.add(new RowIssue(row.rowNumber(), "employeeCategoryId",
                        "Employee category does not exist in this tenant"));
            }
            UUID reportingManagerId = parseUuid(
                    values.get("reportingManagerId"), "reportingManagerId",
                    row.rowNumber(), rowIssues);
            if (reportingManagerId != null
                    && employeeRepository.findActiveById(reportingManagerId).isEmpty()) {
                rowIssues.add(new RowIssue(row.rowNumber(), "reportingManagerId",
                        "Reporting manager does not exist in this tenant"));
            }

            BigDecimal workExperience = parseDecimal(
                    values.get("workExperienceYears"), "workExperienceYears",
                    row.rowNumber(), rowIssues);
            if (workExperience != null) {
                if (workExperience.signum() < 0) {
                    rowIssues.add(new RowIssue(row.rowNumber(), "workExperienceYears",
                            "Work experience cannot be negative"));
                } else if (workExperience.scale() > 1) {
                    rowIssues.add(new RowIssue(row.rowNumber(), "workExperienceYears",
                            "Work experience supports at most one decimal place"));
                } else if (workExperience.compareTo(new BigDecimal("1000")) >= 0) {
                    rowIssues.add(new RowIssue(row.rowNumber(), "workExperienceYears",
                            "Work experience must be less than 1000"));
                }
            }

            String qualification = normalize(values.get("qualification"));
            if (qualification != null && qualification.length() > 200) {
                rowIssues.add(new RowIssue(row.rowNumber(), "qualification",
                        "Qualification supports up to 200 characters"));
            }

            if (!rowIssues.isEmpty()) {
                issues.addAll(rowIssues);
                continue;
            }

            prepared.add(new PreparedRow(
                    row.rowNumber(),
                    new EmployeeRequest(
                            employeeCode,
                            firstName,
                            middleName,
                            lastName,
                            dateOfBirth,
                            gender,
                            null,
                            null,
                            personalEmail,
                            officialEmail,
                            contactNumber,
                            dateOfJoining,
                            departmentId,
                            designationId,
                            reportingManagerId,
                            employmentTypeId,
                            workLocationId,
                            qualification,
                            workExperience,
                            null,
                            employeeCategoryId)));
        }
    }

    private LocalDate parseDate(
            String value, String column, int rowNumber, List<RowIssue> issues) {
        String normalized = normalize(value);
        if (normalized == null) {
            return null;
        }
        try {
            return LocalDate.parse(normalized);
        } catch (RuntimeException exception) {
            issues.add(new RowIssue(rowNumber, column,
                    "Must be a valid date in YYYY-MM-DD format"));
            return null;
        }
    }

    private UUID parseUuid(
            String value, String column, int rowNumber, List<RowIssue> issues) {
        String normalized = normalize(value);
        if (normalized == null) {
            return null;
        }
        try {
            return UUID.fromString(normalized);
        } catch (IllegalArgumentException exception) {
            issues.add(new RowIssue(rowNumber, column, "Must be a valid UUID"));
            return null;
        }
    }

    private BigDecimal parseDecimal(
            String value, String column, int rowNumber, List<RowIssue> issues) {
        String normalized = normalize(value);
        if (normalized == null) {
            return null;
        }
        try {
            return new BigDecimal(normalized);
        } catch (NumberFormatException exception) {
            issues.add(new RowIssue(rowNumber, column, "Must be a valid number"));
            return null;
        }
    }

    private static String normalizeMode(String value) {
        if (value == null || value.isBlank()) {
            return EmployeeImportJob.MODE_VALIDATE_ONLY;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        if ("VALIDATE".equals(normalized)) {
            normalized = EmployeeImportJob.MODE_VALIDATE_ONLY;
        }
        if (!EmployeeImportJob.MODE_VALIDATE_ONLY.equals(normalized)
                && !EmployeeImportJob.MODE_COMMIT.equals(normalized)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Mode must be VALIDATE_ONLY or COMMIT");
        }
        return normalized;
    }

    private static String normalize(String value) {
        return EmpValidation.normalizeOptional(value);
    }

    private static String normalizeEmail(String value) {
        return EmpValidation.normalizeEmail(value);
    }

    private static String messageOf(RuntimeException exception) {
        if (exception instanceof BusinessException businessException
                && businessException.getMessage() != null) {
            return businessException.getMessage();
        }
        return "Row could not be imported";
    }

    private static EmployeeImportJobResponse toResponse(
            EmployeeImportJob job, List<EmployeeImportRowError> errors) {
        return new EmployeeImportJobResponse(
                job.getImportJobId(),
                job.getFileName(),
                job.getFileFormat(),
                job.getMode(),
                job.getJobStatus(),
                job.getTotalRows(),
                job.getValidRows(),
                job.getInvalidRows(),
                job.getImportedRows(),
                job.getErrorMessage(),
                job.getStartedAt(),
                job.getCompletedAt(),
                errors.stream()
                        .map(error -> new EmployeeImportJobResponse.RowError(
                                error.getRowNumber(), error.getColumnName(), error.getMessage()))
                        .toList());
    }

    private record RowIssue(int rowNumber, String column, String message) {
    }

    private record PreparedRow(int rowNumber, EmployeeRequest request) {
    }
}
