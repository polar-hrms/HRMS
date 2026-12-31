package com.polar.hrms.compliance;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.platform.service.PlatformSettingsService;
import com.polar.hrms.privacy.service.BreachRegisterService;
import com.polar.hrms.tenant.PlatformAdminTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Part B / PADM-018: Owner-only legal review sign-off record. The record is
 * append-only (enforced by a database trigger) and every sign-off is audited.
 * The stored wording hash covers the legal notice text and the breach clock
 * settings, so any later change to the reviewed wording or clocks returns the
 * status to "pending review".
 */
@Service
public class ComplianceReviewService {

    private static final long MAX_DOCUMENT_BYTES = 10L * 1024 * 1024;

    private final JdbcTemplate jdbc;
    private final PlatformAdminTransactionCallback platformTx;
    private final PlatformSettingsService settingsService;
    private final AuditService auditService;

    public ComplianceReviewService(
            JdbcTemplate jdbc,
            PlatformAdminTransactionCallback platformTx,
            PlatformSettingsService settingsService,
            AuditService auditService) {
        this.jdbc = jdbc;
        this.platformTx = platformTx;
        this.settingsService = settingsService;
        this.auditService = auditService;
    }

    /** Canonical reviewed version string: legal notice + clock settings. */
    public String currentWordingVersion() {
        Map<String, Object> values = settingsService.getSettings().values();
        return BreachRegisterService.LEGAL_NOTICE
                + "|boardHours=" + values.get("compliance.breach_board_notification_hours")
                + "|detailedDays=" + values.get("compliance.breach_detailed_report_days")
                + "|clockSource=" + values.get("compliance.clock_source");
    }

    public String currentWordingHash() {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(currentWordingVersion().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to hash compliance wording", ex);
        }
    }

    public ComplianceReviewStatus status() {
        return platformTx.execute(() -> {
            String currentHash = currentWordingHash();
            List<SignoffView> rows = listRows();
            SignoffView latest = rows.isEmpty() ? null : rows.get(0);
            boolean current = latest != null && currentHash.equals(latest.wordingHash());
            String state = latest == null ? "NO_SIGNOFF" : current ? "SIGNED_CURRENT" : "PENDING_REVIEW";
            return new ComplianceReviewStatus(state, currentHash, latest, rows);
        });
    }

    public List<SignoffView> history() {
        return platformTx.execute(this::listRows);
    }

    public SignoffView signOff(
            UUID actorId,
            String reviewerName,
            String organisation,
            LocalDate reviewDate,
            String versionReviewed,
            MultipartFile document) {
        if (reviewerName == null || reviewerName.isBlank() || organisation == null
                || organisation.isBlank() || reviewDate == null || versionReviewed == null
                || versionReviewed.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Reviewer name, organisation, review date and version reviewed are required");
        }
        if (document == null || document.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "The signed review document is required");
        }
        if (document.getSize() > MAX_DOCUMENT_BYTES) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "The signed review document must be 10 MB or smaller");
        }
        String filename = document.getOriginalFilename() == null
                || document.getOriginalFilename().isBlank()
                ? "signed-review.pdf" : document.getOriginalFilename().trim();
        if (filename.length() > 255) {
            filename = filename.substring(filename.length() - 255);
        }
        String contentType = document.getContentType() == null
                || document.getContentType().isBlank()
                ? "application/octet-stream" : document.getContentType();
        byte[] bytes;
        try {
            bytes = document.getBytes();
        } catch (Exception ex) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "The signed review document could not be read");
        }
        if (bytes.length == 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "The signed review document is empty");
        }
        String finalFilename = filename;
        String sha = sha256(bytes);
        return platformTx.execute(() -> {
            String wordingHash = currentWordingHash();
            UUID signoffId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO polar_sys.compliance_review_signoffs
                        (signoff_id, reviewer_name, organisation, review_date, version_reviewed,
                         wording_hash, document_filename, document_content_type,
                         document_sha256, document_content, created_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, signoffId, reviewerName.trim(), organisation.trim(), reviewDate,
                    versionReviewed.trim(), wordingHash, finalFilename, contentType, sha,
                    bytes, actorId);
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("signoffId", signoffId.toString());
            meta.put("reviewerName", reviewerName.trim());
            meta.put("organisation", organisation.trim());
            meta.put("reviewDate", reviewDate.toString());
            meta.put("versionReviewed", versionReviewed.trim());
            meta.put("wordingHash", wordingHash);
            meta.put("documentSha256", sha);
            meta.put("documentFilename", finalFilename);
            auditService.recordPlatformEvent(actorId, "COMPLIANCE_REVIEW_SIGNED",
                    "COMPLIANCE_REVIEW", signoffId, meta);
            return getRequired(signoffId, wordingHash);
        });
    }

    public SignedDocument download(UUID signoffId) {
        return platformTx.execute(() -> {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT document_filename, document_content_type, document_content
                    FROM polar_sys.compliance_review_signoffs WHERE signoff_id = ?
                    """, signoffId);
            if (rows.isEmpty()) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "SIGNOFF_NOT_FOUND",
                        "Sign-off record was not found");
            }
            Map<String, Object> row = rows.get(0);
            return new SignedDocument(
                    row.get("document_filename").toString(),
                    row.get("document_content_type").toString(),
                    (byte[]) row.get("document_content"));
        });
    }

    private List<SignoffView> listRows() {
        String currentHash = currentWordingHash();
        return jdbc.query("""
                SELECT signoff_id, reviewer_name, organisation, review_date, version_reviewed,
                       wording_hash, document_filename, document_content_type, document_sha256,
                       created_by, created_at
                FROM polar_sys.compliance_review_signoffs
                ORDER BY created_at DESC, signoff_id DESC
                """, (rs, rowNum) -> new SignoffView(
                rs.getObject("signoff_id", UUID.class),
                rs.getString("reviewer_name"),
                rs.getString("organisation"),
                rs.getDate("review_date").toLocalDate(),
                rs.getString("version_reviewed"),
                rs.getString("wording_hash"),
                rs.getString("document_filename"),
                rs.getString("document_content_type"),
                rs.getString("document_sha256"),
                rs.getObject("created_by", UUID.class),
                rs.getTimestamp("created_at").toInstant(),
                currentHash.equals(rs.getString("wording_hash"))));
    }

    private SignoffView getRequired(UUID signoffId, String currentHash) {
        return jdbc.query("""
                SELECT signoff_id, reviewer_name, organisation, review_date, version_reviewed,
                       wording_hash, document_filename, document_content_type, document_sha256,
                       created_by, created_at
                FROM polar_sys.compliance_review_signoffs WHERE signoff_id = ?
                """, (rs, rowNum) -> new SignoffView(
                rs.getObject("signoff_id", UUID.class),
                rs.getString("reviewer_name"),
                rs.getString("organisation"),
                rs.getDate("review_date").toLocalDate(),
                rs.getString("version_reviewed"),
                rs.getString("wording_hash"),
                rs.getString("document_filename"),
                rs.getString("document_content_type"),
                rs.getString("document_sha256"),
                rs.getObject("created_by", UUID.class),
                rs.getTimestamp("created_at").toInstant(),
                currentHash.equals(rs.getString("wording_hash"))), signoffId).get(0);
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to hash document", ex);
        }
    }

    public record SignoffView(
            UUID signoffId,
            String reviewerName,
            String organisation,
            LocalDate reviewDate,
            String versionReviewed,
            String wordingHash,
            String documentFilename,
            String documentContentType,
            String documentSha256,
            UUID createdBy,
            Instant createdAt,
            boolean matchesCurrentWording) {
    }

    public record ComplianceReviewStatus(
            String status,
            String currentWordingHash,
            SignoffView latestSignoff,
            List<SignoffView> signoffs) {
    }

    public record SignedDocument(String filename, String contentType, byte[] content) {
    }
}
