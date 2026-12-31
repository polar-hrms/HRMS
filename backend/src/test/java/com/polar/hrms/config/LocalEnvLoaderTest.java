package com.polar.hrms.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalEnvLoaderTest {

    @Test
    void readsRootFallbackAndBackendModuleValues(@TempDir Path root) throws IOException {
        Files.writeString(root.resolve(".env"),
                "DB_USERNAME=polar_app\n"
                        + "DB_PASSWORD=root_password\n"
                        + "APP_DB_RUNTIME_USERNAME=polar_runtime\n"
                        + "APP_DB_RUNTIME_PASSWORD=runtime_password\n"
                        + "APP_STORAGE_ROOT=/var/lib/polar-hrms/storage\n"
                        + "DB_PORT=5440\n"
                        + "BACKEND_PORT=18080\n"
                        + "FRONTEND_PORT=15173\n"
                        + "MANAGEMENT_PORT=19090\n");
        Files.createDirectories(root.resolve("backend"));
        Files.writeString(root.resolve("backend").resolve(".env"),
                "JWT_SECRET=backend_secret\n"
                        + "DB_URL=jdbc:postgresql://localhost:5440/polar_hrms\n");

        Map<String, String> values = LocalEnvLoader.read(root);

        assertThat(values)
                .containsEntry("DB_PASSWORD", "root_password")
                .containsEntry("APP_STORAGE_ROOT", "/var/lib/polar-hrms/storage")
                .containsEntry("DB_PORT", "5440")
                .containsEntry("BACKEND_PORT", "18080")
                .containsEntry("FRONTEND_PORT", "15173")
                .containsEntry("MANAGEMENT_PORT", "19090")
                .containsEntry("JWT_SECRET", "backend_secret")
                .containsEntry("DB_URL", "jdbc:postgresql://localhost:5440/polar_hrms");
    }

    @Test
    void backendModuleWinsOverRootForNonSharedDuplicates(@TempDir Path root) throws IOException {
        Files.writeString(root.resolve(".env"), "JWT_SECRET=root_secret\n");
        Files.createDirectories(root.resolve("backend"));
        Files.writeString(root.resolve("backend").resolve(".env"), "JWT_SECRET=backend_secret\n");

        Map<String, String> values = LocalEnvLoader.read(root);

        assertThat(values).containsEntry("JWT_SECRET", "backend_secret");
    }

    @Test
    void sharedConflictFailsWithVariableNameOnly(@TempDir Path root) throws IOException {
        Files.writeString(root.resolve(".env"), "DB_PASSWORD=root_password_value\n");
        Files.createDirectories(root.resolve("backend"));
        Files.writeString(root.resolve("backend").resolve(".env"),
                "DB_PASSWORD=backend_password_value\n");

        assertThatThrownBy(() -> LocalEnvLoader.read(root))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB_PASSWORD")
                .hasMessageNotContaining("root_password_value")
                .hasMessageNotContaining("backend_password_value");
    }

    @Test
    void identicalSharedDuplicateIsAllowed(@TempDir Path root) throws IOException {
        Files.writeString(root.resolve(".env"), "DB_PASSWORD=shared_password\n");
        Files.createDirectories(root.resolve("backend"));
        Files.writeString(root.resolve("backend").resolve(".env"),
                "DB_PASSWORD=shared_password\n");

        assertThat(LocalEnvLoader.read(root))
                .containsEntry("DB_PASSWORD", "shared_password");
    }

    @Test
    void readsFromAnySubfolder(@TempDir Path root) throws IOException {
        Files.writeString(root.resolve(".env"), "DB_PASSWORD=root_password\n");
        Path backend = root.resolve("backend");
        Files.createDirectories(backend.resolve("src/main/java"));
        Files.writeString(backend.resolve("pom.xml"), "<project/>\n");
        Files.writeString(backend.resolve(".env"), "JWT_SECRET=backend_secret\n");

        Map<String, String> values = LocalEnvLoader.read(backend.resolve("src/main/java"));

        assertThat(values)
                .containsEntry("DB_PASSWORD", "root_password")
                .containsEntry("JWT_SECRET", "backend_secret");
    }

    @Test
    void readsWhenStartedFromBackendDirectory(@TempDir Path root) throws IOException {
        Path backend = root.resolve("backend");
        Files.createDirectories(backend);
        Files.writeString(root.resolve(".env"), "DB_PASSWORD=root_password\n");
        Files.writeString(backend.resolve("pom.xml"), "<project/>\n");
        Files.writeString(backend.resolve(".env"), "JWT_SECRET=backend_secret\n");

        Map<String, String> values = LocalEnvLoader.read(backend);

        assertThat(values)
                .containsEntry("DB_PASSWORD", "root_password")
                .containsEntry("JWT_SECRET", "backend_secret");
    }

    @Test
    void rootEnvOnlyIsRead(@TempDir Path root) throws IOException {
        Files.writeString(root.resolve(".env"), "DB_PASSWORD=root_password\n");

        assertThat(LocalEnvLoader.read(root)).containsEntry("DB_PASSWORD", "root_password");
    }

    @Test
    void missingEnvFilesAreIgnored(@TempDir Path root) {
        assertThat(LocalEnvLoader.read(root)).isEmpty();
    }

    @Test
    void blankValuesAreIgnoredSoSpringDefaultsStillApply(@TempDir Path root) throws IOException {
        Files.writeString(root.resolve(".env"), "APP_STORAGE_ROOT=   \n");
        Files.createDirectories(root.resolve("backend"));
        Files.writeString(root.resolve("backend").resolve(".env"),
                "APP_ENCRYPTION_MASTER_KEY=\n"
                        + "JWT_SECRET=non-blank-value\n");

        Map<String, String> values = LocalEnvLoader.read(root);

        assertThat(values)
                .doesNotContainKey("APP_ENCRYPTION_MASTER_KEY")
                .doesNotContainKey("APP_STORAGE_ROOT")
                .containsEntry("JWT_SECRET", "non-blank-value")
                .hasSize(1);
    }
}
