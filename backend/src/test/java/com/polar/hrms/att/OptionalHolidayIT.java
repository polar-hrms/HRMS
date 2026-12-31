package com.polar.hrms.att;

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
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M6-03: optional/restricted holidays with employee selection and limit;
 * an unselected optional day is a working day and a selected one is a holiday
 * for that employee only.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class OptionalHolidayIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void selectsOptionalHolidaysWithLimitAndEmployeeScope() {
        Session admin = registerAndLogin("opt-holiday");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "opt-emp@example.com", "EMPLOYEE", "Opt", "Emp");
        Session otherEmployee = createTenantUserWithRole(
                POSTGRES, admin, "opt-other@example.com", "EMPLOYEE", "Opt", "Other");

        LocalDate date1 = LocalDate.now().minusDays(10);
        LocalDate date2 = date1.plusDays(1);
        LocalDate date3 = date1.plusDays(2);
        String holiday1 = createHoliday(admin, date1, "Optional Day 1", "OPTIONAL");
        createHoliday(admin, date2, "Optional Day 2", "RESTRICTED");
        createHoliday(admin, date3, "Optional Day 3", "OPTIONAL");

        // Unselected optional holiday does not count as a holiday for the employee.
        assertThat(holidayDays(admin, employee, date1)).isZero();

        ResponseEntity<JsonNode> listed = exchange(HttpMethod.GET,
                "/api/v1/attendance/holidays/optional?year=" + date1.getYear(),
                null, employee.token());
        assertThat(listed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listed.getBody().get("limit").asInt()).isEqualTo(2);
        assertThat(listed.getBody().get("used").asInt()).isZero();
        assertThat(listed.getBody().get("holidays").size()).isEqualTo(3);

        // Select two optional holidays (the configured limit).
        ResponseEntity<JsonNode> selected1 = exchange(HttpMethod.POST,
                "/api/v1/attendance/holidays/" + holiday1 + "/select", null, employee.token());
        assertThat(selected1.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(selected1.getBody().get("used").asInt()).isEqualTo(1);
        assertThat(holidayDays(admin, employee, date1)).isEqualTo(1);

        // The selected holiday is only for this employee.
        assertThat(holidayDays(admin, otherEmployee, date1)).isZero();

        // Select a second, then the third exceeds the limit.
        String optional2 = listed.getBody().get("holidays").get(1).get("holidayId").asString();
        String optional3 = listed.getBody().get("holidays").get(2).get("holidayId").asString();
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/attendance/holidays/" + optional2 + "/select", null,
                employee.token()).getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> overLimit = exchange(HttpMethod.POST,
                "/api/v1/attendance/holidays/" + optional3 + "/select", null, employee.token());
        assertThat(overLimit.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(overLimit.getBody().get("code").asString())
                .isEqualTo("OPTIONAL_HOLIDAY_LIMIT_REACHED");

        // Public holidays cannot be selected through the optional endpoint.
        ResponseEntity<JsonNode> publicHoliday = exchange(HttpMethod.POST,
                "/api/v1/attendance/holidays", Map.of(
                        "holidayDate", date1.plusDays(5).toString(),
                        "holidayName", "Public Day"), admin.token());
        String publicId = publicHoliday.getBody().get("holidayId").asString();
        ResponseEntity<JsonNode> selectPublic = exchange(HttpMethod.POST,
                "/api/v1/attendance/holidays/" + publicId + "/select", null, employee.token());
        assertThat(selectPublic.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // Deselecting restores the working-day treatment and frees the slot.
        ResponseEntity<JsonNode> deselected = exchange(HttpMethod.DELETE,
                "/api/v1/attendance/holidays/" + holiday1 + "/select", null, employee.token());
        assertThat(deselected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(deselected.getBody().get("used").asInt()).isEqualTo(1);
        assertThat(holidayDays(admin, employee, date1)).isZero();
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/attendance/holidays/" + optional3 + "/select", null,
                employee.token()).getStatusCode()).isEqualTo(HttpStatus.OK);

        // Another tenant cannot see or select this tenant's optional holiday.
        Session otherTenant = registerAndLogin("opt-other-tenant");
        ResponseEntity<JsonNode> crossSelect = exchange(HttpMethod.POST,
                "/api/v1/attendance/holidays/" + holiday1 + "/select", null,
                otherTenant.token());
        assertThat(crossSelect.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private String createHoliday(
            Session session, LocalDate date, String name, String holidayType) {
        Map<String, Object> body = new HashMap<>();
        body.put("holidayDate", date.toString());
        body.put("holidayName", name);
        body.put("holidayType", holidayType);
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/attendance/holidays", body, session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody().get("holidayType").asString()).isEqualTo(holidayType);
        return created.getBody().get("holidayId").asString();
    }

    private int holidayDays(Session session, Session employee, LocalDate date) {
        String employeeId = findEmployeeId(session, employee.email());
        ResponseEntity<JsonNode> summary = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/summary?employeeId=" + employeeId
                        + "&from=" + date + "&to=" + date,
                null,
                session.token());
        assertThat(summary.getStatusCode()).isEqualTo(HttpStatus.OK);
        return summary.getBody().get("holidayDays").asInt();
    }
}
