package com.polar.hrms.tenant.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.AuthorityChecker;
import com.polar.hrms.tenant.dto.TenantRolePermissionsUpdateRequest;
import com.polar.hrms.tenant.dto.TenantRoleWriteRequest;
import com.polar.hrms.tenant.dto.TenantUserRoleResponse;
import com.polar.hrms.tenant.dto.UserRoleAssignRequest;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.dto.TenantRolePermissionResponse;
import com.polar.hrms.tenant.dto.TenantRolePermissionsResponse;
import com.polar.hrms.tenant.dto.TenantRoleResponse;
import jakarta.persistence.EntityManager;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Read-only view of the seeded tenant RBAC catalogue (Phase 16).
 *
 * <p>The four tenant roles are global rows ({@code tenant_id IS NULL}); a tenant
 * can inspect them but cannot edit or delete them. Member counts are always
 * scoped to the authenticated tenant.</p>
 */
@Service
public class TenantRoleService {

    /** Fixed display order: the highest-privilege tenant role first. */
    private static final List<String> BUILT_IN_ROLE_CODES =
            List.of("TENANT_ADMIN", "HR_ADMIN", "MANAGER", "EMPLOYEE");

    private static final String ROLE_SELECT = """
            SELECT r.code,
                   r.name,
                   r.status,
                   r.is_active,
                   r.created_at::date,
                   (SELECT COUNT(*)
                      FROM polar_iam.iam_role_permissions rp
                      JOIN polar_iam.iam_permissions p
                        ON p.permission_id = rp.permission_id
                     WHERE rp.role_id = r.role_id
                       AND rp.is_deleted = FALSE
                       AND p.is_deleted = FALSE) AS permission_count,
                   (SELECT COUNT(*)
                      FROM polar_iam.iam_user_role_assignments a
                     WHERE a.role_id = r.role_id
                       AND a.tenant_id = ?1
                       AND a.is_deleted = FALSE
                       AND a.is_active = TRUE) AS member_count,
                   CASE WHEN r.tenant_id IS NULL THEN 'BUILT_IN' ELSE 'CUSTOM' END AS role_type
              FROM polar_iam.iam_roles r
             WHERE r.is_deleted = FALSE
               AND ((r.tenant_id IS NULL
                     AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN', 'MANAGER', 'EMPLOYEE'))
                    OR r.tenant_id = ?2)
             ORDER BY CASE WHEN r.tenant_id IS NULL THEN 0 ELSE 1 END,
                      CASE r.code
                        WHEN 'TENANT_ADMIN' THEN 1
                        WHEN 'HR_ADMIN' THEN 2
                        WHEN 'MANAGER' THEN 3
                        WHEN 'EMPLOYEE' THEN 4
                        ELSE 5
                      END,
                      r.name
            """;

    private final EntityManager entityManager;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;
    private final AuthorityChecker authorityChecker;

    public TenantRoleService(
            EntityManager entityManager,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            JdbcTemplate jdbcTemplate,
            AuditService auditService,
            AuthorityChecker authorityChecker) {
        this.entityManager = entityManager;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
        this.authorityChecker = authorityChecker;
    }

    public List<TenantRoleResponse> list(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            @SuppressWarnings("unchecked")
            List<Object[]> rows = entityManager.createNativeQuery(ROLE_SELECT)
                    .setParameter(1, tenantId)
                    .setParameter(2, tenantId)
                    .getResultList();
            return rows.stream().map(this::toResponse).toList();
        });
    }

    public TenantRolePermissionsResponse permissions(String roleCode, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String code = normalizeRoleCode(roleCode);
        return transactionCallback.executeInTenant(tenantId,
                () -> permissionsResponse(tenantId, code));
    }

    public List<TenantRolePermissionResponse> permissionCatalog(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> jdbcTemplate.query("""
                SELECT code, description FROM polar_iam.iam_permissions
                 WHERE is_deleted = FALSE AND is_active = TRUE AND status = 1
                 ORDER BY code
                """, (rs, rowNum) -> new TenantRolePermissionResponse(
                rs.getString("code"), rs.getString("description"))));
    }

    public TenantRolePermissionsResponse createRole(
            TenantRoleWriteRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = request.code() == null || request.code().isBlank()
                ? deriveCode(request.name())
                : request.code().trim().toUpperCase(Locale.ROOT);
        if (BUILT_IN_ROLE_CODES.contains(code) || "PLATFORM_ADMIN".equals(code)) {
            throw new BusinessException(HttpStatus.CONFLICT, "ROLE_CODE_EXISTS",
                    "Role code already exists");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            Integer existing = jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM polar_iam.iam_roles
                     WHERE is_deleted = FALSE AND code = ?
                       AND (tenant_id IS NULL OR tenant_id = ?)
                    """, Integer.class, code, tenantId);
            if (existing != null && existing > 0) {
                throw new BusinessException(HttpStatus.CONFLICT, "ROLE_CODE_EXISTS",
                        "Role code already exists");
            }
            Set<String> codes = normalizePermissionCodes(request.permissionCodes());
            ensureWithinCeiling(codes, principal);
            Timestamp now = Timestamp.from(Instant.now());
            UUID roleId = jdbcTemplate.queryForObject("""
                    INSERT INTO polar_iam.iam_roles
                        (tenant_id, code, name, created_by, created_at, updated_by, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    RETURNING role_id
                    """, UUID.class, tenantId, code, request.name().trim(), actorId, now,
                    actorId, now);
            replaceRolePermissions(roleId, codes, actorId, now);
            auditService.record("ROLE_CREATED", "IAM_ROLE", roleId, Map.of(
                    "code", code, "name", request.name().trim(),
                    "permissions", String.valueOf(codes.size())));
            return permissionsResponse(tenantId, code);
        });
    }

    public TenantRolePermissionsResponse updateRole(
            String roleCode, TenantRoleWriteRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = normalizeRoleCode(roleCode);
        return transactionCallback.executeInTenant(tenantId, () -> {
            UUID roleId = requireCustomRoleId(tenantId, code);
            Timestamp now = Timestamp.from(Instant.now());
            jdbcTemplate.update("""
                    UPDATE polar_iam.iam_roles
                       SET name = ?, updated_by = ?, updated_at = ?,
                           row_version = row_version + 1
                     WHERE role_id = ? AND tenant_id = ?
                    """, request.name().trim(), actorId, now, roleId, tenantId);
            if (request.permissionCodes() != null) {
                Set<String> codes = normalizePermissionCodes(request.permissionCodes());
                ensureWithinCeiling(codes, principal);
                replaceRolePermissions(roleId, codes, actorId, now);
                auditService.record("ROLE_PERMISSIONS_UPDATED", "IAM_ROLE", roleId,
                        Map.of("code", code, "permissions", String.valueOf(codes.size())));
            }
            auditService.record("ROLE_UPDATED", "IAM_ROLE", roleId,
                    Map.of("code", code, "name", request.name().trim()));
            return permissionsResponse(tenantId, code);
        });
    }

    public TenantRolePermissionsResponse updatePermissions(
            String roleCode, TenantRolePermissionsUpdateRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = normalizeRoleCode(roleCode);
        Set<String> codes = normalizePermissionCodes(request.permissionCodes());
        return transactionCallback.executeInTenant(tenantId, () -> {
            UUID roleId = requireCustomRoleId(tenantId, code);
            ensureWithinCeiling(codes, principal);
            replaceRolePermissions(roleId, codes, actorId, Timestamp.from(Instant.now()));
            jdbcTemplate.update("""
                    UPDATE polar_iam.iam_roles
                       SET updated_by = ?, updated_at = ?, row_version = row_version + 1
                     WHERE role_id = ? AND tenant_id = ?
                    """, actorId, Timestamp.from(Instant.now()), roleId, tenantId);
            auditService.record("ROLE_PERMISSIONS_UPDATED", "IAM_ROLE", roleId,
                    Map.of("code", code, "permissions", String.valueOf(codes.size())));
            return permissionsResponse(tenantId, code);
        });
    }

    public List<TenantUserRoleResponse> listUsers(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> jdbcTemplate.query("""
                SELECT u.tenant_user_id, u.email, u.display_name,
                       COALESCE(string_agg(DISTINCT r.code, ',' ORDER BY r.code), '') AS roles
                  FROM polar_tenant.tenant_users u
                  LEFT JOIN polar_iam.iam_user_role_assignments a
                    ON a.tenant_id = u.tenant_id AND a.tenant_user_id = u.tenant_user_id
                   AND a.is_deleted = FALSE AND a.is_active = TRUE AND a.status = 1
                  LEFT JOIN polar_iam.iam_roles r
                    ON r.role_id = a.role_id AND r.is_deleted = FALSE
                   AND (r.tenant_id IS NULL OR r.tenant_id = u.tenant_id)
                 WHERE u.tenant_id = ? AND u.is_deleted = FALSE
                 GROUP BY u.tenant_user_id, u.email, u.display_name
                 ORDER BY u.display_name
                """, (rs, rowNum) -> {
            String roles = rs.getString("roles");
            return new TenantUserRoleResponse(
                    (UUID) rs.getObject("tenant_user_id"),
                    rs.getString("email"),
                    rs.getString("display_name"),
                    roles == null || roles.isBlank() ? List.of() : List.of(roles.split(",")));
        }, tenantId));
    }

    public TenantUserRoleResponse assignUserRole(
            UUID userId, UserRoleAssignRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = normalizeRoleCode(request.roleCode());
        return transactionCallback.executeInTenant(tenantId, () -> {
            Integer userExists = jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM polar_tenant.tenant_users
                     WHERE tenant_id = ? AND tenant_user_id = ? AND is_deleted = FALSE
                    """, Integer.class, tenantId, userId);
            if (userExists == null || userExists == 0) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND",
                        "User was not found");
            }
            UUID roleId = findRoleId(tenantId, code);
            if (roleId == null) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                        "Role does not exist");
            }
            Set<String> rolePermissions = new LinkedHashSet<>(jdbcTemplate.queryForList("""
                    SELECT p.code FROM polar_iam.iam_role_permissions rp
                    JOIN polar_iam.iam_permissions p ON p.permission_id = rp.permission_id
                    WHERE rp.role_id = ? AND rp.is_deleted = FALSE
                      AND p.is_deleted = FALSE AND p.is_active = TRUE
                    """, String.class, roleId));
            ensureWithinCeiling(rolePermissions, principal);
            Timestamp now = Timestamp.from(Instant.now());
            jdbcTemplate.update("""
                    UPDATE polar_iam.iam_user_role_assignments
                       SET is_deleted = TRUE, is_active = FALSE, status = 2,
                           deleted_by = ?, deleted_at = ?, updated_by = ?, updated_at = ?,
                           row_version = row_version + 1
                     WHERE tenant_id = ? AND tenant_user_id = ? AND is_deleted = FALSE
                    """, actorId, now, actorId, now, tenantId, userId);
            jdbcTemplate.update("""
                    INSERT INTO polar_iam.iam_user_role_assignments
                        (tenant_id, tenant_user_id, role_id, created_by, created_at,
                         updated_by, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, tenantId, userId, roleId, actorId, now, actorId, now);
            auditService.record("USER_ROLE_CHANGED", "TENANT_USER", userId,
                    Map.of("roleCode", code, "tenantId", tenantId.toString()));
            return new TenantUserRoleResponse(userId,
                    jdbcTemplate.queryForObject(
                            "SELECT email FROM polar_tenant.tenant_users WHERE tenant_user_id = ?",
                            String.class, userId),
                    jdbcTemplate.queryForObject(
                            "SELECT display_name FROM polar_tenant.tenant_users WHERE tenant_user_id = ?",
                            String.class, userId),
                    List.of(code));
        });
    }

    private TenantRolePermissionsResponse permissionsResponse(UUID tenantId, String code) {
        UUID roleId = findRoleId(tenantId, code);
        if (roleId == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Role does not exist");
        }
        Map<String, Object> role = jdbcTemplate.queryForMap(
                "SELECT code, name FROM polar_iam.iam_roles WHERE role_id = ?", roleId);
        List<TenantRolePermissionResponse> rows = jdbcTemplate.query("""
                SELECT p.code, p.description
                  FROM polar_iam.iam_role_permissions rp
                  JOIN polar_iam.iam_permissions p ON p.permission_id = rp.permission_id
                 WHERE rp.role_id = ? AND rp.is_deleted = FALSE AND p.is_deleted = FALSE
                 ORDER BY p.code
                """, (rs, rowNum) -> new TenantRolePermissionResponse(
                rs.getString("code"), rs.getString("description")), roleId);
        return new TenantRolePermissionsResponse(
                (String) role.get("code"), (String) role.get("name"), rows.size(), rows);
    }

    private UUID findRoleId(UUID tenantId, String code) {
        List<UUID> rows = jdbcTemplate.query("""
                SELECT role_id FROM polar_iam.iam_roles
                 WHERE is_deleted = FALSE AND code = ?
                   AND ((tenant_id IS NULL AND code IN
                        ('TENANT_ADMIN','HR_ADMIN','MANAGER','EMPLOYEE'))
                        OR tenant_id = ?)
                 ORDER BY CASE WHEN tenant_id = ? THEN 0 ELSE 1 END
                 LIMIT 1
                """, (rs, rowNum) -> (UUID) rs.getObject(1), code, tenantId, tenantId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private UUID requireCustomRoleId(UUID tenantId, String code) {
        if (BUILT_IN_ROLE_CODES.contains(code)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "SYSTEM_ROLE_IMMUTABLE",
                    "System roles cannot be edited");
        }
        List<UUID> rows = jdbcTemplate.query("""
                SELECT role_id FROM polar_iam.iam_roles
                 WHERE tenant_id = ? AND code = ? AND is_deleted = FALSE
                """, (rs, rowNum) -> (UUID) rs.getObject(1), tenantId, code);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Role does not exist");
        }
        return rows.get(0);
    }

    private void replaceRolePermissions(
            UUID roleId, Set<String> codes, UUID actorId, Timestamp now) {
        jdbcTemplate.update("DELETE FROM polar_iam.iam_role_permissions WHERE role_id = ?", roleId);
        for (String code : codes) {
            UUID permissionId = jdbcTemplate.queryForObject(
                    "SELECT permission_id FROM polar_iam.iam_permissions "
                            + "WHERE code = ? AND is_deleted = FALSE AND is_active = TRUE",
                    UUID.class, code);
            jdbcTemplate.update("""
                    INSERT INTO polar_iam.iam_role_permissions
                        (role_id, permission_id, created_by, created_at, updated_by, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, roleId, permissionId, actorId, now, actorId, now);
        }
    }

    private Set<String> normalizePermissionCodes(List<String> permissionCodes) {
        Set<String> codes = new LinkedHashSet<>();
        List<String> requested = permissionCodes == null ? List.of() : permissionCodes;
        List<String> existing = jdbcTemplate.queryForList(
                "SELECT code FROM polar_iam.iam_permissions "
                        + "WHERE is_deleted = FALSE AND is_active = TRUE", String.class);
        for (String raw : requested) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String code = raw.trim().toUpperCase(Locale.ROOT);
            if (!existing.contains(code)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "UNKNOWN_PERMISSION",
                        "Unknown permission: " + raw);
            }
            codes.add(code);
        }
        return codes;
    }

    private void ensureWithinCeiling(Collection<String> codes, AuthenticatedUser principal) {
        Set<String> actorPermissions = principal == null || principal.permissions() == null
                ? Set.of() : Set.copyOf(principal.permissions());
        List<String> beyond = new ArrayList<>();
        for (String code : codes) {
            if (!actorPermissions.contains(code)) {
                beyond.add(code);
            }
        }
        if (!beyond.isEmpty()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "PERMISSION_CEILING_EXCEEDED",
                    "You cannot grant permissions you do not have: " + String.join(", ", beyond));
        }
    }

    private String deriveCode(String name) {
        String code = name == null ? "" : name.trim().toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (code.length() < 2) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Role code is required");
        }
        return code.length() > 50 ? code.substring(0, 50) : code;
    }

    private TenantRoleResponse toResponse(Object[] row) {
        boolean active = Boolean.TRUE.equals(row[3]) && ((Number) row[2]).shortValue() == 1;
        LocalDate createdAt = row[4] instanceof Date date ? date.toLocalDate() : null;
        return new TenantRoleResponse(
                (String) row[0],
                (String) row[1],
                row.length > 7 ? (String) row[7] : "BUILT_IN",
                active ? "ACTIVE" : "INACTIVE",
                "ENTIRE_COMPANY",
                ((Number) row[5]).longValue(),
                ((Number) row[6]).longValue(),
                createdAt);
    }

    private String normalizeRoleCode(String roleCode) {
        if (roleCode == null || roleCode.isBlank()) {
            throw new BusinessException(
                    HttpStatus.NOT_FOUND, "NOT_FOUND", "Role does not exist");
        }
        return roleCode.trim().toUpperCase(Locale.ROOT);
    }
}
