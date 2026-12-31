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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M4-03: employee profile photo upload with image validation, replacement
 * cleanup, audit and tenant isolation.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class EmployeePhotoIT extends Phase9ITSupport {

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
    void uploadsReplacesValidatesAndIsolatesPhoto() {
        Session admin = registerAndLogin("emp-photo");
        String employeeId = exchange(HttpMethod.GET, "/api/v1/employees/me", null, admin.token())
                .getBody().get("employeeId").asString();
        String photoPath = "/api/v1/employees/" + employeeId + "/photo";

        byte[] png = pngBytes();
        ResponseEntity<JsonNode> uploaded = upload(
                admin.token(), photoPath, "photo.png", "image/png", png);
        assertThat(uploaded.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String photoUrl = uploaded.getBody().get("profilePhotoUrl").asString();
        assertThat(photoUrl).matches(
                "/api/v1/employees/" + employeeId + "/photo/[0-9a-f-]{36}");
        UUID fileId = UUID.fromString(photoUrl.substring(photoUrl.lastIndexOf('/') + 1));

        assertThat(exchange(HttpMethod.GET, "/api/v1/employees/me", null, admin.token())
                .getBody().get("profilePhotoUrl").asString()).isEqualTo(photoUrl);

        ResponseEntity<byte[]> downloaded = restTemplate.exchange(
                photoUrl, HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(admin.token())), byte[].class);
        assertThat(downloaded.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(downloaded.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_PNG);
        assertThat(downloaded.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(downloaded.getBody()).isEqualTo(png);

        // Disguised HTML, SVG and oversize files are rejected.
        byte[] html = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);
        ResponseEntity<JsonNode> fakePng = upload(
                admin.token(), photoPath, "fake.png", "image/png", html);
        assertThat(fakePng.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(fakePng.getBody().get("code").asString()).isEqualTo("INVALID_PHOTO_TYPE");
        ResponseEntity<JsonNode> svg = upload(
                admin.token(), photoPath, "photo.svg", "image/svg+xml",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8));
        assertThat(svg.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(svg.getBody().get("code").asString()).isEqualTo("INVALID_PHOTO_TYPE");
        byte[] oversize = new byte[2 * 1024 * 1024 + 1];
        System.arraycopy(png, 0, oversize, 0, png.length);
        ResponseEntity<JsonNode> tooLarge = upload(
                admin.token(), photoPath, "big.png", "image/png", oversize);
        assertThat(tooLarge.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tooLarge.getBody().get("code").asString()).isEqualTo("PHOTO_TOO_LARGE");

        // Replacing the photo soft-deletes the old file and the old URL stops working.
        ResponseEntity<JsonNode> replaced = upload(
                admin.token(), photoPath, "photo-new.png", "image/png", pngBytes());
        assertThat(replaced.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String newUrl = replaced.getBody().get("profilePhotoUrl").asString();
        assertThat(newUrl).isNotEqualTo(photoUrl);
        assertThat(restTemplate.exchange(photoUrl, HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(admin.token())), String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);

        // Another tenant cannot upload or download this employee's photo.
        Session other = registerAndLogin("emp-photo-other");
        String otherEmployee = exchange(HttpMethod.GET, "/api/v1/employees/me",
                null, other.token()).getBody().get("employeeId").asString();
        ResponseEntity<JsonNode> crossUpload = upload(
                other.token(), photoPath, "cross.png", "image/png", png);
        assertThat(crossUpload.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(restTemplate.exchange(newUrl, HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(other.token())), String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        ResponseEntity<JsonNode> otherUpload = upload(other.token(),
                "/api/v1/employees/" + otherEmployee + "/photo",
                "other.png", "image/png", png);
        assertThat(otherUpload.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID ownerEmployeeId = UUID.fromString(employeeId);
        Integer active = owner.queryForObject(
                "SELECT count(*) FROM polar_sys.sys_files WHERE tenant_id = ? "
                        + "AND owner_type = 'EMPLOYEE_PHOTO' AND owner_id = ? AND is_deleted = FALSE",
                Integer.class, admin.tenantId(), ownerEmployeeId);
        Integer deleted = owner.queryForObject(
                "SELECT count(*) FROM polar_sys.sys_files WHERE tenant_id = ? "
                        + "AND owner_type = 'EMPLOYEE_PHOTO' AND owner_id = ? AND is_deleted = TRUE",
                Integer.class, admin.tenantId(), ownerEmployeeId);
        assertThat(active).isEqualTo(1);
        assertThat(deleted).isEqualTo(1);
        Integer audits = owner.queryForObject(
                "SELECT count(*) FROM polar_audit.audit_events WHERE tenant_id = ? "
                        + "AND action = 'EMPLOYEE_PHOTO_UPDATED'",
                Integer.class, admin.tenantId());
        assertThat(audits).isGreaterThanOrEqualTo(2);
        assertThat(fileId).isNotNull();
    }

    private ResponseEntity<JsonNode> upload(
            String token, String path, String filename, String contentType, byte[] bytes) {
        HttpHeaders headers = bearerHeaders(token);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        });
        return restTemplate.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers), JsonNode.class);
    }

    private HttpHeaders bearerHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    private byte[] pngBytes() {
        return new byte[] {
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
        };
    }
}
