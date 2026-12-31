package com.polar.hrms.emp;

import com.polar.hrms.lev.LeaveITSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M4-06: letter templates, merge fields, PDF storage, e-sign transitions
 * and tenant isolation.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class LetterTemplateIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void generatesStoresAndAcknowledgesLetterAndDeniesOtherTenants() {
        JdbcTemplate jdbcTemplate = ownerJdbcTemplate(POSTGRES);
        Session admin = registerAndLogin("letters");
        ResponseEntity<JsonNode> unknownField = exchange(HttpMethod.POST,
                "/api/v1/org/letter-templates",
                Map.of("name", "Bad Template", "letterType", "OFFER",
                        "subject", "Bad", "bodyTemplate", "Hello {{secret}}"),
                admin.token());
        assertThat(unknownField.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(unknownField.getBody().get("code").asString())
                .isEqualTo("LETTER_MERGE_FIELD_UNKNOWN");

        ResponseEntity<JsonNode> template = exchange(HttpMethod.POST,
                "/api/v1/org/letter-templates",
                Map.of("name", "Offer Letter", "letterType", "OFFER",
                        "subject", "Offer for {{employeeName}}",
                        "bodyTemplate",
                        "Hello {{employeeName}} ({{employeeCode}}), welcome to {{companyName}}. Date: {{issueDate}}."),
                admin.token());
        assertThat(template.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String templateId = template.getBody().get("templateId").asString();

        String email = "letter-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, email, "EMPLOYEE", "Lena", "Letter");
        String employeeId = findEmployeeId(admin, email);

        // Regular employee cannot manage templates.
        assertThat(exchange(HttpMethod.POST, "/api/v1/org/letter-templates",
                Map.of("name", "Nope", "letterType", "GENERAL", "subject", "No",
                        "bodyTemplate", "No"), employee.token()).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> generated = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/letters",
                Map.of("templateId", templateId), admin.token());
        assertThat(generated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode letter = generated.getBody();
        String letterId = letter.get("letterId").asString();
        assertThat(letter.get("status").asString()).isEqualTo("GENERATED");
        assertThat(letter.get("renderedBody").asString()).contains("Lena Letter");
        assertThat(letter.get("employeeDocumentId").asString()).isNotBlank();

        // Generated PDF is stored and downloadable and appears in documents.
        ResponseEntity<byte[]> pdf = restTemplate.exchange(
                "/api/v1/employees/" + employeeId + "/letters/" + letterId + "/file",
                HttpMethod.GET,
                new HttpEntity<>(headers(admin.token())),
                byte[].class);
        assertThat(pdf.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(pdf.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PDF);
        assertThat(new String(pdf.getBody(), 0, 5, StandardCharsets.US_ASCII))
                .isEqualTo("%PDF-");
        ResponseEntity<JsonNode> documents = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/documents", null, admin.token());
        assertThat(documents.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(documents.getBody().toString()).contains(letterId);

        // Status transitions: generated -> sent -> acknowledged (self only).
        ResponseEntity<JsonNode> earlyAck = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/letters/" + letterId + "/acknowledge",
                null, employee.token());
        assertThat(earlyAck.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(earlyAck.getBody().get("code").asString()).isEqualTo("LETTER_INVALID_STATE");
        ResponseEntity<JsonNode> sent = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/letters/" + letterId + "/send",
                null, admin.token());
        assertThat(sent.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(sent.getBody().get("status").asString()).isEqualTo("SENT");
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/letters/" + letterId + "/acknowledge",
                null, admin.token()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        ResponseEntity<JsonNode> acknowledged = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/letters/" + letterId + "/acknowledge",
                null, employee.token());
        assertThat(acknowledged.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(acknowledged.getBody().get("status").asString()).isEqualTo("ACKNOWLEDGED");

        Boolean auditRows = jdbcTemplate.queryForObject("""
                SELECT count(*) >= 3 FROM polar_audit.audit_events
                WHERE tenant_id = ? AND entity_id = ?
                  AND action IN ('LETTER_GENERATED','LETTER_SENT','LETTER_ACKNOWLEDGED')
                """, Boolean.class, admin.tenantId(), UUID.fromString(letterId));
        assertThat(auditRows).isTrue();
        Boolean notified = jdbcTemplate.queryForObject("""
                SELECT count(*) > 0 FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = 'LETTER_SENT' AND entity_id = ?
                """, Boolean.class, admin.tenantId(), UUID.fromString(letterId));
        assertThat(notified).isTrue();

        // Another tenant cannot read templates, generate, download or list letters.
        Session other = registerAndLogin("letters-other");
        assertThat(exchange(HttpMethod.GET, "/api/v1/org/letter-templates",
                null, other.token()).getBody().size()).isZero();
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/letters",
                Map.of("templateId", templateId), other.token()).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/letters/" + letterId + "/file",
                null, other.token()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/letters", null, other.token())
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private HttpHeaders headers(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
