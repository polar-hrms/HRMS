package com.polar.hrms.dashboard;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ListSortingIT extends DashboardITSupport {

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
    void employeeListSortsByNameAndCode() {
        Session admin = registerAndLogin("sort-employees");
        createEmployee(admin, "sort-zoe-" + admin.slug() + "@example.com", "Zoe", "Zulu");
        createEmployee(admin, "sort-amy-" + admin.slug() + "@example.com", "Amy", "Alpha");

        JsonNode byName = list(admin, "/api/v1/employees?size=50&sort=name&direction=desc");
        assertThat(byName.get("content").get(0).get("firstName").asString()).isEqualTo("Zoe");

        JsonNode byCode = list(admin, "/api/v1/employees?size=50&sort=code&direction=asc");
        String first = byCode.get("content").get(0).get("employeeCode").asString();
        String last = byCode.get("content").get(byCode.get("content").size() - 1)
                .get("employeeCode").asString();
        assertThat(first.compareTo(last)).isLessThanOrEqualTo(0);
    }

    @Test
    void attendanceListSortsByDate() {
        Session admin = registerAndLogin("sort-attendance");
        String first = createEmployee(
                admin, "sort-att-a-" + admin.slug() + "@example.com", "Ann", "Att");
        String second = createEmployee(
                admin, "sort-att-b-" + admin.slug() + "@example.com", "Bob", "Att");
        LocalDate firstDate = LocalDate.now().minusDays(2);
        LocalDate secondDate = LocalDate.now().minusDays(1);
        insertAttendanceStamp(POSTGRES, admin.tenantId(), first, firstDate);
        insertAttendanceStamp(POSTGRES, admin.tenantId(), second, secondDate);

        JsonNode page = list(admin, "/api/v1/attendance?size=50&sort=date&direction=asc&from="
                + firstDate + "&to=" + secondDate);
        JsonNode content = page.get("content");
        assertThat(content.size()).isGreaterThanOrEqualTo(2);
        String earlier = content.get(0).get("attendanceDate").asString();
        String later = content.get(content.size() - 1).get("attendanceDate").asString();
        assertThat(earlier.compareTo(later)).isLessThanOrEqualTo(0);
    }

    @Test
    void unknownSortFieldIsAClientError() {
        Session admin = registerAndLogin("sort-reject");

        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET,
                "/api/v1/employees?sort=password&direction=asc",
                null,
                admin.token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");
    }

    private JsonNode list(Session session, String path) {
        ResponseEntity<JsonNode> response = exchange(HttpMethod.GET, path, null, session.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }
}
