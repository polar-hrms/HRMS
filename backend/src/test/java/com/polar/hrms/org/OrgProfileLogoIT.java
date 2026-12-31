package com.polar.hrms.org;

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
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M3-01: organization logo upload, validation, replacement and tenant isolation.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class OrgProfileLogoIT extends Phase9ITSupport {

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
    void uploadsReplacesValidatesAndIsolatesLogo() {
        Session admin = registerAndLogin("org-logo");
        JsonNode profile = exchange(HttpMethod.GET, "/api/v1/org/profile", null, admin.token()).getBody();
        assertThat(profile.get("logoUrl").isNull()).isTrue();
        UUID profileId = UUID.fromString(profile.get("organizationProfileId").asString());

        byte[] png = pngBytes();
        ResponseEntity<JsonNode> uploaded = upload(
                admin.token(), "logo.png", "image/png", png);
        assertThat(uploaded.getStatusCode()).isEqualTo(HttpStatus.OK);
        String logoUrl = uploaded.getBody().get("logoUrl").asString();
        assertThat(logoUrl).matches("/api/v1/org/profile/logo/[0-9a-f-]{36}");
        UUID fileId = UUID.fromString(logoUrl.substring(logoUrl.lastIndexOf('/') + 1));

        ResponseEntity<byte[]> downloaded = restTemplate.exchange(
                logoUrl, HttpMethod.GET,
                new HttpEntity<>(headers(admin.token())), byte[].class);
        assertThat(downloaded.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(downloaded.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_PNG);
        assertThat(downloaded.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(downloaded.getBody()).isEqualTo(png);

        // Non-image content, SVG and oversize files are rejected.
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>"
                .getBytes(StandardCharsets.UTF_8);
        ResponseEntity<JsonNode> svgResponse = upload(
                admin.token(), "logo.svg", "image/svg+xml", svg);
        assertThat(svgResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(svgResponse.getBody().get("code").asString()).isEqualTo("INVALID_LOGO_TYPE");

        byte[] html = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);
        ResponseEntity<JsonNode> fakePng = upload(
                admin.token(), "fake.png", "image/png", html);
        assertThat(fakePng.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(fakePng.getBody().get("code").asString()).isEqualTo("INVALID_LOGO_TYPE");

        byte[] oversize = new byte[2 * 1024 * 1024 + 1];
        System.arraycopy(png, 0, oversize, 0, png.length);
        ResponseEntity<JsonNode> tooLarge = upload(
                admin.token(), "big.png", "image/png", oversize);
        assertThat(tooLarge.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tooLarge.getBody().get("code").asString()).isEqualTo("LOGO_TOO_LARGE");

        // Another tenant cannot download or change this logo.
        Session other = registerAndLogin("org-logo-other");
        assertThat(restTemplate.exchange(logoUrl, HttpMethod.GET,
                new HttpEntity<>(headers(other.token())), String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        ResponseEntity<JsonNode> otherLogo = upload(
                other.token(), "other-logo.png", "image/png", png);
        assertThat(otherLogo.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(otherLogo.getBody().get("logoUrl").asString()).isNotEqualTo(logoUrl);

        // Replacing the logo soft-deletes the old stored file.
        byte[] second = pngBytes();
        ResponseEntity<JsonNode> replaced = upload(
                admin.token(), "logo-new.png", "image/png", second);
        assertThat(replaced.getStatusCode()).isEqualTo(HttpStatus.OK);
        String newLogoUrl = replaced.getBody().get("logoUrl").asString();
        assertThat(newLogoUrl).isNotEqualTo(logoUrl);
        assertThat(restTemplate.exchange(logoUrl, HttpMethod.GET,
                new HttpEntity<>(headers(admin.token())), String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(restTemplate.exchange(newLogoUrl, HttpMethod.GET,
                new HttpEntity<>(headers(admin.token())), byte[].class).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Integer active = owner.queryForObject(
                "SELECT count(*) FROM polar_sys.sys_files WHERE tenant_id = ? "
                        + "AND owner_type = 'ORG_LOGO' AND owner_id = ? AND is_deleted = FALSE",
                Integer.class, admin.tenantId(), profileId);
        Integer deleted = owner.queryForObject(
                "SELECT count(*) FROM polar_sys.sys_files WHERE tenant_id = ? "
                        + "AND owner_type = 'ORG_LOGO' AND owner_id = ? AND is_deleted = TRUE",
                Integer.class, admin.tenantId(), profileId);
        assertThat(active).isEqualTo(1);
        assertThat(deleted).isEqualTo(1);
        Integer auditCount = owner.queryForObject(
                "SELECT count(*) FROM polar_audit.audit_events WHERE tenant_id = ? "
                        + "AND action = 'ORG_PROFILE_LOGO_UPDATED'",
                Integer.class, admin.tenantId());
        assertThat(auditCount).isGreaterThanOrEqualTo(2);
        assertThat(owner.queryForList(
                "SELECT storage_key FROM polar_sys.sys_files WHERE file_id = ? AND is_deleted = TRUE",
                String.class, fileId)).hasSize(1);
    }

    private ResponseEntity<JsonNode> upload(
            String token, String filename, String contentType, byte[] bytes) {
        HttpHeaders headers = headers(token);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        });
        return restTemplate.exchange("/api/v1/org/profile/logo", HttpMethod.POST,
                new HttpEntity<>(body, headers), JsonNode.class);
    }

    private HttpHeaders headers(String token) {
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
