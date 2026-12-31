package com.polar.hrms.support;

import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves the backup/restore procedure: dump a live PostgreSQL 17 container,
 * restore it into a second fresh container, and compare a smoke row count.
 */
class DatabaseRecoveryIT {

    @Test
    void dumpRestoresToFreshContainerWithMatchingRows() throws Exception {
        try (PostgreSQLContainer<?> source = new PostgreSQLContainer<>("postgres:17");
             PostgreSQLContainer<?> target = new PostgreSQLContainer<>("postgres:17")) {
            source.start();
            target.start();

            source.execInContainer(
                    "psql", "-U", source.getUsername(), "-d", source.getDatabaseName(),
                    "-v", "ON_ERROR_STOP=1", "-c", """
                            CREATE SCHEMA polar_tenant;
                            CREATE TABLE polar_tenant.tenant_users (
                                tenant_user_id UUID PRIMARY KEY,
                                tenant_id UUID NOT NULL,
                                email VARCHAR(255) NOT NULL
                            );
                            INSERT INTO polar_tenant.tenant_users
                                (tenant_user_id, tenant_id, email)
                            VALUES (gen_random_uuid(), gen_random_uuid(), 'recovery@polar.test');
                            """);

            source.execInContainer(
                    "pg_dump", "-U", source.getUsername(), "-d", source.getDatabaseName(),
                    "--format=custom", "--compress=9", "--file=/tmp/recovery.dump");

            Path local = Files.createTempFile("polar-recovery", ".dump");
            try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                source.copyFileFromContainer("/tmp/recovery.dump", input -> {
                    input.transferTo(out);
                    return null;
                });
                Files.write(local, out.toByteArray());
            }

            target.copyFileToContainer(
                    MountableFile.forHostPath(local), "/tmp/recovery.dump");
            target.execInContainer(
                    "pg_restore", "-U", target.getUsername(), "-d", target.getDatabaseName(),
                    "--no-owner", "--exit-on-error", "/tmp/recovery.dump");

            long restored = countTenantUsers(target.getJdbcUrl(),
                    target.getUsername(), target.getPassword());
            assertThat(restored).isEqualTo(1L);
            Files.deleteIfExists(local);
        }
    }

    @Test
    void backupAndRestoreScriptsCoverDatabaseAndStoredFiles() throws Exception {
        try (PostgreSQLContainer<?> source = new PostgreSQLContainer<>("postgres:17");
             PostgreSQLContainer<?> target = new PostgreSQLContainer<>("postgres:17")) {
            source.start();
            target.start();

            String tenantId = "11111111-1111-1111-1111-111111111111";
            String documentContent = "document-content-123";
            source.execInContainer(
                    "psql", "-U", source.getUsername(), "-d", source.getDatabaseName(),
                    "-v", "ON_ERROR_STOP=1", "-c", """
                            CREATE SCHEMA polar_tenant;
                            CREATE TABLE polar_tenant.tenant_users (
                                tenant_user_id UUID PRIMARY KEY,
                                tenant_id UUID NOT NULL,
                                email VARCHAR(255) NOT NULL
                            );
                            INSERT INTO polar_tenant.tenant_users
                                (tenant_user_id, tenant_id, email)
                            VALUES (gen_random_uuid(), '%s', 'recovery@polar.test');
                            """.formatted(tenantId));
            source.execInContainer("bash", "-c",
                    "mkdir -p /tmp/storage/" + tenantId
                            + " && printf '" + documentContent
                            + "' > /tmp/storage/" + tenantId + "/doc.txt");

            copyScript(source, "backup.sh", "/tmp/backup.sh");
            copyScript(source, "restore.sh", "/tmp/restore.sh");
            copyScript(target, "restore.sh", "/tmp/restore.sh");

            var backupResult = source.execInContainer(
                    "env",
                    "PGHOST=localhost",
                    "PGPORT=5432",
                    "PGUSER=" + source.getUsername(),
                    "PGPASSWORD=" + source.getPassword(),
                    "PGDATABASE=" + source.getDatabaseName(),
                    "BACKUP_DIR=/tmp/backup",
                    "APP_STORAGE_ROOT=/tmp/storage",
                    "bash", "/tmp/backup.sh");
            assertThat(backupResult.getExitCode())
                    .as(backupResult.getStdout() + backupResult.getStderr())
                    .isZero();

            var listing = source.execInContainer("ls", "-1", "/tmp/backup");
            assertThat(listing.getExitCode()).isZero();
            String dumpName = null;
            String storageName = null;
            for (String line : listing.getStdout().split("\\R")) {
                if (line.endsWith(".dump")) {
                    dumpName = line.trim();
                } else if (line.endsWith(".tar.gz")) {
                    storageName = line.trim();
                }
            }
            assertThat(dumpName).isNotNull();
            assertThat(storageName).isNotNull();

            Path hostDir = Files.createTempDirectory("polar-recovery");
            Path dumpFile = hostDir.resolve(dumpName);
            Path storageFile = hostDir.resolve(storageName);
            copyFromContainer(source, "/tmp/backup/" + dumpName, dumpFile);
            copyFromContainer(source, "/tmp/backup/" + storageName, storageFile);
            target.execInContainer("mkdir", "-p", "/tmp/backup");
            target.copyFileToContainer(MountableFile.forHostPath(dumpFile),
                    "/tmp/backup/" + dumpName);
            target.copyFileToContainer(MountableFile.forHostPath(storageFile),
                    "/tmp/backup/" + storageName);

            var restoreResult = target.execInContainer(
                    "env",
                    "PGHOST=localhost",
                    "PGPORT=5432",
                    "PGUSER=" + target.getUsername(),
                    "PGPASSWORD=" + target.getPassword(),
                    "RESTORE_STORAGE_DIR=/tmp/restored-storage",
                    "bash", "/tmp/restore.sh",
                    "/tmp/backup/" + dumpName,
                    "polar_hrms_restore",
                    "/tmp/backup/" + storageName);
            assertThat(restoreResult.getExitCode())
                    .as(restoreResult.getStdout() + restoreResult.getStderr())
                    .isZero();
            assertThat(restoreResult.getStdout()).contains("Stored files restored");

            String restoredUrl = "jdbc:postgresql://" + target.getHost() + ":"
                    + target.getMappedPort(5432) + "/polar_hrms_restore";
            assertThat(countTenantUsers(restoredUrl, target.getUsername(), target.getPassword()))
                    .isEqualTo(1L);
            var restoredFile = target.execInContainer(
                    "cat", "/tmp/restored-storage/" + tenantId + "/doc.txt");
            assertThat(restoredFile.getExitCode()).isZero();
            assertThat(restoredFile.getStdout()).isEqualTo(documentContent);

            Files.deleteIfExists(dumpFile);
            Files.deleteIfExists(storageFile);
            Files.deleteIfExists(hostDir);
        }
    }

    private void copyScript(PostgreSQLContainer<?> container, String name, String targetPath)
            throws Exception {
        Path script = Files.exists(Path.of("..", "database", name))
                ? Path.of("..", "database", name)
                : Path.of("database", name);
        String content = Files.readString(script).replace("\r\n", "\n");
        Path local = Files.createTempFile("polar-script", ".sh");
        Files.writeString(local, content);
        try {
            container.copyFileToContainer(MountableFile.forHostPath(local), targetPath);
        } finally {
            Files.deleteIfExists(local);
        }
    }

    private void copyFromContainer(PostgreSQLContainer<?> container, String sourcePath, Path target)
            throws Exception {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            container.copyFileFromContainer(sourcePath, input -> {
                input.transferTo(out);
                return null;
            });
            Files.write(target, out.toByteArray());
        }
    }

    private long countTenantUsers(String url, String user, String password) throws Exception {
        try (Connection connection = DriverManager.getConnection(url, user, password);
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "SELECT COUNT(*) FROM polar_tenant.tenant_users")) {
            result.next();
            return result.getLong(1);
        }
    }
}
