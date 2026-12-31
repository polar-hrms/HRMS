package com.polar.hrms.report;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.att.AttendanceITSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M9-02 / M9-01: report CSV/XLSX exports enforce the same filters,
 * permission and object scope as the on-screen report.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ReportExportIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void csvAndXlsxMatchFiltersAndManagerScope() throws Exception {
        Session admin = registerAndLogin("report-export");
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, "manager-" + admin.slug() + "@example.com",
                "MANAGER", "Team", "Manager");
        String managerEmployeeId = findEmployeeId(admin, manager.email());
        String reportId = createEmployeeReportingTo(
                admin, managerEmployeeId,
                "report-" + admin.slug() + "@example.com", "Direct", "Report");
        String unrelatedId = createEmployee(
                admin, "unrelated-" + admin.slug() + "@example.com",
                "Unrelated", "Employee");

        ResponseEntity<byte[]> csv = restTemplate.exchange(
                "/api/v1/reports/HEADCOUNT/export?format=csv",
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(manager.token())),
                byte[].class);
        assertThat(csv.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(csv.getHeaders().getContentType().toString()).contains("text/csv");
        String text = new String(csv.getBody(), StandardCharsets.UTF_8);
        String[] lines = text.split("\n");
        assertThat(lines[0]).startsWith("employeeCode,employeeName");
        assertThat(lines).hasSize(2);
        assertThat(text).contains("Direct Report").doesNotContain("Unrelated Employee");

        ResponseEntity<byte[]> xlsx = restTemplate.exchange(
                "/api/v1/reports/HEADCOUNT/export?format=xlsx",
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(manager.token())),
                byte[].class);
        assertThat(xlsx.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(xlsx.getHeaders().getContentType().toString())
                .contains("spreadsheetml");
        String sheet = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(xlsx.getBody()))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if ("xl/worksheets/sheet1.xml".equals(entry.getName())) {
                    sheet = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        assertThat(sheet).isNotNull();
        assertThat(sheet).contains("Direct Report").doesNotContain("Unrelated Employee");

        ResponseEntity<byte[]> adminCsv = restTemplate.exchange(
                "/api/v1/reports/HEADCOUNT/export?q=unrelated",
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(admin.token())),
                byte[].class);
        String adminText = new String(adminCsv.getBody(), StandardCharsets.UTF_8);
        assertThat(adminText).contains("Unrelated Employee").doesNotContain("Direct Report");
        assertThat(adminCsv.getBody()).isNotEmpty();
        assertThat(reportId).isNotBlank();
        assertThat(unrelatedId).isNotBlank();
    }

    @Test
    void exportDeniedWithoutPermissionAndCrossTenantIsolated() {
        Session first = registerAndLogin("report-export-a");
        Session second = registerAndLogin("report-export-b");
        createEmployee(first, "a-" + first.slug() + "@example.com", "Amy", "First");
        Session employee = createTenantUserWithRole(
                POSTGRES, first, "plain-" + first.slug() + "@example.com",
                "EMPLOYEE", "Plain", "Employee");

        ResponseEntity<byte[]> denied = restTemplate.exchange(
                "/api/v1/reports/HEADCOUNT/export",
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(employee.token())),
                byte[].class);
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<byte[]> secondCsv = restTemplate.exchange(
                "/api/v1/reports/HEADCOUNT/export",
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(second.token())),
                byte[].class);
        assertThat(secondCsv.getStatusCode()).isEqualTo(HttpStatus.OK);
        String text = new String(secondCsv.getBody(), StandardCharsets.UTF_8);
        assertThat(text).doesNotContain("Amy First");
        assertThat(text.toLowerCase()).doesNotContain("report-export-a");

        ResponseEntity<JsonNode> tooWide = exchange(
                HttpMethod.GET,
                "/api/v1/reports/HEADCOUNT/export?from=2020-01-01&to=2024-01-01",
                null, second.token());
        assertThat(tooWide.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
