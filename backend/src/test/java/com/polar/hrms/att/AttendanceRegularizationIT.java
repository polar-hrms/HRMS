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

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AttendanceRegularizationIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void employeeSubmitsAndHrApprovesRegularization() {
        Session admin = registerAndLogin("reg-approve");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "reg-approve-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Reg", "Approve");
        String employeeId = findEmployeeId(admin, employee.email());
        LocalDate date = LocalDate.now().minusDays(1);

        ResponseEntity<JsonNode> created = submit(
                employee, date, date + "T09:05:00", date + "T18:10:00");
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode request = created.getBody();
        assertThat(request.get("status").asString()).isEqualTo("PENDING");
        assertThat(request.get("employeeId").asString()).isEqualTo(employeeId);
        assertThat(request.get("reviewedAt").isNull()).isTrue();
        String requestId = request.get("regularizationRequestId").asString();

        ResponseEntity<JsonNode> mine = exchange(
                HttpMethod.GET, "/api/v1/attendance/regularization/me", null, employee.token());
        assertThat(mine.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(mine.getBody()).hasSize(1);
        assertThat(mine.getBody().get(0).get("status").asString()).isEqualTo("PENDING");

        ResponseEntity<JsonNode> reviewQueue = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/regularization?status=PENDING",
                null,
                admin.token());
        assertThat(reviewQueue.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reviewQueue.getBody().get("totalElements").asInt()).isEqualTo(1);

        ResponseEntity<JsonNode> approved = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + requestId + "/approve",
                Map.of("reviewRemarks", "Approved after verification"),
                admin.token());
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("status").asString()).isEqualTo("APPROVED");
        assertThat(approved.getBody().get("attendanceId").isNull()).isFalse();
        assertThat(approved.getBody().get("reviewedAt").isNull()).isFalse();
        assertThat(approved.getBody().get("reviewRemarks").asString())
                .isEqualTo("Approved after verification");

        ResponseEntity<JsonNode> record = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/" + approved.getBody().get("attendanceId").asString(),
                null,
                admin.token());
        assertThat(record.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(record.getBody().get("status").asString()).isEqualTo("PRESENT");
        assertThat(record.getBody().get("checkInSource").asString()).isEqualTo("SELF_WEB");
        assertThat(record.getBody().get("checkOutSource").asString()).isEqualTo("SELF_WEB");
        assertThat(record.getBody().get("workedMinutes").asInt()).isEqualTo(545);

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/" + approved.getBody().get("attendanceId").asString()
                        + "/history",
                null,
                admin.token());
        assertThat(history.getBody()).hasSize(1);
        assertThat(history.getBody().get(0).get("changeType").asString())
                .isEqualTo("REGULARIZATION_APPROVED");

        ResponseEntity<JsonNode> reviewed = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/regularization/" + requestId,
                null,
                admin.token());
        assertThat(reviewed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reviewed.getBody().get("status").asString()).isEqualTo("APPROVED");

        ResponseEntity<JsonNode> approveAgain = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + requestId + "/approve",
                Map.of(),
                admin.token());
        assertThat(approveAgain.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(approveAgain.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_REGULARIZATION_NOT_PENDING");
    }

    @Test
    void rejectingARegularizationDoesNotCreateAttendance() {
        Session admin = registerAndLogin("reg-reject");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "reg-reject-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Reg", "Reject");
        String employeeId = findEmployeeId(admin, employee.email());
        LocalDate date = LocalDate.now().minusDays(2);

        JsonNode request = submit(employee, date, date + "T10:00:00", null).getBody();
        ResponseEntity<JsonNode> rejected = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/"
                        + request.get("regularizationRequestId").asString() + "/reject",
                Map.of("reviewRemarks", "Insufficient evidence"),
                admin.token());
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rejected.getBody().get("status").asString()).isEqualTo("REJECTED");
        assertThat(rejected.getBody().get("attendanceId").isNull()).isTrue();
        assertThat(rejected.getBody().get("reviewRemarks").asString())
                .isEqualTo("Insufficient evidence");

        ResponseEntity<JsonNode> records = exchange(
                HttpMethod.GET,
                "/api/v1/attendance?employeeId=" + employeeId + "&from=" + date + "&to=" + date,
                null,
                admin.token());
        assertThat(records.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(records.getBody().get("totalElements").asInt()).isZero();
    }

    @Test
    void duplicatePendingRequestForTheSameDateIsRejected() {
        Session admin = registerAndLogin("reg-dup");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "reg-dup-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Reg", "Duplicate");
        LocalDate date = LocalDate.now().minusDays(1);

        assertThat(submit(employee, date, date + "T09:00:00", null).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> duplicate = submit(
                employee, date, date + "T09:30:00", null);
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_REGULARIZATION_PENDING");
    }

    @Test
    void requestValidationCoversWindowTimesAndReason() {
        Session admin = registerAndLogin("reg-validate");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "reg-validate-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Reg", "Validation");
        LocalDate today = LocalDate.now();
        LocalDate yesterday = today.minusDays(1);

        ResponseEntity<JsonNode> future = submit(
                employee, today.plusDays(1), today.plusDays(1) + "T09:00:00", null);
        assertThat(future.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(future.getBody().get("code").asString()).isEqualTo("ATTENDANCE_FUTURE_DATE");

        ResponseEntity<JsonNode> tooOld = submit(
                employee, today.minusDays(31), today.minusDays(31) + "T09:00:00", null);
        assertThat(tooOld.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tooOld.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_REGULARIZATION_WINDOW");

        Map<String, Object> emptyTimes = new HashMap<>();
        emptyTimes.put("attendanceDate", yesterday.toString());
        emptyTimes.put("reason", "Forgot to punch");
        ResponseEntity<JsonNode> none = exchange(
                HttpMethod.POST, "/api/v1/attendance/regularization", emptyTimes, employee.token());
        assertThat(none.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<JsonNode> reversed = submit(
                employee, yesterday, yesterday + "T18:00:00", yesterday + "T09:00:00");
        assertThat(reversed.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        Map<String, Object> shortReason = new HashMap<>();
        shortReason.put("attendanceDate", yesterday.toString());
        shortReason.put("requestedCheckIn", yesterday + "T09:00:00");
        shortReason.put("reason", "oops");
        ResponseEntity<JsonNode> tooShort = exchange(
                HttpMethod.POST, "/api/v1/attendance/regularization", shortReason, employee.token());
        assertThat(tooShort.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void employeeCannotReviewRegularizationRequests() {
        Session admin = registerAndLogin("reg-self-review");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "reg-self-review-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Reg", "NoReview");
        LocalDate date = LocalDate.now().minusDays(1);
        String requestId = submit(
                employee, date, date + "T09:00:00", null)
                .getBody().get("regularizationRequestId").asString();

        ResponseEntity<JsonNode> denied = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + requestId + "/approve",
                Map.of(),
                employee.token());
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> listDenied = exchange(
                HttpMethod.GET, "/api/v1/attendance/regularization", null, employee.token());
        assertThat(listDenied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void managerReviewsTeamRequestButNotUnrelatedRequests() {
        Session admin = registerAndLogin("reg-manager");
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, "reg-manager-" + admin.slug() + "@example.com",
                "MANAGER", "Team", "Manager");
        String managerEmployeeId = findEmployeeId(admin, manager.email());
        Session report = createTenantUserWithRole(
                POSTGRES, admin, "reg-report-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Direct", "Report", managerEmployeeId);
        Session unrelated = createTenantUserWithRole(
                POSTGRES, admin, "reg-unrelated-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Unrelated", "Employee");

        LocalDate date = LocalDate.now().minusDays(1);
        String reportRequestId = submit(
                report, date, date + "T09:00:00", null)
                .getBody().get("regularizationRequestId").asString();
        String unrelatedRequestId = submit(
                unrelated, date, date + "T09:00:00", null)
                .getBody().get("regularizationRequestId").asString();

        ResponseEntity<JsonNode> queue = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/regularization?status=PENDING",
                null,
                manager.token());
        assertThat(queue.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(queue.getBody().get("content")).hasSize(1);
        assertThat(queue.getBody().get("content").get(0)
                .get("regularizationRequestId").asString()).isEqualTo(reportRequestId);

        ResponseEntity<JsonNode> denied = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + unrelatedRequestId + "/approve",
                Map.of(),
                manager.token());
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> approved = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + reportRequestId + "/approve",
                Map.of("reviewRemarks", "Manager approved"),
                manager.token());
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("status").asString()).isEqualTo("APPROVED");
    }

    @Test
    void managerCannotApproveOwnRegularization() {
        Session admin = registerAndLogin("reg-self");
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, "reg-self-" + admin.slug() + "@example.com",
                "MANAGER", "Self", "Manager");
        LocalDate date = LocalDate.now().minusDays(1);
        String requestId = submit(
                manager, date, date + "T09:00:00", null)
                .getBody().get("regularizationRequestId").asString();

        ResponseEntity<JsonNode> denied = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + requestId + "/approve",
                Map.of(),
                manager.token());
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void lockedPeriodBlocksSubmissionAndApproval() {
        Session admin = registerAndLogin("reg-lock");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "reg-lock-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Locked", "Reg");
        LocalDate date = LocalDate.now().minusDays(1);
        String requestId = submit(
                employee, date, date + "T09:00:00", null)
                .getBody().get("regularizationRequestId").asString();

        ResponseEntity<JsonNode> locked = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/period-locks",
                Map.of("year", date.getYear(), "month", date.getMonthValue()),
                admin.token());
        assertThat(locked.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String lockId = locked.getBody().get("periodLockId").asString();

        ResponseEntity<JsonNode> approveDenied = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + requestId + "/approve",
                Map.of(),
                admin.token());
        assertThat(approveDenied.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(approveDenied.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_PERIOD_LOCKED");

        ResponseEntity<JsonNode> submitDenied = submit(
                employee, date, date + "T09:30:00", null);
        assertThat(submitDenied.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(submitDenied.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_PERIOD_LOCKED");

        assertThat(exchange(
                HttpMethod.POST,
                "/api/v1/attendance/period-locks/" + lockId + "/reopen",
                null,
                admin.token()).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> approved = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + requestId + "/approve",
                Map.of(),
                admin.token());
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void cancelPendingRequestSucceeds() {
        Session admin = registerAndLogin("reg-cancel");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "reg-cancel-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Reg", "Cancel");

        ResponseEntity<JsonNode> checkIn = exchange(
                HttpMethod.POST, "/api/v1/attendance/check-in", Map.of(), employee.token());
        assertThat(checkIn.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode record = checkIn.getBody();
        String attendanceId = record.get("attendanceId").asString();
        String originalCheckIn = record.get("checkInAt").asString();
        LocalDate date = LocalDate.parse(record.get("attendanceDate").asString());

        JsonNode created = submit(
                employee, date, date + "T09:00:00", date + "T18:00:00").getBody();
        String requestId = created.get("regularizationRequestId").asString();
        assertThat(created.get("status").asString()).isEqualTo("PENDING");

        ResponseEntity<JsonNode> cancelled = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + requestId + "/cancel",
                null,
                employee.token());
        assertThat(cancelled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cancelled.getBody().get("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.getBody().get("attendanceId").isNull()).isTrue();
        assertThat(cancelled.getBody().get("reviewedAt").isNull()).isTrue();

        ResponseEntity<JsonNode> mine = exchange(
                HttpMethod.GET, "/api/v1/attendance/regularization/me", null, employee.token());
        assertThat(mine.getBody()).hasSize(1);
        assertThat(mine.getBody().get(0).get("status").asString()).isEqualTo("CANCELLED");

        ResponseEntity<JsonNode> unchanged = exchange(
                HttpMethod.GET, "/api/v1/attendance/" + attendanceId, null, employee.token());
        assertThat(unchanged.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(unchanged.getBody().get("status").asString()).isEqualTo("PRESENT");
        assertThat(Instant.parse(unchanged.getBody().get("checkInAt").asString()).toEpochMilli())
                .isEqualTo(Instant.parse(originalCheckIn).toEpochMilli());
        assertThat(unchanged.getBody().get("checkOutAt").isNull()).isTrue();

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/" + attendanceId + "/history",
                null,
                employee.token());
        assertThat(history.getBody()).hasSize(1);
        assertThat(history.getBody().get(0).get("changeType").asString())
                .isEqualTo("CHECK_IN");
    }

    @Test
    void cancelNonPendingRequestReturns409() {
        Session admin = registerAndLogin("reg-cancel-approved");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "reg-cancel-approved-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Reg", "Approved");
        LocalDate date = LocalDate.now().minusDays(1);
        String requestId = submit(
                employee, date, date + "T09:00:00", null)
                .getBody().get("regularizationRequestId").asString();

        ResponseEntity<JsonNode> approved = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + requestId + "/approve",
                Map.of(),
                admin.token());
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> cancelled = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + requestId + "/cancel",
                null,
                employee.token());
        assertThat(cancelled.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(cancelled.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_REGULARIZATION_NOT_PENDING");
    }

    @Test
    void cancelOtherEmployeesRequestReturns403() {
        Session admin = registerAndLogin("reg-cancel-other");
        Session owner = createTenantUserWithRole(
                POSTGRES, admin, "reg-cancel-owner-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Reg", "Owner");
        Session other = createTenantUserWithRole(
                POSTGRES, admin, "reg-cancel-other-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Reg", "Other");
        LocalDate date = LocalDate.now().minusDays(1);
        String requestId = submit(
                owner, date, date + "T09:00:00", null)
                .getBody().get("regularizationRequestId").asString();

        ResponseEntity<JsonNode> denied = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + requestId + "/cancel",
                null,
                other.token());
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(denied.getBody().get("code").asString()).isEqualTo("FORBIDDEN");

        ResponseEntity<JsonNode> stillPending = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/regularization/" + requestId,
                null,
                owner.token());
        assertThat(stillPending.getBody().get("status").asString()).isEqualTo("PENDING");
    }

    @Test
    void regularizationListRejectsInvalidStatus() {
        Session admin = registerAndLogin("reg-status");
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/regularization?status=UNKNOWN",
                null,
                admin.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void conflictingPartialRegularizationIsRejectedWithoutClearingCheckOut() {
        Session admin = registerAndLogin("reg-conflict");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "reg-conflict-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Reg", "Conflict");
        String employeeId = findEmployeeId(admin, employee.email());
        LocalDate date = LocalDate.now().minusDays(1);

        ResponseEntity<JsonNode> seeded = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", employeeId,
                        "attendanceDate", date.toString(),
                        "status", "PRESENT",
                        "checkInAt", date + "T09:00:00",
                        "checkOutAt", date + "T13:00:00"),
                admin.token());
        assertThat(seeded.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> created = submit(
                employee, date, date + "T14:00:00", null);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = created.getBody().get("regularizationRequestId").asString();

        ResponseEntity<JsonNode> approved = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + requestId + "/approve",
                Map.of("reviewRemarks", "Conflicting request"),
                admin.token());
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(approved.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertThat(approved.getBody().get("message").asString())
                .contains("Check-out time must be after check-in time");

        ResponseEntity<JsonNode> record = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/" + seeded.getBody().get("attendanceId").asString(),
                null,
                admin.token());
        assertThat(record.getBody().get("checkOutAt").asString())
                .isEqualTo(seeded.getBody().get("checkOutAt").asString());
    }

    private ResponseEntity<JsonNode> submit(
            Session employee,
            LocalDate date,
            String requestedCheckIn,
            String requestedCheckOut) {
        Map<String, Object> body = new HashMap<>();
        body.put("attendanceDate", date.toString());
        if (requestedCheckIn != null) {
            body.put("requestedCheckIn", requestedCheckIn);
        }
        if (requestedCheckOut != null) {
            body.put("requestedCheckOut", requestedCheckOut);
        }
        body.put("reason", "Biometric device did not capture the punch");
        return exchange(
                HttpMethod.POST, "/api/v1/attendance/regularization", body, employee.token());
    }

}
