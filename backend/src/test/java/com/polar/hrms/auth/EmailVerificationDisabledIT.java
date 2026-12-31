package com.polar.hrms.auth;

import com.polar.hrms.auth.dto.LoginResponse;
import com.polar.hrms.auth.dto.TenantRegistrationRequest;
import com.polar.hrms.auth.dto.TenantRegistrationResponse;
import com.polar.hrms.auth.service.EmailCaptureService;
import com.polar.hrms.support.AbstractPostgresIT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.email.verification-required=false")
@Testcontainers
class EmailVerificationDisabledIT extends AbstractPostgresIT {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    private static final String PASSWORD = "StrongPass#2026";

    @Autowired
    private EmailCaptureService emailCaptureService;

    @Test
    void registrationMarksAdminVerifiedSkipsEmailAndAllowsImmediateLogin() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String slug = "verify-off-" + suffix;
        String email = "admin-" + slug + "@example.com";
        TenantRegistrationRequest request = new TenantRegistrationRequest(
                "Verify Off Org " + slug,
                slug,
                "hello-" + slug + "@example.com",
                "Verify Off Contact",
                "+91 90000 00000",
                "Verify Off Admin",
                email,
                PASSWORD);

        ResponseEntity<TenantRegistrationResponse> registration = restTemplate.exchange(
                "/api/v1/auth/register",
                HttpMethod.POST,
                new HttpEntity<>(request, jsonHeaders()),
                TenantRegistrationResponse.class);
        assertThat(registration.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(registration.getBody()).isNotNull();
        assertThat(registration.getBody().verificationEmailStatus()).isEqualTo("NOT_REQUIRED");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Boolean emailVerified = owner.queryForObject(
                "SELECT email_verified FROM polar_tenant.tenant_users WHERE tenant_id = ?",
                Boolean.class,
                registration.getBody().tenantId());
        assertThat(emailVerified).isTrue();

        Integer verificationRows = owner.queryForObject(
                "SELECT COUNT(*) FROM polar_auth.auth_email_verifications WHERE tenant_id = ?",
                Integer.class,
                registration.getBody().tenantId());
        assertThat(verificationRows).isZero();
        assertThat(emailCaptureService.find(email)).isEmpty();

        ResponseEntity<LoginResponse> login = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", PASSWORD), jsonHeaders()),
                LoginResponse.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody()).isNotNull();
        assertThat(login.getBody().emailVerified()).isTrue();
    }

    private HttpHeaders jsonHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }
}
