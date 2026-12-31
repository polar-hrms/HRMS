package com.polar.hrms.audit;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.dashboard.DashboardITSupport;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Helpers shared by the Phase 9 audit, provisioning and scheduler tests.
 */
public abstract class Phase9ITSupport extends DashboardITSupport {

    protected JsonNode auditEvents(Session session, String query) {
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET,
                "/api/v1/audit/events" + (query == null || query.isBlank() ? "" : "?" + query),
                null,
                session.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    protected JsonNode platformAuditEvents(Session session) {
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET, "/api/v1/platform/audit/events", null, session.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    protected List<String> actions(JsonNode page) {
        List<String> actions = new ArrayList<>();
        page.get("content").forEach(event -> actions.add(event.get("action").asString()));
        return actions;
    }

    protected JsonNode findEvent(JsonNode page, String action, String entityId) {
        for (JsonNode event : page.get("content")) {
            if (action.equals(event.get("action").asString())
                    && (entityId == null || entityId.equals(event.get("entityId").asString()))) {
                return event;
            }
        }
        return null;
    }

    protected long auditCount(Session session, String action) {
        JsonNode page = auditEvents(session, "action=" + action + "&size=100");
        return page.get("totalElements").asLong();
    }

    protected JsonNode employeeDetail(Session session, String employeeId) {
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET, "/api/v1/employees/" + employeeId, null, session.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    protected String employeeIdFor(Session session, String email) {
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET,
                "/api/v1/employees?q=" + email + "&size=10",
                null,
                session.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode content = response.getBody().get("content");
        assertThat(content.size()).isEqualTo(1);
        return content.get(0).get("employeeId").asString();
    }

    protected JsonNode triggerJob(Session session, String jobName) {
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.POST,
                "/api/v1/scheduler/jobs/" + jobName + "/run",
                null,
                session.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }
}
