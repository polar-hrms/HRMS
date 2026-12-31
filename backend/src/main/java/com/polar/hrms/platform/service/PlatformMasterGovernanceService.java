package com.polar.hrms.platform.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.platform.dto.PlatformMasterDtos.LeaveCategoryRequest;
import com.polar.hrms.platform.dto.PlatformMasterDtos.MasterRequest;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.entity.Tenant;
import com.polar.hrms.tenant.repository.TenantRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * PADM-020: deactivation with reference protection and validated import for
 * the platform-owned global masters.
 */
@Service
public class PlatformMasterGovernanceService {

    private static final String CODE_PATTERN = "^[A-Za-z0-9_]+$";

    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;
    private final PlatformMasterDataService masterDataService;
    private final TenantRepository tenantRepository;
    private final TenantAwareTransactionCallback transactionCallback;

    public PlatformMasterGovernanceService(
            JdbcTemplate jdbcTemplate,
            AuditService auditService,
            PlatformMasterDataService masterDataService,
            TenantRepository tenantRepository,
            TenantAwareTransactionCallback transactionCallback) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
        this.masterDataService = masterDataService;
        this.tenantRepository = tenantRepository;
        this.transactionCallback = transactionCallback;
    }

    private record MasterDef(
            String table,
            String idColumn,
            String codeColumn,
            String nameColumn,
            List<String> referenceQueries) {
    }

    private MasterDef definition(String master) {
        return switch (normalize(master)) {
            case "COUNTRIES" -> new MasterDef("sys_countries", "country_id", "iso_code", "name", List.of(
                    "SELECT count(*) FROM polar_org.org_organization_profiles WHERE country_id = ? AND is_deleted = FALSE",
                    "SELECT count(*) FROM polar_org.org_branches WHERE country_id = ? AND is_deleted = FALSE",
                    "SELECT count(*) FROM polar_org.org_work_locations WHERE country_id = ? AND is_deleted = FALSE"));
            case "STATES" -> new MasterDef("sys_states", "state_id", "code", "name", List.of(
                    "SELECT count(*) FROM polar_org.org_organization_profiles WHERE state_id = ? AND is_deleted = FALSE",
                    "SELECT count(*) FROM polar_org.org_branches WHERE state_id = ? AND is_deleted = FALSE",
                    "SELECT count(*) FROM polar_org.org_work_locations WHERE state_id = ? AND is_deleted = FALSE",
                    "SELECT count(*) FROM polar_att.att_holidays WHERE applicable_state_id = ? AND is_deleted = FALSE"));
            case "CITIES" -> new MasterDef("sys_cities", "city_id", "name", "name", List.of(
                    "SELECT count(*) FROM polar_org.org_organization_profiles WHERE city_id = ? AND is_deleted = FALSE",
                    "SELECT count(*) FROM polar_org.org_branches WHERE city_id = ? AND is_deleted = FALSE",
                    "SELECT count(*) FROM polar_org.org_work_locations WHERE city_id = ? AND is_deleted = FALSE"));
            case "EMPLOYMENT_TYPES" -> new MasterDef("sys_employment_types", "employment_type_id", "code", "name", List.of(
                    "SELECT count(*) FROM polar_org.org_employment_types WHERE sys_employment_type_id = ? AND is_deleted = FALSE"));
            case "DOCUMENT_CATEGORIES" -> new MasterDef("sys_document_categories", "document_category_id", "code", "name", List.of(
                    "SELECT count(*) FROM polar_emp.emp_employee_documents WHERE document_category_id = ? AND is_deleted = FALSE"));
            case "GENDERS" -> new MasterDef("sys_genders", "gender_id", "code", "name", List.of(
                    "SELECT count(*) FROM polar_emp.emp_employees WHERE gender_id = ? AND is_deleted = FALSE",
                    "SELECT count(*) FROM polar_emp.emp_employee_family WHERE gender_id = ? AND is_deleted = FALSE"));
            case "MARITAL_STATUSES" -> new MasterDef("sys_marital_statuses", "marital_status_id", "code", "name", List.of(
                    "SELECT count(*) FROM polar_emp.emp_employees WHERE marital_status_id = ? AND is_deleted = FALSE",
                    "SELECT count(*) FROM polar_emp.emp_employee_family WHERE marital_status_id = ? AND is_deleted = FALSE"));
            case "LEAVE_CATEGORIES" -> new MasterDef("sys_leave_categories", "leave_category_id", "code", "name", List.of(
                    "SELECT count(*) FROM polar_lev.lev_leave_types WHERE sys_leave_category_id = ? AND is_deleted = FALSE"));
            case "PUNCH_TYPES" -> new MasterDef("sys_punch_types", "punch_type_id", "code", "name", List.of(
                    "SELECT count(*) FROM polar_att.att_records WHERE check_in_punch_type_id = ? AND is_deleted = FALSE",
                    "SELECT count(*) FROM polar_att.att_records WHERE check_out_punch_type_id = ? AND is_deleted = FALSE"));
            default -> throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Unsupported master. Use COUNTRIES, STATES, CITIES, EMPLOYMENT_TYPES, "
                            + "DOCUMENT_CATEGORIES, GENDERS, MARITAL_STATUSES, LEAVE_CATEGORIES or PUNCH_TYPES");
        };
    }

    @Transactional
    public Map<String, Object> deactivate(String master, UUID id, UUID actorId) {
        MasterDef def = definition(master);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT " + def.codeColumn() + " AS code, " + def.nameColumn() + " AS name, is_active "
                        + "FROM polar_sys." + def.table() + " WHERE " + def.idColumn() + " = ? AND is_deleted = FALSE",
                id);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Master row not found");
        }
        Map<String, Object> row = rows.get(0);
        boolean active = Boolean.TRUE.equals(row.get("is_active"));
        // Tenant tables are RLS-protected, so count references one tenant
        // context at a time instead of relying on an unscoped count.
        long referenceCount = 0;
        for (Tenant tenant : tenantRepository.findAll()) {
            if (tenant.isDeleted()) {
                continue;
            }
            long perTenant = transactionCallback.executeInTenant(tenant.getTenantId(), () -> {
                long count = 0;
                for (String query : def.referenceQueries()) {
                    Long value = jdbcTemplate.queryForObject(query, Long.class, id);
                    count += value == null ? 0 : value;
                }
                return count;
            });
            referenceCount += perTenant;
        }
        if (referenceCount > 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "MASTER_IN_USE",
                    "This master value is referenced by " + referenceCount
                            + " existing record(s) and cannot be deactivated");
        }
        if (!active) {
            return Map.of("master", normalize(master), "masterId", id.toString(), "active", false);
        }
        jdbcTemplate.update(
                "UPDATE polar_sys." + def.table()
                        + " SET is_active = FALSE, status = 0, updated_by = ?, updated_at = CURRENT_TIMESTAMP, "
                        + "row_version = row_version + 1 WHERE " + def.idColumn() + " = ?",
                actorId, id);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("master", normalize(master));
        metadata.put("masterId", id.toString());
        metadata.put("code", row.get("code"));
        metadata.put("name", row.get("name"));
        metadata.put("active", false);
        auditService.record("PLATFORM_MASTER_DEACTIVATED", "GLOBAL_MASTER", id, metadata);
        return Map.of("master", normalize(master), "masterId", id.toString(), "active", false);
    }

    /**
     * Imports coded master rows. Validation runs on the full file first; a
     * single invalid row rejects the whole file and no rows are written.
     */
    @Transactional
    public Map<String, Object> importRows(
            String master, List<Map<String, Object>> rows, boolean dryRun, UUID actorId) {
        String normalized = normalize(master);
        String table = switch (normalized) {
            case "EMPLOYMENT_TYPES" -> "sys_employment_types";
            case "DOCUMENT_CATEGORIES" -> "sys_document_categories";
            case "GENDERS" -> "sys_genders";
            case "MARITAL_STATUSES" -> "sys_marital_statuses";
            case "LEAVE_CATEGORIES" -> "sys_leave_categories";
            case "PUNCH_TYPES" -> "sys_punch_types";
            default -> throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Import is supported for coded masters only");
        };
        List<Map<String, Object>> safeRows = rows == null ? List.of() : rows;
        List<Map<String, Object>> errors = new ArrayList<>();
        List<Map<String, Object>> valid = new ArrayList<>();
        Set<String> seenCodes = new HashSet<>();
        int rowNumber = 0;
        for (Map<String, Object> row : safeRows) {
            rowNumber++;
            Map<String, Object> input = row == null ? Map.of() : row;
            String code = text(input.get("code")).toUpperCase(Locale.ROOT);
            String name = text(input.get("name"));
            if (code.isEmpty()) {
                addError(errors, rowNumber, "code", "Code is required");
            } else if (!code.matches(CODE_PATTERN) || code.length() > 40) {
                addError(errors, rowNumber, "code", "Code may contain letters, digits and underscores (max 40)");
            } else if (!seenCodes.add(code)) {
                addError(errors, rowNumber, "code", "Duplicate code in file");
            } else if (existsInTable(table, code)) {
                addError(errors, rowNumber, "code", "Code already exists");
            }
            if (name.isEmpty()) {
                addError(errors, rowNumber, "name", "Name is required");
            } else if (name.length() > 120) {
                addError(errors, rowNumber, "name", "Name must be at most 120 characters");
            }
            Map<String, Object> normalizedRow = new HashMap<>();
            normalizedRow.put("code", code);
            normalizedRow.put("name", name);
            normalizedRow.put("description", text(input.get("description")));
            normalizedRow.put("paid", input.get("paid"));
            normalizedRow.put("statutory", input.get("statutory"));
            valid.add(normalizedRow);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("master", normalized);
        result.put("dryRun", dryRun);
        result.put("totalRows", safeRows.size());
        result.put("validRows", errors.isEmpty() ? safeRows.size() : 0);
        result.put("inserted", 0);
        result.put("committed", false);
        result.put("errors", errors);
        if (!errors.isEmpty() || dryRun || safeRows.isEmpty()) {
            return result;
        }

        int inserted = 0;
        for (Map<String, Object> row : valid) {
            String code = (String) row.get("code");
            String name = (String) row.get("name");
            String description = (String) row.get("description");
            if (normalized.equals("LEAVE_CATEGORIES")) {
                boolean paid = !(row.get("paid") instanceof Boolean value) || value;
                boolean statutory = Boolean.TRUE.equals(row.get("statutory"));
                masterDataService.createLeaveCategory(new LeaveCategoryRequest(
                        code, name, description.isEmpty() ? null : description, paid, statutory, true), actorId);
            } else {
                masterDataService.createCodedMaster(normalized,
                        new MasterRequest(code, name, description.isEmpty() ? null : description, true), actorId);
            }
            inserted++;
        }
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("master", normalized);
        metadata.put("totalRows", safeRows.size());
        metadata.put("inserted", inserted);
        auditService.record("PLATFORM_MASTER_IMPORTED", "GLOBAL_MASTER", null, metadata);
        result.put("validRows", safeRows.size());
        result.put("inserted", inserted);
        result.put("committed", true);
        return result;
    }

    private boolean existsInTable(String table, String code) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM polar_sys." + table
                        + " WHERE upper(code) = ? AND is_deleted = FALSE",
                Integer.class, code);
        return count != null && count > 0;
    }

    private void addError(
            List<Map<String, Object>> errors, int row, String field, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("row", row);
        error.put("field", field);
        error.put("message", message);
        errors.add(error);
    }

    private String text(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    private String normalize(String master) {
        return master == null ? "" : master.trim().toUpperCase(Locale.ROOT);
    }
}
