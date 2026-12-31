package com.polar.hrms.emp.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.EmployeeDocumentFileResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.entity.EmployeeDocument;
import com.polar.hrms.emp.repository.EmployeeDocumentRepository;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.storage.FileStorageService;
import com.polar.hrms.storage.StorageProperties;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * GAP-M4-02: tenant-scoped employee document file storage.
 *
 * <p>Files are validated (PDF/PNG/JPEG magic bytes and declared type, size
 * limit), stored under a generated tenant-scoped key outside the web root, and
 * only served after the same employee read-scope check as the metadata. Every
 * upload and delete is audited with safe metadata (no file name or content).</p>
 */
@Service
public class EmployeeDocumentFileService {

    public static final String OWNER_TYPE = "EMPLOYEE_DOCUMENT";
    private static final Map<String, String> ALLOWED_TYPES = Map.of(
            "application/pdf", "pdf",
            "image/png", "png",
            "image/jpeg", "jpg");
    private final EmployeeRepository employeeRepository;
    private final EmployeeDocumentRepository documentRepository;
    private final EmployeeAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final FileStorageService fileStorageService;
    private final StorageProperties storageProperties;
    private final JdbcTemplate jdbcTemplate;

    public EmployeeDocumentFileService(
            EmployeeRepository employeeRepository,
            EmployeeDocumentRepository documentRepository,
            EmployeeAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            FileStorageService fileStorageService,
            StorageProperties storageProperties,
            JdbcTemplate jdbcTemplate) {
        this.employeeRepository = employeeRepository;
        this.documentRepository = documentRepository;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.fileStorageService = fileStorageService;
        this.storageProperties = storageProperties;
        this.jdbcTemplate = jdbcTemplate;
    }

    public EmployeeDocumentFileResponse upload(
            UUID employeeId,
            UUID documentId,
            MultipartFile file,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        byte[] bytes = validatedBytes(file);
        String contentType = normalizeContentType(file.getContentType());
        String filename = sanitizeFilename(file.getOriginalFilename(), contentType);
        String sha256 = FileStorageService.sha256(bytes);
        List<String> oldKeys = new ArrayList<>();
        String[] newKeyHolder = new String[1];
        try {
            return transactionCallback.executeInTenant(tenantId, () -> {
                loadEmployee(employeeId);
                loadDocument(employeeId, documentId);
                List<String> existingKeys = jdbcTemplate.queryForList("""
                        SELECT storage_key FROM polar_sys.sys_files
                        WHERE tenant_id = ? AND owner_type = ?
                          AND owner_id = ? AND is_deleted = FALSE
                        """, String.class, tenantId, OWNER_TYPE, documentId);
                oldKeys.addAll(existingKeys);
                jdbcTemplate.update("""
                        UPDATE polar_sys.sys_files
                        SET is_deleted = TRUE, deleted_by = ?, deleted_at = CURRENT_TIMESTAMP,
                            updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                            row_version = row_version + 1
                        WHERE tenant_id = ? AND owner_type = ?
                          AND owner_id = ? AND is_deleted = FALSE
                        """, actorId, actorId, tenantId, OWNER_TYPE, documentId);
                UUID fileId = UUID.randomUUID();
                String storageKey = fileStorageService.store(tenantId, bytes);
                newKeyHolder[0] = storageKey;
                jdbcTemplate.update("""
                        INSERT INTO polar_sys.sys_files
                            (file_id, tenant_id, owner_type, owner_id, original_filename,
                             content_type, size_bytes, sha256, storage_key,
                             created_by, created_at, updated_by, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, ?, CURRENT_TIMESTAMP)
                        """, fileId, tenantId, OWNER_TYPE, documentId, filename,
                        contentType, (long) bytes.length, sha256, storageKey, actorId, actorId);
                Map<String, Object> metadata = new LinkedHashMap<>();
                metadata.put("employeeId", employeeId.toString());
                metadata.put("documentId", documentId.toString());
                metadata.put("fileId", fileId.toString());
                metadata.put("contentType", contentType);
                metadata.put("sizeBytes", bytes.length);
                auditService.record("EMPLOYEE_DOCUMENT_FILE_UPLOADED", "EMPLOYEE_DOCUMENT",
                        documentId, metadata);
                return toResponse(employeeId, documentId, fileId, filename, contentType,
                        bytes.length, sha256, Instant.now());
            });
        } catch (RuntimeException exception) {
            fileStorageService.deleteQuietly(newKeyHolder[0]);
            throw exception;
        } finally {
            if (newKeyHolder[0] != null) {
                oldKeys.forEach(fileStorageService::deleteQuietly);
            }
        }
    }

    public Download download(UUID employeeId, UUID documentId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            accessGuard.requireReadable(employee, principal);
            loadDocument(employeeId, documentId);
            Map<String, Object> row = activeFile(tenantId, documentId);
            byte[] bytes = fileStorageService.read(row.get("storage_key").toString());
            return new Download(
                    row.get("original_filename").toString(),
                    row.get("content_type").toString(),
                    bytes);
        });
    }

    public void delete(UUID employeeId, UUID documentId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String removedKey = transactionCallback.executeInTenant(tenantId, () -> {
            loadEmployee(employeeId);
            loadDocument(employeeId, documentId);
            Map<String, Object> row = activeFile(tenantId, documentId);
            jdbcTemplate.update("""
                    UPDATE polar_sys.sys_files
                    SET is_deleted = TRUE, deleted_by = ?, deleted_at = CURRENT_TIMESTAMP,
                        updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                        row_version = row_version + 1
                    WHERE file_id = ? AND tenant_id = ? AND is_deleted = FALSE
                    """, actorId, actorId, row.get("file_id"), tenantId);
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("employeeId", employeeId.toString());
            metadata.put("documentId", documentId.toString());
            metadata.put("fileId", row.get("file_id").toString());
            metadata.put("contentType", row.get("content_type").toString());
            auditService.record("EMPLOYEE_DOCUMENT_FILE_DELETED", "EMPLOYEE_DOCUMENT",
                    documentId, metadata);
            return row.get("storage_key").toString();
        });
        fileStorageService.deleteQuietly(removedKey);
    }

    /** Active file metadata keyed by document id, for embedding in document list responses. */
    public Map<UUID, EmployeeDocumentFileResponse> activeFilesByDocument(
            UUID tenantId, UUID employeeId, List<UUID> documentIds) {
        Map<UUID, EmployeeDocumentFileResponse> result = new LinkedHashMap<>();
        for (UUID documentId : documentIds) {
            EmployeeDocumentFileResponse file = findForDocument(tenantId, employeeId, documentId);
            if (file != null) {
                result.put(documentId, file);
            }
        }
        return result;
    }

    public EmployeeDocumentFileResponse findForDocument(
            UUID tenantId, UUID employeeId, UUID documentId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT file_id, original_filename, content_type, size_bytes, sha256, created_at
                FROM polar_sys.sys_files
                WHERE tenant_id = ? AND owner_type = ?
                  AND owner_id = ? AND is_deleted = FALSE
                ORDER BY created_at DESC
                LIMIT 1
                """, tenantId, OWNER_TYPE, documentId);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        Object created = row.get("created_at");
        Instant uploadedAt = created instanceof Timestamp timestamp
                ? timestamp.toInstant()
                : created instanceof Instant instant ? instant : null;
        return new EmployeeDocumentFileResponse(
                (UUID) row.get("file_id"),
                row.get("original_filename").toString(),
                row.get("content_type").toString(),
                ((Number) row.get("size_bytes")).longValue(),
                row.get("sha256").toString(),
                uploadedAt,
                downloadUrl(employeeId, documentId));
    }

    private EmployeeDocumentFileResponse toResponse(
            UUID employeeId,
            UUID documentId,
            UUID fileId,
            String filename,
            String contentType,
            long sizeBytes,
            String sha256,
            Instant uploadedAt) {
        return new EmployeeDocumentFileResponse(
                fileId, filename, contentType, sizeBytes, sha256, uploadedAt,
                downloadUrl(employeeId, documentId));
    }

    private String downloadUrl(UUID employeeId, UUID documentId) {
        return "/api/v1/employees/" + employeeId + "/documents/" + documentId + "/file";
    }

    private Map<String, Object> activeFile(UUID tenantId, UUID documentId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT file_id, original_filename, content_type, size_bytes, sha256,
                       storage_key, created_at
                FROM polar_sys.sys_files
                WHERE tenant_id = ? AND owner_type = ?
                  AND owner_id = ? AND is_deleted = FALSE
                ORDER BY created_at DESC
                LIMIT 1
                """, tenantId, OWNER_TYPE, documentId);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND,
                    "DOCUMENT_FILE_NOT_FOUND", "No file is attached to this document");
        }
        return rows.get(0);
    }

    private byte[] validatedBytes(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR", "File is required");
        }
        if (file.getSize() > storageProperties.getMaxBytes()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "FILE_TOO_LARGE", "File exceeds the maximum allowed size");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (java.io.IOException exception) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR", "Unable to read the uploaded file");
        }
        String declared = normalizeContentType(file.getContentType());
        String detected = detectContentType(bytes);
        if (declared == null || !ALLOWED_TYPES.containsKey(declared)
                || !declared.equals(detected)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "FILE_TYPE_NOT_ALLOWED", "Only PDF, PNG or JPEG files are allowed");
        }
        return bytes;
    }

    private String detectContentType(byte[] bytes) {
        if (bytes.length >= 5 && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D'
                && bytes[3] == 'F' && bytes[4] == '-') {
            return "application/pdf";
        }
        if (bytes.length >= 8 && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P'
                && bytes[2] == 'N' && bytes[3] == 'G' && bytes[4] == 0x0D
                && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A) {
            return "image/png";
        }
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        return null;
    }

    private String normalizeContentType(String value) {
        if (value == null) {
            return null;
        }
        return value.trim().toLowerCase(Locale.ROOT).split(";")[0].trim();
    }

    private String sanitizeFilename(String original, String contentType) {
        String name = original == null ? "" : original;
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.replaceAll("[\\p{Cntrl}]", "").trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) {
            name = "document." + ALLOWED_TYPES.getOrDefault(contentType, "bin");
        }
        return name.length() > 255 ? name.substring(0, 255) : name;
    }

    private Employee loadEmployee(UUID employeeId) {
        return employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> OrgValidation.notFound("Employee"));
    }

    private EmployeeDocument loadDocument(UUID employeeId, UUID documentId) {
        EmployeeDocument document = documentRepository.findActiveById(documentId)
                .orElseThrow(() -> OrgValidation.notFound("Employee document"));
        if (!document.getEmployeeId().equals(employeeId)) {
            throw OrgValidation.notFound("Employee document");
        }
        return document;
    }

    public record Download(String filename, String contentType, byte[] bytes) {
    }
}
