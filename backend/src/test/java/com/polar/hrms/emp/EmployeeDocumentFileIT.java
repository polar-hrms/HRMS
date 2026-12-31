package com.polar.hrms.emp;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.audit.Phase9ITSupport;
import org.junit.jupiter.api.Test;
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

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M4-02: tenant-scoped employee document files with type, size and access
 * checks, expiry notifications, export coverage and erasure coverage.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class EmployeeDocumentFileIT extends Phase9ITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    @Test
    void uploadDownloadAccessChecksAndDeleteAudit() {
        Session admin = registerAndLogin("docfile");
        String employeeId = exchange(HttpMethod.GET, "/api/v1/employees/me", null, admin.token())
                .getBody().get("employeeId").asString();
        String documentId = createDocument(admin, employeeId, "Employment Contract");
        String filePath = "/api/v1/employees/" + employeeId + "/documents/" + documentId + "/file";

        byte[] pdf = "%PDF-1.4 sample contract bytes".getBytes(StandardCharsets.UTF_8);
        ResponseEntity<JsonNode> uploaded = upload(
                admin.token(), filePath, "contract.pdf", "application/pdf", pdf);
        assertThat(uploaded.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode file = uploaded.getBody();
        assertThat(file.get("fileName").asString()).isEqualTo("contract.pdf");
        assertThat(file.get("contentType").asString()).isEqualTo("application/pdf");
        assertThat(file.get("sizeBytes").asLong()).isEqualTo(pdf.length);
        assertThat(file.get("downloadUrl").asString()).isEqualTo(filePath);

        ResponseEntity<JsonNode> documents = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/documents",
                null,
                admin.token());
        assertThat(documents.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(documents.getBody().get(0).get("file").get("fileName").asString())
                .isEqualTo("contract.pdf");

        ResponseEntity<byte[]> downloaded = restTemplate.exchange(
                filePath,
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(admin.token())),
                byte[].class);
        assertThat(downloaded.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(downloaded.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PDF);
        assertThat(downloaded.getBody()).isEqualTo(pdf);

        // Executable content type and disguised HTML are rejected.
        byte[] html = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);
        ResponseEntity<JsonNode> badType = upload(
                admin.token(), filePath, "evil.exe", "application/x-msdownload", html);
        assertThat(badType.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(badType.getBody().get("code").asString()).isEqualTo("FILE_TYPE_NOT_ALLOWED");
        ResponseEntity<JsonNode> disguised = upload(
                admin.token(), filePath, "fake.pdf", "application/pdf", html);
        assertThat(disguised.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(disguised.getBody().get("code").asString()).isEqualTo("FILE_TYPE_NOT_ALLOWED");

        byte[] oversize = new byte[5 * 1024 * 1024 + 1];
        System.arraycopy("%PDF-".getBytes(StandardCharsets.US_ASCII), 0, oversize, 0, 5);
        ResponseEntity<JsonNode> tooLarge = upload(
                admin.token(), filePath, "big.pdf", "application/pdf", oversize);
        assertThat(tooLarge.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tooLarge.getBody().get("code").asString()).isEqualTo("FILE_TOO_LARGE");

        // Another tenant cannot see or touch the employee document file.
        Session other = registerAndLogin("docfile-other");
        ResponseEntity<JsonNode> crossUpload = upload(
                other.token(), filePath, "cross.pdf", "application/pdf", pdf);
        assertThat(crossUpload.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        ResponseEntity<byte[]> crossDownload = restTemplate.exchange(
                filePath,
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(other.token())),
                byte[].class);
        assertThat(crossDownload.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<JsonNode> deleted = exchange(
                HttpMethod.DELETE, filePath, null, admin.token());
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        ResponseEntity<JsonNode> missing = exchange(HttpMethod.GET, filePath, null, admin.token());
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missing.getBody().get("code").asString()).isEqualTo("DOCUMENT_FILE_NOT_FOUND");

        JsonNode page = auditEvents(admin,
                "entityType=EMPLOYEE_DOCUMENT&entityId=" + documentId + "&size=20");
        assertThat(actions(page)).contains(
                "EMPLOYEE_DOCUMENT_FILE_UPLOADED",
                "EMPLOYEE_DOCUMENT_FILE_DELETED");
        assertThat(page.toString()).doesNotContain("contract.pdf");
    }

    @Test
    void expiryJobCreatesAlertsOnceAndExportIncludesFileMetadata() {
        Session admin = registerAndLogin("docfile-expiry");
        String employeeId = exchange(HttpMethod.GET, "/api/v1/employees/me", null, admin.token())
                .getBody().get("employeeId").asString();

        String expiringId = createDocumentWithExpiry(
                admin, employeeId, "Licence", LocalDate.now().plusDays(10));
        String filePath = "/api/v1/employees/" + employeeId + "/documents/" + expiringId + "/file";
        byte[] pdf = "%PDF-1.4 licence".getBytes(StandardCharsets.UTF_8);
        assertThat(upload(admin.token(), filePath, "licence.pdf", "application/pdf", pdf)
                .getStatusCode()).isEqualTo(HttpStatus.CREATED);

        JsonNode firstRun = triggerJob(admin, "DOCUMENT_EXPIRY_ALERTS");
        assertThat(firstRun.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(firstRun.get("processedCount").asInt()).isGreaterThanOrEqualTo(1);
        JsonNode secondRun = triggerJob(admin, "DOCUMENT_EXPIRY_ALERTS");
        assertThat(secondRun.get("processedCount").asInt()).isZero();

        String expiredId = createDocumentWithExpiry(
                admin, employeeId, "Visa", LocalDate.now().minusDays(1));
        JsonNode expiredRun = triggerJob(admin, "DOCUMENT_EXPIRY_ALERTS");
        assertThat(expiredRun.get("processedCount").asInt()).isGreaterThanOrEqualTo(1);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Integer expiringAlerts = owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = 'DOCUMENT_EXPIRING' AND entity_id = ?::uuid
                """, Integer.class, admin.tenantId(), expiringId);
        Integer expiredAlerts = owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = 'DOCUMENT_EXPIRED' AND entity_id = ?::uuid
                """, Integer.class, admin.tenantId(), expiredId);
        assertThat(expiringAlerts).isEqualTo(1);
        assertThat(expiredAlerts).isEqualTo(1);

        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/data-export?format=JSON",
                null,
                admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String exportId = created.getBody().get("requestId").asString();
        ResponseEntity<JsonNode> downloaded = restTemplate.exchange(
                "/api/v1/employees/" + employeeId + "/data-export/" + exportId + "/download",
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(admin.token())),
                JsonNode.class);
        assertThat(downloaded.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode documents = downloaded.getBody().get("sections").get("documents");
        boolean foundFile = false;
        for (JsonNode document : documents) {
            if (expiringId.equals(document.get("documentId").asString())) {
                foundFile = "licence.pdf".equals(document.path("fileName").asString())
                        && document.path("fileId").isString();
            }
        }
        assertThat(foundFile).isTrue();
        assertThat(downloaded.getBody().get("metadata").get("sources").toString())
                .contains("documentFiles");
    }

    private String createDocument(Session session, String employeeId, String name) {
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/documents",
                Map.of(
                        "documentType", "CONTRACT",
                        "documentName", name,
                        "documentUrl", "https://files.example.com/contract.pdf"),
                session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("employeeDocumentId").asString();
    }

    private String createDocumentWithExpiry(
            Session session, String employeeId, String name, LocalDate expiryDate) {
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/documents",
                Map.of(
                        "documentType", "LICENCE",
                        "documentName", name,
                        "documentUrl", "https://files.example.com/licence.pdf",
                        "issuedDate", LocalDate.now().minusYears(1).toString(),
                        "expiryDate", expiryDate.toString()),
                session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("employeeDocumentId").asString();
    }

    private ResponseEntity<JsonNode> upload(
            String token, String path, String filename, String contentType, byte[] bytes) {
        ByteArrayResource resource = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
        HttpHeaders partHeaders = new HttpHeaders();
        partHeaders.setContentType(MediaType.parseMediaType(contentType));
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new HttpEntity<>(resource, partHeaders));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.setBearerAuth(token);
        return restTemplate.exchange(
                path,
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                JsonNode.class);
    }

    private HttpHeaders bearerHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
