package com.polar.hrms.emp;

import com.polar.hrms.audit.Phase9ITSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M4-01: bulk employee import validates rows, reports per-row errors,
 * supports validate-only and commit modes, enforces tenant scope and requires
 * EMPLOYEE_WRITE.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class EmployeeBulkImportIT extends Phase9ITSupport {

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

    private static final String HEADER =
            "employeeCode,firstName,lastName,officialEmail,contactNumber,dateOfJoining,departmentId";

    @Test
    void validateOnlyWritesNothingAndCommitCreatesRowsWithAuditAndNotification() throws Exception {
        Session admin = registerAndLogin("import-valid");
        String departmentId = createDepartment(admin, "ENG", "Engineering");
        String joining = LocalDate.now().minusDays(5).toString();

        ResponseEntity<byte[]> template = template(admin, "csv");
        assertThat(template.getStatusCode()).isEqualTo(HttpStatus.OK);
        String templateText = new String(template.getBody(), StandardCharsets.UTF_8);
        assertThat(templateText).contains("employeeCode,firstName");
        assertThat(templateText).contains("lastName");
        assertThat(templateText).contains("officialEmail");
        assertThat(templateText).contains("departmentId");

        String csv = HEADER + "\n"
                + ",Asha,Rao,import-asha@example.com,+91 90000 00001,"
                + joining + "," + departmentId + "\n"
                + ",Vikram,Shah,import-vikram@example.com,+91 90000 00002,"
                + joining + "," + departmentId + "\n";

        ResponseEntity<JsonNode> validate = upload(admin, "employees.csv", csv, "VALIDATE_ONLY");
        assertThat(validate.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode validateJob = validate.getBody();
        assertThat(validateJob.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(validateJob.get("mode").asString()).isEqualTo("VALIDATE_ONLY");
        assertThat(validateJob.get("totalRows").asInt()).isEqualTo(2);
        assertThat(validateJob.get("validRows").asInt()).isEqualTo(2);
        assertThat(validateJob.get("importedRows").asInt()).isZero();
        assertThat(validateJob.get("errors").size()).isZero();

        ResponseEntity<JsonNode> noneYet = exchange(
                HttpMethod.GET, "/api/v1/employees?q=import-asha@example.com&size=10",
                null, admin.token());
        assertThat(noneYet.getBody().get("totalElements").asInt()).isZero();

        ResponseEntity<JsonNode> committed = upload(admin, "employees.csv", csv, "COMMIT");
        assertThat(committed.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode job = committed.getBody();
        assertThat(job.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(job.get("importedRows").asInt()).isEqualTo(2);
        assertThat(job.get("validRows").asInt()).isEqualTo(2);
        assertThat(job.get("invalidRows").asInt()).isZero();

        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.GET, "/api/v1/employees?q=import-asha@example.com&size=10",
                null, admin.token());
        assertThat(created.getBody().get("totalElements").asInt()).isEqualTo(1);
        assertThat(created.getBody().get("content").get(0).get("departmentId").asString())
                .isEqualTo(departmentId);

        String jobId = job.get("importJobId").asString();
        ResponseEntity<JsonNode> fetched = exchange(
                HttpMethod.GET, "/api/v1/employees/import/" + jobId,
                null, admin.token());
        assertThat(fetched.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(fetched.getBody().get("importedRows").asInt()).isEqualTo(2);

        JsonNode audits = auditEvents(admin,
                "entityType=EMPLOYEE_IMPORT&entityId=" + jobId + "&size=20");
        assertThat(actions(audits)).containsExactlyInAnyOrder(
                "EMPLOYEE_IMPORT_STARTED", "EMPLOYEE_IMPORT_COMPLETED");
        JsonNode completed = findEvent(audits, "EMPLOYEE_IMPORT_COMPLETED", jobId);
        assertThat(completed.get("safeMetadata").get("importedRows").asInt()).isEqualTo(2);
        assertThat(completed.get("safeMetadata").get("invalidRows").asInt()).isZero();

        ResponseEntity<JsonNode> notifications = exchange(
                HttpMethod.GET, "/api/v1/notifications?size=50", null, admin.token());
        assertThat(notifications.getStatusCode()).isEqualTo(HttpStatus.OK);
        boolean hasImportNotice = false;
        for (JsonNode notification : notifications.getBody().get("content")) {
            if ("EMPLOYEE_IMPORT_COMPLETED".equals(notification.get("templateCode").asString())) {
                hasImportNotice = true;
            }
        }
        assertThat(hasImportNotice).isTrue();
    }

    @Test
    void invalidRowsAreReportedPerRowAndNeverPartiallyWritten() throws Exception {
        Session admin = registerAndLogin("import-errors");
        Session other = registerAndLogin("import-other");
        String departmentId = createDepartment(admin, "OPS", "Operations");
        String otherDepartmentId = createDepartment(other, "OTH", "Other Tenant");
        String joining = LocalDate.now().minusDays(5).toString();

        String csv = String.join("\n",
                HEADER,
                ",Good,Row,import-good@example.com,+91 90000 00011," + joining + "," + departmentId,
                ",Duplicate,Row,import-good@example.com,+91 90000 00012," + joining + "," + departmentId,
                ",Existing,Admin," + admin.email() + ",+91 90000 00013," + joining + "," + departmentId,
                ",Bad,Mobile,import-mobile@example.com,12345," + joining + "," + departmentId,
                ",Bad,Date,import-date@example.com,+91 90000 00014,not-a-date," + departmentId,
                ",Unknown,Department,import-dept@example.com,+91 90000 00015," + joining + ","
                        + UUID.randomUUID(),
                ",Cross,Tenant,import-cross@example.com,+91 90000 00016," + joining + ","
                        + otherDepartmentId) + "\n";

        ResponseEntity<JsonNode> response = upload(admin, "employees.csv", csv, "COMMIT");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode job = response.getBody();
        assertThat(job.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(job.get("totalRows").asInt()).isEqualTo(7);
        assertThat(job.get("validRows").asInt()).isEqualTo(1);
        assertThat(job.get("invalidRows").asInt()).isEqualTo(6);
        assertThat(job.get("importedRows").asInt()).isEqualTo(1);

        List<Integer> errorRows = new ArrayList<>();
        List<String> columns = new ArrayList<>();
        for (JsonNode error : job.get("errors")) {
            errorRows.add(error.get("rowNumber").asInt());
            columns.add(error.get("column").asString());
        }
        assertThat(errorRows).contains(3, 4, 5, 6, 7, 8);
        assertThat(columns).contains("officialEmail", "contactNumber", "dateOfJoining",
                "departmentId");

        ResponseEntity<JsonNode> good = exchange(
                HttpMethod.GET, "/api/v1/employees?q=import-good@example.com&size=10",
                null, admin.token());
        assertThat(good.getBody().get("totalElements").asInt()).isEqualTo(1);
        for (String email : List.of(
                "import-mobile@example.com", "import-date@example.com",
                "import-dept@example.com", "import-cross@example.com")) {
            ResponseEntity<JsonNode> none = exchange(
                    HttpMethod.GET, "/api/v1/employees?q=" + email + "&size=10",
                    null, admin.token());
            assertThat(none.getBody().get("totalElements").asInt()).isZero();
        }

        String jobId = job.get("importJobId").asString();
        ResponseEntity<byte[]> report = restTemplate.exchange(
                "/api/v1/employees/import/" + jobId + "/errors",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(admin.token())),
                byte[].class);
        assertThat(report.getStatusCode()).isEqualTo(HttpStatus.OK);
        String reportText = new String(report.getBody(), StandardCharsets.UTF_8);
        assertThat(reportText).contains("rowNumber,column,message");
        assertThat(reportText).contains("dateOfJoining");
        assertThat(reportText).contains("departmentId");
    }

    @Test
    void commitImportRejectsWholeFileWhenPlanLimitWouldBeExceeded() throws Exception {
        Session admin = registerAndLogin("import-limit");
        String departmentId = createDepartment(admin, "LIM", "Limit");
        String joining = LocalDate.now().minusDays(5).toString();
        StringBuilder csv = new StringBuilder(HEADER).append('\n');
        for (int index = 0; index < 25; index++) {
            csv.append(",Limit,Row").append(index).append(",limit-").append(index)
                    .append("@example.com,+91 90000 01").append(String.format("%03d", index))
                    .append(',').append(joining).append(',').append(departmentId).append('\n');
        }

        ResponseEntity<JsonNode> response = upload(
                admin, "employees.csv", csv.toString(), "COMMIT");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().get("code").asString())
                .isEqualTo("PLAN_LIMIT_REACHED");

        ResponseEntity<JsonNode> employees = exchange(
                HttpMethod.GET, "/api/v1/employees?size=100", null, admin.token());
        assertThat(employees.getBody().get("totalElements").asInt()).isEqualTo(1);
        ResponseEntity<JsonNode> none = exchange(
                HttpMethod.GET, "/api/v1/employees?q=limit-0@example.com&size=10",
                null, admin.token());
        assertThat(none.getBody().get("totalElements").asInt()).isZero();

        // The failed import is persisted as FAILED and writes no rows.
        JsonNode audits = auditEvents(admin, "action=EMPLOYEE_IMPORT_STARTED&size=20");
        assertThat(audits.get("totalElements").asInt()).isEqualTo(1);
        assertThat(auditCount(admin, "EMPLOYEE_IMPORT_COMPLETED")).isZero();
    }

    @Test
    void malformedOversizedAndCorruptXlsxFilesAreRejected() throws Exception {
        Session admin = registerAndLogin("import-xlsx");

        ResponseEntity<JsonNode> malformed = uploadBytes(
                admin, "employees.xlsx", "not-a-zip".getBytes(StandardCharsets.UTF_8));
        assertThat(malformed.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(malformed.getBody().get("code").asString())
                .isEqualTo("VALIDATION_ERROR");

        byte[] oversized = new byte[5 * 1024 * 1024 + 1];
        ResponseEntity<JsonNode> tooBig = uploadBytes(admin, "employees.xlsx", oversized);
        assertThat(tooBig.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tooBig.getBody().get("message").asString()).contains("5 MB");

        // A small zip that expands past the uncompressed safety limit is a zip bomb.
        StringBuilder bombXml = new StringBuilder("<?xml version=\"1.0\"?><worksheet><sheetData>");
        for (int index = 0; index < 1_200_000; index++) {
            bombXml.append("<row/>");
        }
        bombXml.append("</sheetData></worksheet>");
        ByteArrayOutputStream bomb = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bomb)) {
            zip.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            zip.write(bombXml.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertThat(bomb.toByteArray().length).isLessThan(5 * 1024 * 1024);
        ResponseEntity<JsonNode> zipBomb = uploadBytes(
                admin, "employees.xlsx", bomb.toByteArray());
        assertThat(zipBomb.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(zipBomb.getBody().get("code").asString())
                .isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void importRequiresEmployeeWriteAndBulkUpdateUsesTenantScope() throws Exception {
        Session admin = registerAndLogin("import-perm");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "no-write-" + admin.slug() + "@example.com",
                "EMPLOYEE", "No", "Write");
        String departmentId = createDepartment(admin, "FIN", "Finance");
        String joining = LocalDate.now().minusDays(5).toString();
        String csv = HEADER + "\n,Perm,Test,import-perm@example.com,+91 90000 00021,"
                + joining + "," + departmentId + "\n";

        ResponseEntity<JsonNode> denied = upload(employee, "employees.csv", csv, "COMMIT");
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> committed = upload(admin, "employees.csv", csv, "COMMIT");
        assertThat(committed.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(committed.getBody().get("importedRows").asInt()).isEqualTo(1);
        String employeeId = employeeIdFor(admin, "import-perm@example.com");

        String newDepartmentId = createDepartment(admin, "HR", "Human Resources");
        ResponseEntity<JsonNode> bulk = exchange(
                HttpMethod.POST,
                "/api/v1/employees/bulk-update",
                Map.of(
                        "employeeIds", List.of(employeeId),
                        "departmentId", newDepartmentId),
                admin.token());
        assertThat(bulk.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bulk.getBody().get("updated").asInt()).isEqualTo(1);
        assertThat(employeeDetail(admin, employeeId).get("departmentId").asString())
                .isEqualTo(newDepartmentId);
        assertThat(auditCount(admin, "EMPLOYEE_BULK_UPDATED")).isEqualTo(1);

        Session other = registerAndLogin("import-bulk-other");
        String otherDepartmentId = createDepartment(other, "OT", "Other");
        ResponseEntity<JsonNode> crossTenant = exchange(
                HttpMethod.POST,
                "/api/v1/employees/bulk-update",
                Map.of(
                        "employeeIds", List.of(employeeId),
                        "departmentId", otherDepartmentId),
                other.token());
        assertThat(crossTenant.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(crossTenant.getBody().get("updated").asInt()).isZero();
        assertThat(crossTenant.getBody().get("failed").asInt()).isEqualTo(1);
        assertThat(employeeDetail(admin, employeeId).get("departmentId").asString())
                .isEqualTo(newDepartmentId);
    }

    private ResponseEntity<JsonNode> upload(
            Session session, String filename, String csv, String mode) {
        ByteArrayResource resource = new ByteArrayResource(
                csv.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", resource);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.setBearerAuth(session.token());
        return restTemplate.exchange(
                "/api/v1/employees/import?mode=" + mode,
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                JsonNode.class);
    }

    private ResponseEntity<JsonNode> uploadBytes(
            Session session, String filename, byte[] bytes) {
        ByteArrayResource resource = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", resource);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.setBearerAuth(session.token());
        return restTemplate.exchange(
                "/api/v1/employees/import?mode=VALIDATE_ONLY",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                JsonNode.class);
    }

    private ResponseEntity<byte[]> template(Session session, String format) {
        return restTemplate.exchange(
                "/api/v1/employees/import/template?format=" + format,
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(session.token())),
                byte[].class);
    }

    private HttpHeaders bearerHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    private String createDepartment(Session session, String code, String name) {
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.POST,
                "/api/v1/org/departments",
                Map.of("departmentCode", code, "departmentName", name),
                session.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody().get("departmentId").asString();
    }
}
