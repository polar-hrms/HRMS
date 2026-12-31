package com.polar.hrms.emp;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.audit.Phase9ITSupport;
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

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M4-07: employee document metadata mutations write audit events with
 * safe metadata and remain tenant-scoped.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class EmployeeDocumentIT extends Phase9ITSupport {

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
    void documentMutationsWriteAuditRowsAndRespectTenantIsolation() {
        Session admin = registerAndLogin("doc-audit");
        ResponseEntity<JsonNode> me = exchange(
                HttpMethod.GET, "/api/v1/employees/me", null, admin.token());
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        String employeeId = me.getBody().get("employeeId").asString();
        String basePath = "/api/v1/employees/" + employeeId + "/documents";

        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                basePath,
                Map.of(
                        "documentType", "CONTRACT",
                        "documentName", "Employment Contract",
                        "documentUrl", "https://files.example.com/contract.pdf"),
                admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String documentId = created.getBody().get("employeeDocumentId").asString();

        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                basePath + "/" + documentId,
                Map.of(
                        "documentType", "IDENTITY",
                        "documentName", "Identity Proof",
                        "documentUrl", "https://files.example.com/identity.pdf"),
                admin.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> deleted = exchange(
                HttpMethod.DELETE, basePath + "/" + documentId, null, admin.token());
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        JsonNode page = auditEvents(admin,
                "entityType=EMPLOYEE_DOCUMENT&entityId=" + documentId + "&size=20");
        assertThat(page.get("totalElements").asLong()).isEqualTo(3);
        assertThat(actions(page)).containsExactlyInAnyOrder(
                "EMPLOYEE_DOCUMENT_CREATED",
                "EMPLOYEE_DOCUMENT_UPDATED",
                "EMPLOYEE_DOCUMENT_DELETED");

        for (JsonNode event : page.get("content")) {
            assertThat(event.get("entityType").asString()).isEqualTo("EMPLOYEE_DOCUMENT");
            assertThat(event.get("entityId").asString()).isEqualTo(documentId);
            assertThat(event.get("actorType").asString()).isEqualTo("USER");
            assertThat(event.get("actorUserId").isNull()).isFalse();
            JsonNode metadata = event.get("safeMetadata");
            assertThat(metadata.get("employeeId").asString()).isEqualTo(employeeId);
            assertThat(metadata.has("documentType")).isTrue();
            assertThat(metadata.has("documentCategoryId")).isFalse();
            assertThat(metadata.has("documentName")).isFalse();
            assertThat(metadata.has("documentUrl")).isFalse();
            assertThat(event.toString())
                    .doesNotContain("Employment Contract")
                    .doesNotContain("contract.pdf")
                    .doesNotContain("identity.pdf");
        }

        // Another tenant cannot touch the employee or see the documents' audit rows.
        Session other = registerAndLogin("doc-other");
        ResponseEntity<JsonNode> crossTenant = exchange(
                HttpMethod.POST,
                basePath,
                Map.of(
                        "documentType", "CONTRACT",
                        "documentName", "Cross Tenant",
                        "documentUrl", "https://files.example.com/cross.pdf"),
                other.token());
        assertThat(crossTenant.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        JsonNode otherPage = auditEvents(other,
                "entityType=EMPLOYEE_DOCUMENT&entityId=" + documentId + "&size=20");
        assertThat(otherPage.get("totalElements").asLong()).isZero();
    }
}
