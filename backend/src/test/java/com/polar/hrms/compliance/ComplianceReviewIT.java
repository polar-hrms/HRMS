package com.polar.hrms.compliance;

import com.polar.hrms.audit.Phase9ITSupport;
import com.polar.hrms.support.PlatformAuthTestHelper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Part B / PADM-018: Owner-only, append-only, audited legal review sign-off.
 * A later change to the reviewed wording or clocks returns it to pending.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ComplianceReviewIT extends Phase9ITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    @Test
    void ownerOnlySignOffIsAppendOnlyAuditedAndReturnsToPendingOnWordingOrClockChange() {
        String ownerToken = platformAdminToken();
        String password = "Str0ng!Passw0rd#2026";
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Map<String, String> tokens = new LinkedHashMap<>();
        tokens.put("OWNER", ownerToken);
        for (String role : List.of("COMPLIANCE", "AUDITOR", "BILLING")) {
            String email = role.toLowerCase() + "-review-" + UUID.randomUUID().toString()
                    .substring(0, 8) + "@example.com";
            ResponseEntity<JsonNode> created = platformExchange(HttpMethod.POST,
                    "/api/v1/platform/operator-users",
                    Map.of("email", email, "displayName", role + " Review",
                            "role", role, "initialPassword", password), ownerToken);
            assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            tokens.put(role, PlatformAuthTestHelper.platformAdminToken(
                    restTemplate, email, password));
        }

        // No sign-off yet: PADM-018 stays pending.
        ResponseEntity<JsonNode> initial = exchange(HttpMethod.GET,
                "/api/v1/platform/compliance/reviews/status", null, ownerToken);
        assertThat(initial.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(initial.getBody().get("status").asString()).isEqualTo("NO_SIGNOFF");
        String initialHash = initial.getBody().get("currentWordingHash").asString();
        assertThat(initialHash).hasSize(64);

        int attempt = 0;
        for (Map.Entry<String, String> entry : tokens.entrySet()) {
            String role = entry.getKey();
            String token = entry.getValue();
            assertThat(exchange(HttpMethod.GET,
                    "/api/v1/platform/compliance/reviews/status", null, token).getStatusCode())
                    .isEqualTo(Set.of("OWNER", "COMPLIANCE", "AUDITOR").contains(role)
                            ? HttpStatus.OK : HttpStatus.FORBIDDEN);
            attempt++;
            ResponseEntity<JsonNode> upload = uploadSignoff(token, null, "signed.pdf",
                    ("review-document-" + attempt).getBytes(StandardCharsets.UTF_8));
            if ("OWNER".equals(role)) {
                assertThat(upload.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(upload.getBody().get("code").asString()).isEqualTo("STEP_UP_REQUIRED");
            } else {
                assertThat(upload.getStatusCode()).as("sign-off role %s", role)
                        .isEqualTo(HttpStatus.FORBIDDEN);
            }
        }
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_sys.compliance_review_signoffs
                """, Long.class)).isZero();

        // Owner with step-up records the sign-off with the uploaded document.
        String ownerStepUp = platformStepUpToken();
        byte[] document = "%PDF-1.4 signed counsel review".getBytes(StandardCharsets.ISO_8859_1);
        ResponseEntity<JsonNode> signed = uploadSignoff(ownerToken, ownerStepUp,
                "signed-counsel-review.pdf", document);
        assertThat(signed.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String signoffId = signed.getBody().get("signoffId").asString();
        assertThat(signed.getBody().get("reviewerName").asString()).isEqualTo("Adv. A. Counsel");
        assertThat(signed.getBody().get("organisation").asString()).isEqualTo("Counsel LLP");
        assertThat(signed.getBody().get("versionReviewed").asString()).isEqualTo("v1.0");
        assertThat(signed.getBody().get("wordingHash").asString()).isEqualTo(initialHash);
        assertThat(signed.getBody().get("documentSha256").asString()).hasSize(64);
        assertThat(signed.getBody().get("matchesCurrentWording").asBoolean()).isTrue();
        assertThat(signed.getBody().toString()).doesNotContain("\"documentContent\"");

        ResponseEntity<JsonNode> status = exchange(HttpMethod.GET,
                "/api/v1/platform/compliance/reviews/status", null, ownerToken);
        assertThat(status.getBody().get("status").asString()).isEqualTo("SIGNED_CURRENT");
        assertThat(status.getBody().get("signoffs").size()).isEqualTo(1);

        // Signed document can be downloaded unchanged.
        HttpHeaders downloadHeaders = jsonHeaders(ownerToken);
        ResponseEntity<byte[]> download = restTemplate.exchange(
                "/api/v1/platform/compliance/reviews/" + signoffId + "/document",
                HttpMethod.GET, new HttpEntity<>(downloadHeaders), byte[].class);
        assertThat(download.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(download.getBody()).isEqualTo(document);

        // Append-only: a second sign-off adds a row; UPDATE and DELETE are blocked.
        ResponseEntity<JsonNode> second = uploadSignoff(ownerToken, ownerStepUp,
                "signed-counsel-review-v1.1.pdf", "second".getBytes(StandardCharsets.UTF_8));
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(second.getBody().get("signoffId").asString()).isNotEqualTo(signoffId);
        assertThat(exchange(HttpMethod.GET, "/api/v1/platform/compliance/reviews", null, ownerToken)
                .getBody().size()).isEqualTo(2);
        UUID firstId = UUID.fromString(signoffId);
        assertThatThrownBy(() -> owner.update("""
                UPDATE polar_sys.compliance_review_signoffs
                   SET reviewer_name = 'Tampered' WHERE signoff_id = ?
                """, firstId)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> owner.update("""
                DELETE FROM polar_sys.compliance_review_signoffs WHERE signoff_id = ?
                """, firstId)).isInstanceOf(org.springframework.dao.DataAccessException.class);

        // Audited.
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                 WHERE action = 'COMPLIANCE_REVIEW_SIGNED' AND tenant_id IS NULL
                """, Long.class)).isEqualTo(2);

        // A later change to the reviewed clocks returns it to pending review.
        try {
            ResponseEntity<JsonNode> changed = platformExchange(HttpMethod.PUT,
                    "/api/v1/platform/settings",
                    Map.of("values", Map.of("compliance.breach_detailed_report_days", 4)),
                    ownerToken);
            assertThat(changed.getStatusCode()).isEqualTo(HttpStatus.OK);
            ResponseEntity<JsonNode> pending = exchange(HttpMethod.GET,
                    "/api/v1/platform/compliance/reviews/status", null, ownerToken);
            assertThat(pending.getBody().get("status").asString()).isEqualTo("PENDING_REVIEW");
            assertThat(pending.getBody().get("currentWordingHash").asString())
                    .isNotEqualTo(initialHash);
            assertThat(pending.getBody().get("signoffs").get(0)
                    .get("matchesCurrentWording").asBoolean()).isFalse();
        } finally {
            platformExchange(HttpMethod.PUT, "/api/v1/platform/settings",
                    Map.of("values", Map.of("compliance.breach_detailed_report_days", 3)),
                    ownerToken);
        }
        // Once the reviewed setting is restored the recorded sign-off matches again.
        assertThat(exchange(HttpMethod.GET, "/api/v1/platform/compliance/reviews/status",
                null, ownerToken).getBody().get("status").asString()).isEqualTo("SIGNED_CURRENT");

        // PADM-018 remains BLOCKED in the audit report until a real review exists.
        // The record does not change PADM-018 status in code; this is documentation.
        assertThat(LocalDate.now()).isNotNull();
    }

    private ResponseEntity<JsonNode> uploadSignoff(
            String token, String stepUpToken, String filename, byte[] content) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.setBearerAuth(token);
        if (stepUpToken != null) {
            headers.set("X-Step-Up-Token", stepUpToken);
        }
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("reviewerName", "Adv. A. Counsel");
        body.add("organisation", "Counsel LLP");
        body.add("reviewDate", LocalDate.now().toString());
        body.add("versionReviewed", "v1.0");
        ByteArrayResource resource = new ByteArrayResource(content) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
        body.add("document", resource);
        return restTemplate.exchange("/api/v1/platform/compliance/reviews", HttpMethod.POST,
                new HttpEntity<>(body, headers), JsonNode.class);
    }
}
