package com.polar.hrms.org.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.org.dto.OrganizationProfileResponse;
import com.polar.hrms.org.dto.OrganizationProfileUpdateRequest;
import com.polar.hrms.org.entity.OrganizationProfile;
import com.polar.hrms.org.mapper.OrgMapper;
import com.polar.hrms.org.repository.OrganizationProfileRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.platform.service.PlatformReferenceLookup;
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
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class OrganizationProfileService {

    private final OrganizationProfileRepository profileRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final PlatformReferenceLookup referenceLookup;
    private final JdbcTemplate jdbcTemplate;
    private final FileStorageService fileStorageService;

    public OrganizationProfileService(
            OrganizationProfileRepository profileRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            PlatformReferenceLookup referenceLookup,
            JdbcTemplate jdbcTemplate,
            FileStorageService fileStorageService) {
        this.profileRepository = profileRepository;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.referenceLookup = referenceLookup;
        this.jdbcTemplate = jdbcTemplate;
        this.fileStorageService = fileStorageService;
    }

    public record LogoDownload(String contentType, byte[] bytes) {
    }

    /** GAP-M3-01: upload/replace the tenant logo, rejecting non-images and large files. */
    public OrganizationProfileResponse uploadLogo(
            MultipartFile file, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        if (file == null || file.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_LOGO_TYPE",
                    "Choose a PNG, JPEG or WebP logo image");
        }
        if (file.getSize() > 2L * 1024 * 1024) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "LOGO_TOO_LARGE",
                    "Logo must be 2 MB or smaller");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException exception) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_LOGO_TYPE",
                    "Unable to read the logo file");
        }
        String contentType = detectImageType(bytes);
        if (contentType == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_LOGO_TYPE",
                    "Logo must be a PNG, JPEG or WebP image");
        }
        String storageKey = fileStorageService.store(tenantId, bytes);
        try {
            UUID fileId = UUID.randomUUID();
            String filename = sanitizeFilename(file.getOriginalFilename(), contentType);
            List<String> oldKeys = transactionCallback.executeInTenant(tenantId, () -> {
                OrganizationProfile profile = loadProfile(tenantId);
                List<Map<String, Object>> oldFiles = jdbcTemplate.queryForList("""
                        SELECT file_id, storage_key FROM polar_sys.sys_files
                         WHERE tenant_id = ? AND owner_type = 'ORG_LOGO'
                           AND owner_id = ? AND is_deleted = FALSE
                        """, tenantId, profile.getOrganizationProfileId());
                Timestamp now = Timestamp.from(Instant.now());
                List<String> keys = new ArrayList<>();
                for (Map<String, Object> old : oldFiles) {
                    keys.add(old.get("storage_key").toString());
                    jdbcTemplate.update("""
                            UPDATE polar_sys.sys_files
                               SET is_deleted = TRUE, deleted_by = ?, deleted_at = ?,
                                   updated_by = ?, updated_at = ?, row_version = row_version + 1
                             WHERE file_id = ? AND tenant_id = ?
                            """, actorId, now, actorId, now, old.get("file_id"), tenantId);
                }
                jdbcTemplate.update("""
                        INSERT INTO polar_sys.sys_files
                            (file_id, tenant_id, owner_type, owner_id, original_filename,
                             content_type, size_bytes, sha256, storage_key,
                             created_by, created_at, updated_by, updated_at)
                        VALUES (?, ?, 'ORG_LOGO', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, fileId, tenantId, profile.getOrganizationProfileId(),
                        filename, contentType, bytes.length,
                        FileStorageService.sha256(bytes), storageKey,
                        actorId, now, actorId, now);
                profile.updateLogoUrl("/api/v1/org/profile/logo/" + fileId, actorId);
                profileRepository.saveAndFlush(profile);
                Map<String, Object> metadata = new LinkedHashMap<>();
                metadata.put("fileId", fileId.toString());
                metadata.put("contentType", contentType);
                metadata.put("sizeBytes", bytes.length);
                metadata.put("action", "LOGO_UPLOADED");
                auditService.record("ORG_PROFILE_LOGO_UPDATED", "ORGANIZATION_PROFILE",
                        profile.getOrganizationProfileId(), metadata);
                return keys;
            });
            oldKeys.forEach(fileStorageService::deleteQuietly);
            return transactionCallback.executeInTenant(tenantId,
                    () -> OrgMapper.toResponse(loadProfile(tenantId)));
        } catch (RuntimeException exception) {
            fileStorageService.deleteQuietly(storageKey);
            throw exception;
        }
    }

    public LogoDownload downloadLogo(UUID fileId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            OrganizationProfile profile = loadProfile(tenantId);
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                    SELECT content_type, storage_key FROM polar_sys.sys_files
                     WHERE tenant_id = ? AND owner_type = 'ORG_LOGO'
                       AND owner_id = ? AND file_id = ? AND is_deleted = FALSE
                    """, tenantId, profile.getOrganizationProfileId(), fileId);
            if (rows.isEmpty()) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "LOGO_NOT_FOUND",
                        "Logo was not found");
            }
            Map<String, Object> row = rows.get(0);
            return new LogoDownload(row.get("content_type").toString(),
                    fileStorageService.read(row.get("storage_key").toString()));
        });
    }

    private String detectImageType(byte[] bytes) {
        if (bytes.length >= 8 && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50
                && bytes[2] == 0x4E && bytes[3] == 0x47) {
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
        String fallback = contentType.equals("image/png") ? "logo.png"
                : contentType.equals("image/jpeg") ? "logo.jpg" : "logo.webp";
        if (original == null || original.isBlank()) {
            return fallback;
        }
        String cleaned = original.replaceAll("[^A-Za-z0-9._-]", "_");
        return cleaned.length() > 250 ? cleaned.substring(0, 250) : cleaned;
    }

    public OrganizationProfileResponse get(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(
                tenantId, () -> OrgMapper.toResponse(loadProfile(tenantId)));
    }

    public OrganizationProfileResponse update(
            OrganizationProfileUpdateRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        return transactionCallback.executeInTenant(tenantId, () -> {
            OrganizationProfile profile = loadProfile(tenantId);

            String country = OrgValidation.normalizeCountry(request.country());
            String currency = request.currency() == null || request.currency().isBlank()
                    ? profile.getCurrency()
                    : request.currency().trim().toUpperCase(Locale.ROOT);
            String timezone = request.timezone().trim();
            String dateFormat = request.dateFormat().trim();
            String state = OrgValidation.normalizeOptional(request.state());
            String city = OrgValidation.normalizeOptional(request.city());

            var countryId = referenceLookup.requireCountry(country);
            var stateId = state == null ? null : referenceLookup.requireState(countryId, state);
            var cityId = city == null ? null : referenceLookup.requireCity(
                    stateId == null
                            ? throwCityWithoutState()
                            : stateId,
                    city);
            referenceLookup.requireCurrency(currency);
            referenceLookup.requireTimezone(timezone);
            referenceLookup.requireDateFormat(dateFormat);

            profile.update(
                    OrgValidation.normalizeOptional(request.legalName()),
                    OrgValidation.normalizeOptional(request.logoUrl()),
                    OrgValidation.normalizeOptional(request.website()),
                    normalizeEmail(request.businessEmail()),
                    OrgValidation.normalizeOptional(request.contactNumber()),
                    OrgValidation.normalizeOptional(request.addressLine1()),
                    OrgValidation.normalizeOptional(request.addressLine2()),
                    city,
                    state,
                    OrgValidation.normalizeOptional(request.pinCode()),
                    country,
                    countryId,
                    stateId,
                    cityId,
                    currency,
                    timezone,
                    dateFormat,
                    request.weekStart().shortValue(),
                    request.financialYearStartMonth().shortValue(),
                    request.defaultWorkingDays().shortValue(),
                    OrgValidation.normalizePrefix(request.employeeCodePrefix()),
                    actorId);

            profileRepository.saveAndFlush(profile);
            auditService.record("ORG_SETTINGS_CHANGED", "ORGANIZATION_PROFILE",
                    profile.getOrganizationProfileId(),
                    Map.of("timezone", profile.getTimezone()));
            return OrgMapper.toResponse(profile);
        });
    }

    private OrganizationProfile loadProfile(UUID tenantId) {
        return profileRepository.findActiveByTenantId(tenantId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "NOT_FOUND",
                        "Organization profile was not found"));
    }

    private UUID throwCityWithoutState() {
        throw new BusinessException(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "A state is required when a city is provided");
    }

    private String normalizeEmail(String value) {
        String normalized = OrgValidation.normalizeOptional(value);
        return normalized == null ? null : normalized.toLowerCase(Locale.ROOT);
    }
}
