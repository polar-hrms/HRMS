package com.polar.hrms.emp.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.storage.FileStorageService;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * GAP-M4-03: optional employee profile photograph stored through the shared
 * tenant-scoped file storage adapter. Only PNG, JPEG and WebP images up to
 * 2 MB are accepted; replacing a photo soft-deletes the old file and removes
 * its blob. Photo bytes are served only after the employee read-scope check.
 */
@Service
public class EmployeePhotoService {

    public static final String OWNER_TYPE = "EMPLOYEE_PHOTO";
    private static final long MAX_BYTES = 2L * 1024 * 1024;

    private final EmployeeRepository employeeRepository;
    private final EmployeeAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final FileStorageService fileStorageService;
    private final JdbcTemplate jdbcTemplate;

    public EmployeePhotoService(
            EmployeeRepository employeeRepository,
            EmployeeAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            FileStorageService fileStorageService,
            JdbcTemplate jdbcTemplate) {
        this.employeeRepository = employeeRepository;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.fileStorageService = fileStorageService;
        this.jdbcTemplate = jdbcTemplate;
    }

    public record PhotoResponse(UUID fileId, String profilePhotoUrl, String contentType,
            long sizeBytes) {
    }

    public record Download(String contentType, byte[] bytes) {
    }

    public PhotoResponse upload(
            UUID employeeId, MultipartFile file, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        byte[] bytes = validatedBytes(file);
        String contentType = detectImageType(bytes);
        String storageKey = fileStorageService.store(tenantId, bytes);
        List<String> oldKeys = new ArrayList<>();
        try {
            UUID fileId = transactionCallback.executeInTenant(tenantId, () -> {
                Employee employee = loadEmployee(employeeId);
                List<Map<String, Object>> oldFiles = jdbcTemplate.queryForList("""
                        SELECT file_id, storage_key FROM polar_sys.sys_files
                         WHERE tenant_id = ? AND owner_type = ?
                           AND owner_id = ? AND is_deleted = FALSE
                        """, tenantId, OWNER_TYPE, employeeId);
                Timestamp now = Timestamp.from(Instant.now());
                for (Map<String, Object> old : oldFiles) {
                    oldKeys.add(old.get("storage_key").toString());
                    jdbcTemplate.update("""
                            UPDATE polar_sys.sys_files
                               SET is_deleted = TRUE, deleted_by = ?, deleted_at = ?,
                                   updated_by = ?, updated_at = ?, row_version = row_version + 1
                             WHERE file_id = ? AND tenant_id = ?
                            """, actorId, now, actorId, now, old.get("file_id"), tenantId);
                }
                UUID newFileId = UUID.randomUUID();
                String filename = sanitizeFilename(file.getOriginalFilename(), contentType);
                jdbcTemplate.update("""
                        INSERT INTO polar_sys.sys_files
                            (file_id, tenant_id, owner_type, owner_id, original_filename,
                             content_type, size_bytes, sha256, storage_key,
                             created_by, created_at, updated_by, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, newFileId, tenantId, OWNER_TYPE, employeeId, filename,
                        contentType, bytes.length, FileStorageService.sha256(bytes),
                        storageKey, actorId, now, actorId, now);
                String url = "/api/v1/employees/" + employeeId + "/photo/" + newFileId;
                employee.updateProfilePhotoUrl(url, actorId);
                employeeRepository.saveAndFlush(employee);
                Map<String, Object> metadata = new LinkedHashMap<>();
                metadata.put("employeeId", employeeId.toString());
                metadata.put("fileId", newFileId.toString());
                metadata.put("contentType", contentType);
                metadata.put("sizeBytes", bytes.length);
                auditService.record("EMPLOYEE_PHOTO_UPDATED", "EMPLOYEE", employeeId, metadata);
                return newFileId;
            });
            oldKeys.forEach(fileStorageService::deleteQuietly);
            String url = "/api/v1/employees/" + employeeId + "/photo/" + fileId;
            return new PhotoResponse(fileId, url, contentType, bytes.length);
        } catch (RuntimeException exception) {
            fileStorageService.deleteQuietly(storageKey);
            throw exception;
        }
    }

    public Download download(UUID employeeId, UUID fileId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            accessGuard.requireReadable(employee, principal);
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                    SELECT content_type, storage_key FROM polar_sys.sys_files
                     WHERE tenant_id = ? AND owner_type = ?
                       AND owner_id = ? AND file_id = ? AND is_deleted = FALSE
                    """, tenantId, OWNER_TYPE, employeeId, fileId);
            if (rows.isEmpty()) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "PHOTO_NOT_FOUND",
                        "Photo was not found");
            }
            Map<String, Object> row = rows.get(0);
            return new Download(row.get("content_type").toString(),
                    fileStorageService.read(row.get("storage_key").toString()));
        });
    }

    private byte[] validatedBytes(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_PHOTO_TYPE",
                    "Choose a PNG, JPEG or WebP image");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "PHOTO_TOO_LARGE",
                    "Photo must be 2 MB or smaller");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException exception) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_PHOTO_TYPE",
                    "Unable to read the photo file");
        }
        if (detectImageType(bytes) == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_PHOTO_TYPE",
                    "Photo must be a PNG, JPEG or WebP image");
        }
        return bytes;
    }

    private String detectImageType(byte[] bytes) {
        if (bytes.length >= 8 && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50
                && bytes[2] == 0x4E && bytes[3] == 0x47 && bytes[4] == 0x0D
                && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A) {
            return "image/png";
        }
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F'
                && bytes[3] == 'F' && bytes[8] == 'W' && bytes[9] == 'E'
                && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    private String sanitizeFilename(String original, String contentType) {
        String fallback = contentType.equals("image/png") ? "photo.png"
                : contentType.equals("image/jpeg") ? "photo.jpg" : "photo.webp";
        if (original == null || original.isBlank()) {
            return fallback;
        }
        String cleaned = original.replaceAll("[^A-Za-z0-9._-]", "_");
        return cleaned.length() > 250 ? cleaned.substring(0, 250) : cleaned;
    }

    private Employee loadEmployee(UUID employeeId) {
        return employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> OrgValidation.notFound("Employee"));
    }
}
