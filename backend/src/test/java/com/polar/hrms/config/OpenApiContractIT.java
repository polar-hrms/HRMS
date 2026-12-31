package com.polar.hrms.config;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import com.polar.hrms.support.AbstractPostgresIT;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * API-005: keeps {@code docs/audit/openapi.json} as the committed contract
 * baseline.
 *
 * <p>Run normally, the test regenerates the document from {@code /v3/api-docs}
 * and compares it with the committed snapshot, so an accidental contract change
 * fails the suite. Run with {@code -Dopenapi.snapshot.write=true} it rewrites
 * the snapshot instead; {@code scripts/check-openapi-contract.sh} uses that to
 * fail CI when the contract changes without a {@code docs/API_DESIGN.md} edit.
 * Object keys are sorted so the diff depends only on the contract, never on
 * reflection or map iteration order.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class OpenApiContractIT extends AbstractPostgresIT {

    private static final Path SNAPSHOT =
            Path.of("..", "docs", "audit", "openapi.json").normalize();
    private static final JsonMapper MAPPER = new JsonMapper();

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void openApiDocumentMatchesTheCommittedSnapshot() throws Exception {
        ResponseEntity<String> response =
                restTemplate.getForEntity("/v3/api-docs", String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();

        String generated = normalize(response.getBody());

        if (Boolean.getBoolean("openapi.snapshot.write")) {
            Files.createDirectories(SNAPSHOT.getParent());
            Files.writeString(SNAPSHOT, generated);
            return;
        }

        assertThat(Files.exists(SNAPSHOT))
                .as("docs/audit/openapi.json is the committed contract baseline")
                .isTrue();
        // Git may check the snapshot out with CRLF on Windows; compare content,
        // not platform line endings.
        String committed = Files.readString(SNAPSHOT).replace("\r\n", "\n");
        assertThat(generated)
                .as("Regenerate the snapshot with scripts/check-openapi-contract.sh "
                        + "and update docs/API_DESIGN.md in the same change (API-005)")
                .isEqualTo(committed);
    }

    private String normalize(String document) throws Exception {
        JsonNode sorted = sortKeys(MAPPER.readTree(document));
        if (sorted instanceof ObjectNode root) {
            // springdoc derives `servers` from the RANDOM_PORT test listener; the
            // deployment URL is environment configuration, not part of the
            // contract this snapshot guards.
            root.remove("servers");
        }
        // Jackson's default pretty-printer uses the platform line separator;
        // the snapshot is LF-only so Windows and CI compare the same bytes.
        return MAPPER.writerWithDefaultPrettyPrinter()
                .writeValueAsString(sorted)
                .replace("\r\n", "\n") + "\n";
    }

    private JsonNode sortKeys(JsonNode node) {
        if (node.isObject()) {
            ObjectNode sorted = JsonNodeFactory.instance.objectNode();
            List<String> names = new ArrayList<>();
            node.propertyNames().forEach(names::add);
            Collections.sort(names);
            for (String name : names) {
                sorted.set(name, sortKeys(node.get(name)));
            }
            return sorted;
        }
        if (node.isArray()) {
            ArrayNode copy = JsonNodeFactory.instance.arrayNode();
            node.forEach(child -> copy.add(sortKeys(child)));
            return copy;
        }
        return node;
    }
}
