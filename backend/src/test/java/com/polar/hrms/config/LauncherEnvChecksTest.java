package com.polar.hrms.config;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the real launcher environment checks against temporary env files.
 * It catches gaps that previously allowed incomplete env files: missing root
 * shared settings, missing backend settings, conflicting shared values,
 * subfolder launches and precedence of the process environment.
 */
class LauncherEnvChecksTest {

    private static final String DB_PASSWORD = "test-db-password-0123456789abcdef";
    private static final String RUNTIME_PASSWORD = "test-runtime-password-0123456789";
    private static final String JWT_SECRET = "test-jwt-secret-0123456789abcdefghijklmnop";
    private static final String ENCRYPTION_KEY = "cG9sYXItaHJtcy10ZXN0LW9ubHktYWVzLWtleS0zMmI=";
    private static final String COMPROMISED_ENCRYPTION_KEY = "drDuw5vrRXypvq7KfKilnNKxFMxn5g+tCHPNdaUe/Kc=";
    private static final String STORAGE_SUFFIX = "/storage";

    @Test
    void validEnvPassesBashLauncherChecks(@TempDir Path temp) throws Exception {
        assumeBash();
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        ProcessResult result = runBash(repo);
        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(result.output()).contains("Environment configuration passed all launcher checks.");
    }

    @Test
    void bashRejectsMissingRootRuntimePassword(@TempDir Path temp) throws Exception {
        assumeBash();
        Files.createDirectories(temp.resolve("storage"));
        Map<String, String> files = validEnvFiles(temp, STORAGE_SUFFIX);
        files.put(".env", removeLine(files.get(".env"), "APP_DB_RUNTIME_PASSWORD"));
        Path repo = createRepo(temp, files);
        ProcessResult result = runBash(repo);
        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.output())
                .contains("Root .env is missing required environment variables")
                .contains("APP_DB_RUNTIME_PASSWORD");
    }

    @Test
    void bashRejectsMissingBackendJwtSecret(@TempDir Path temp) throws Exception {
        assumeBash();
        Files.createDirectories(temp.resolve("storage"));
        Map<String, String> files = validEnvFiles(temp, STORAGE_SUFFIX);
        files.put("backend/.env", removeLine(files.get("backend/.env"), "JWT_SECRET"));
        Path repo = createRepo(temp, files);
        ProcessResult result = runBash(repo);
        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.output())
                .contains("backend/.env is missing required environment variables")
                .contains("JWT_SECRET");
    }

    @Test
    void bashRejectsMissingEncryptionKey(@TempDir Path temp) throws Exception {
        assumeBash();
        Files.createDirectories(temp.resolve("storage"));
        Map<String, String> files = validEnvFiles(temp, STORAGE_SUFFIX);
        files.put("backend/.env", removeLine(files.get("backend/.env"), "APP_ENCRYPTION_MASTER_KEY"));
        Path repo = createRepo(temp, files);
        ProcessResult result = runBash(repo);
        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.output())
                .contains("backend/.env is missing required environment variables")
                .contains("APP_ENCRYPTION_MASTER_KEY");
    }

    @Test
    void bashRejectsCompromisedEncryptionKeyWithoutPrintingIt(@TempDir Path temp) throws Exception {
        assumeBash();
        Files.createDirectories(temp.resolve("storage"));
        Map<String, String> files = validEnvFiles(temp, STORAGE_SUFFIX);
        files.put("backend/.env", replaceValue(
                files.get("backend/.env"), "APP_ENCRYPTION_MASTER_KEY", COMPROMISED_ENCRYPTION_KEY));
        Path repo = createRepo(temp, files);
        ProcessResult result = runBash(repo);
        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.output())
                .contains("APP_ENCRYPTION_MASTER_KEY")
                .contains("compromised")
                .doesNotContain(COMPROMISED_ENCRYPTION_KEY);
    }

    @Test
    void bashDoesNotCreateMissingEnvFileFromExample(@TempDir Path temp) throws Exception {
        assumeBash();
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        Path rootEnv = repo.resolve(".env");
        Files.delete(rootEnv);
        ProcessResult result = runBash(repo);
        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.output()).contains("Missing required env file .env.");
        assertThat(rootEnv).doesNotExist();
    }

    @Test
    void bashRejectsSharedConflictWithVariableNameOnly(@TempDir Path temp) throws Exception {
        assumeBash();
        Files.createDirectories(temp.resolve("storage"));
        Map<String, String> files = validEnvFiles(temp, STORAGE_SUFFIX);
        String conflicting = "conflicting-backend-password-value";
        files.put("backend/.env", files.get("backend/.env") + "\nDB_PASSWORD=" + conflicting);
        Path repo = createRepo(temp, files);
        ProcessResult result = runBash(repo);
        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.output())
                .contains("DB_PASSWORD")
                .doesNotContain(DB_PASSWORD)
                .doesNotContain(conflicting);
    }

    @Test
    void bashWorksWhenRunFromSubfolder(@TempDir Path temp) throws Exception {
        assumeBash();
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        Path subfolder = repo.resolve("scripts");
        ProcessResult result = run(repo,
                List.of(bashExecutable(), "polar-hrms-start.sh", "--no-menu", "--action", "check-env"),
                subfolder, Map.of());
        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(result.output()).contains("Environment configuration passed all launcher checks.");
    }

    @Test
    void bashEnvFilesBeatStaleProcessEnvironment(@TempDir Path temp) throws Exception {
        assumeBash();
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        ProcessResult result = run(repo,
                List.of(bashExecutable(), "-c",
                        "APP_STORAGE_ROOT=relative-override JWT_SECRET=short "
                                + "DB_PASSWORD=stale-process-password "
                                + "bash scripts/polar-hrms-start.sh --no-menu --action check-env"),
                repo, Map.of());
        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(result.output()).contains("Environment configuration passed all launcher checks.");
    }

    @Test
    void bashRejectsRelativeStorageRoot(@TempDir Path temp) throws Exception {
        assumeBash();
        Map<String, String> files = validEnvFiles(temp, "storage");
        files.put(".env", replaceValue(files.get(".env"), "APP_STORAGE_ROOT", "storage"));
        Path repo = createRepo(temp, files);
        ProcessResult result = runBash(repo);
        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.output()).contains("APP_STORAGE_ROOT must be an absolute path.");
    }

    @Test
    void powershellContainerOwnershipCheckUsesJsonLabelsForPs51Quoting() throws IOException {
        String script = Files.readString(repoRoot().resolve("scripts/polar-hrms-start.ps1"));
        assertThat(script)
                .contains("'{{json .Config.Labels}}'")
                .doesNotContain("{{index .Config.Labels \"com.docker.compose.project\"}}");
    }

    @Test
    void frontendViteConfigUsesConfiguredFrontendPort() throws IOException {
        String config = Files.readString(repoRoot().resolve("frontend/vite.config.ts"));
        assertThat(config)
                .contains("server: {")
                .contains("FRONTEND_PORT")
                .contains("15173")
                .contains("strictPort: true");
    }

    @Test
    void bashCheckPortsPassesWhenStackPortsAreFree(@TempDir Path temp) throws Exception {
        assumeBash();
        assumePortsFree(15173, 18080, 5440, 19090);
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        ProcessResult result = runBashAction(repo, "check-ports");
        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(result.output()).contains("Ports 15173, 18080, 5440 and 19090 are free or owned by the Polar stack.");
    }

    @Test
    void bashCheckPortsRejectsForeignFrontendPort(@TempDir Path temp) throws Exception {
        assumeBash();
        assumePortsFree(15173, 18080, 5440, 19090);
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        try (ServerSocket ignored = bindPort(15173)) {
            ProcessResult result = runBashAction(repo, "check-ports");
            assertThat(result.exitCode()).as(result.output()).isEqualTo(6);
            assertThat(result.output()).contains("Port 15173 is already in use");
        }
    }

    @Test
    void bashCheckPortsRejectsForeignApiPort(@TempDir Path temp) throws Exception {
        assumeBash();
        assumePortsFree(15173, 18080, 5440, 19090);
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        try (ServerSocket ignored = bindPort(18080)) {
            ProcessResult result = runBashAction(repo, "check-ports");
            assertThat(result.exitCode()).as(result.output()).isEqualTo(6);
            assertThat(result.output()).contains("Port 18080 is already in use");
        }
    }

    @Test
    void bashCheckPortsRejectsForeignDatabasePort(@TempDir Path temp) throws Exception {
        assumeBash();
        assumePortsFree(15173, 18080, 5440, 19090);
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        try (ServerSocket ignored = bindPort(5440)) {
            ProcessResult result = runBashAction(repo, "check-ports");
            assertThat(result.exitCode()).as(result.output()).isEqualTo(6);
            assertThat(result.output()).contains("Port 5440 is already in use");
        }
    }

    @Test
    void bashCheckPortsRejectsForeignManagementPort(@TempDir Path temp) throws Exception {
        assumeBash();
        assumePortsFree(15173, 18080, 5440, 19090);
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        try (ServerSocket ignored = bindPort(19090)) {
            ProcessResult result = runBashAction(repo, "check-ports");
            assertThat(result.exitCode()).as(result.output()).isEqualTo(6);
            assertThat(result.output()).contains("Port 19090 is already in use");
        }
    }

    @Test
    void powershellCheckPortsPassesWhenStackPortsAreFree(@TempDir Path temp) throws Exception {
        String shell = assumePowerShell();
        assumePortsFree(15173, 18080, 5440, 19090);
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        ProcessResult result = runPowerShellAction(shell, repo, "check-ports");
        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(result.output()).contains("Ports 15173, 18080, 5440 and 19090 are free or owned by the Polar stack.");
    }

    @Test
    void powershellCheckPortsRejectsForeignFrontendPort(@TempDir Path temp) throws Exception {
        String shell = assumePowerShell();
        assumePortsFree(15173, 18080, 5440, 19090);
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        try (ServerSocket ignored = bindPort(15173)) {
            ProcessResult result = runPowerShellAction(shell, repo, "check-ports");
            assertThat(result.exitCode()).as(result.output()).isEqualTo(6);
            assertThat(result.output()).contains("Port 15173 is already in use");
        }
    }

    @Test
    void powershellCheckPortsRejectsForeignApiPort(@TempDir Path temp) throws Exception {
        String shell = assumePowerShell();
        assumePortsFree(15173, 18080, 5440, 19090);
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        try (ServerSocket ignored = bindPort(18080)) {
            ProcessResult result = runPowerShellAction(shell, repo, "check-ports");
            assertThat(result.exitCode()).as(result.output()).isEqualTo(6);
            assertThat(result.output()).contains("Port 18080 is already in use");
        }
    }

    @Test
    void powershellCheckPortsRejectsForeignDatabasePort(@TempDir Path temp) throws Exception {
        String shell = assumePowerShell();
        assumePortsFree(15173, 18080, 5440, 19090);
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        try (ServerSocket ignored = bindPort(5440)) {
            ProcessResult result = runPowerShellAction(shell, repo, "check-ports");
            assertThat(result.exitCode()).as(result.output()).isEqualTo(6);
            assertThat(result.output()).contains("Port 5440 is already in use");
        }
    }

    @Test
    void powershellCheckPortsRejectsForeignManagementPort(@TempDir Path temp) throws Exception {
        String shell = assumePowerShell();
        assumePortsFree(15173, 18080, 5440, 19090);
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        try (ServerSocket ignored = bindPort(19090)) {
            ProcessResult result = runPowerShellAction(shell, repo, "check-ports");
            assertThat(result.exitCode()).as(result.output()).isEqualTo(6);
            assertThat(result.output()).contains("Port 19090 is already in use");
        }
    }

    @Test
    void validEnvPassesPowerShellLauncherChecks(@TempDir Path temp) throws Exception {
        String shell = assumePowerShell();
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        ProcessResult result = runPowerShell(shell, repo);
        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(result.output()).contains("Environment configuration passed all launcher checks.");
    }

    @Test
    void powershellRejectsMissingRootRuntimePassword(@TempDir Path temp) throws Exception {
        String shell = assumePowerShell();
        Files.createDirectories(temp.resolve("storage"));
        Map<String, String> files = validEnvFiles(temp, STORAGE_SUFFIX);
        files.put(".env", removeLine(files.get(".env"), "APP_DB_RUNTIME_PASSWORD"));
        Path repo = createRepo(temp, files);
        ProcessResult result = runPowerShell(shell, repo);
        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.output())
                .contains("Root .env is missing required environment variables")
                .contains("APP_DB_RUNTIME_PASSWORD");
    }

    @Test
    void powershellRejectsMissingEncryptionKey(@TempDir Path temp) throws Exception {
        String shell = assumePowerShell();
        Files.createDirectories(temp.resolve("storage"));
        Map<String, String> files = validEnvFiles(temp, STORAGE_SUFFIX);
        files.put("backend/.env", removeLine(files.get("backend/.env"), "APP_ENCRYPTION_MASTER_KEY"));
        Path repo = createRepo(temp, files);
        ProcessResult result = runPowerShell(shell, repo);
        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.output())
                .contains("backend/.env is missing required environment variables")
                .contains("APP_ENCRYPTION_MASTER_KEY");
    }

    @Test
    void powershellRejectsCompromisedEncryptionKeyWithoutPrintingIt(@TempDir Path temp) throws Exception {
        String shell = assumePowerShell();
        Files.createDirectories(temp.resolve("storage"));
        Map<String, String> files = validEnvFiles(temp, STORAGE_SUFFIX);
        files.put("backend/.env", replaceValue(
                files.get("backend/.env"), "APP_ENCRYPTION_MASTER_KEY", COMPROMISED_ENCRYPTION_KEY));
        Path repo = createRepo(temp, files);
        ProcessResult result = runPowerShell(shell, repo);
        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.output())
                .contains("APP_ENCRYPTION_MASTER_KEY")
                .contains("compromised")
                .doesNotContain(COMPROMISED_ENCRYPTION_KEY);
    }

    @Test
    void powershellDoesNotCreateMissingEnvFileFromExample(@TempDir Path temp) throws Exception {
        String shell = assumePowerShell();
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        Path rootEnv = repo.resolve(".env");
        Files.delete(rootEnv);
        ProcessResult result = runPowerShell(shell, repo);
        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.output()).contains("Missing required env file .env.");
        assertThat(rootEnv).doesNotExist();
    }

    @Test
    void powershellRejectsSharedConflictWithVariableNameOnly(@TempDir Path temp) throws Exception {
        String shell = assumePowerShell();
        Files.createDirectories(temp.resolve("storage"));
        Map<String, String> files = validEnvFiles(temp, STORAGE_SUFFIX);
        String conflicting = "conflicting-backend-password-value";
        files.put("backend/.env", files.get("backend/.env") + "\nDB_PASSWORD=" + conflicting);
        Path repo = createRepo(temp, files);
        ProcessResult result = runPowerShell(shell, repo);
        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.output())
                .contains("DB_PASSWORD")
                .doesNotContain(DB_PASSWORD)
                .doesNotContain(conflicting);
    }

    @Test
    void powershellWorksWhenRunFromSubfolder(@TempDir Path temp) throws Exception {
        String shell = assumePowerShell();
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        Path subfolder = repo.resolve("scripts");
        ProcessResult result = run(repo,
                List.of(shell, "-NoProfile", "-ExecutionPolicy", "Bypass",
                        "-File", "polar-hrms-start.ps1",
                        "-NoMenu", "-Action", "check-env"),
                subfolder, Map.of());
        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(result.output()).contains("Environment configuration passed all launcher checks.");
    }

    @Test
    void powershellEnvFilesBeatStaleProcessEnvironment(@TempDir Path temp) throws Exception {
        String shell = assumePowerShell();
        Files.createDirectories(temp.resolve("storage"));
        Path repo = createRepo(temp, validEnvFiles(temp, STORAGE_SUFFIX));
        ProcessResult result = run(repo,
                List.of(shell, "-NoProfile", "-ExecutionPolicy", "Bypass",
                        "-File", "scripts/polar-hrms-start.ps1", "-NoMenu", "-Action", "check-env"),
                repo, Map.of("APP_STORAGE_ROOT", "relative-override",
                        "JWT_SECRET", "short",
                        "DB_PASSWORD", "stale-process-password"));
        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(result.output()).contains("Environment configuration passed all launcher checks.");
    }

    private static Map<String, String> validEnvFiles(Path temp, String storageSuffix) {
        String storage = temp.toAbsolutePath().normalize().toString().replace('\\', '/') + storageSuffix;
        Map<String, String> files = new LinkedHashMap<>();
        files.put(".env", String.join("\n",
                "DB_USERNAME=polar_app",
                "DB_PASSWORD=" + DB_PASSWORD,
                "APP_DB_RUNTIME_USERNAME=polar_runtime",
                "APP_DB_RUNTIME_PASSWORD=" + RUNTIME_PASSWORD,
                "APP_STORAGE_ROOT=" + storage,
                "DB_PORT=5440",
                "BACKEND_PORT=18080",
                "FRONTEND_PORT=15173",
                "MANAGEMENT_PORT=19090"));
        files.put("backend/.env", String.join("\n",
                "DB_URL=jdbc:postgresql://localhost:5440/polar_hrms",
                "JWT_SECRET=" + JWT_SECRET,
                "APP_ENCRYPTION_MASTER_KEY=" + ENCRYPTION_KEY,
                "SPRING_PROFILES_ACTIVE=dev",
                "RAZORPAY_WEBHOOK_SECRET=test-webhook-secret-0123456789"));
        files.put("database/.env", "# database-only settings\nPGHOST=localhost\n");
        files.put("frontend/.env", "VITE_API_BASE_URL=http://localhost:18080/api/v1");
        return files;
    }

    private static Path createRepo(Path temp, Map<String, String> envFiles) throws IOException {
        Path repo = temp.toAbsolutePath().normalize();
        Files.createDirectories(repo.resolve("scripts"));
        Path sourceScripts = repoRoot().resolve("scripts");
        for (String name : List.of(
                "polar-hrms-start.sh", "polar-hrms-start.ps1",
                "polar-hrms-stop.sh", "polar-hrms-stop.ps1")) {
            Files.copy(sourceScripts.resolve(name), repo.resolve("scripts").resolve(name));
        }
        for (Map.Entry<String, String> entry : envFiles.entrySet()) {
            Path file = repo.resolve(entry.getKey());
            Files.createDirectories(file.getParent());
            // CRLF exercises the real Windows line ending path in both launchers.
            String content = entry.getValue().replace("\r\n", "\n").replace("\n", "\r\n");
            Files.writeString(file, content, StandardCharsets.UTF_8);
        }
        return repo;
    }

    private static ProcessResult runBash(Path repo) throws Exception {
        return runBashAction(repo, "check-env");
    }

    private static ProcessResult runBashAction(Path repo, String action) throws Exception {
        return run(repo,
                List.of(bashExecutable(), "scripts/polar-hrms-start.sh", "--no-menu", "--action", action),
                repo, Map.of());
    }

    private static ProcessResult runPowerShell(String shell, Path repo) throws Exception {
        return runPowerShellAction(shell, repo, "check-env");
    }

    private static ProcessResult runPowerShellAction(String shell, Path repo, String action) throws Exception {
        return run(repo,
                List.of(shell, "-NoProfile", "-ExecutionPolicy", "Bypass",
                        "-File", "scripts/polar-hrms-start.ps1", "-NoMenu", "-Action", action),
                repo, Map.of());
    }

    private static ServerSocket bindPort(int port) {
        try {
            return new ServerSocket(port);
        } catch (IOException exception) {
            Assumptions.assumeTrue(false, "Port " + port + " is not free: " + exception.getMessage());
            return null;
        }
    }

    private static void assumePortsFree(int... ports) {
        for (int port : ports) {
            Assumptions.assumeFalse(isPortListening(port), "Port " + port + " is already listening");
        }
    }

    private static boolean isPortListening(int port) {
        for (String host : List.of("127.0.0.1", "::1")) {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(host, port), 200);
                return true;
            } catch (IOException ignored) {
                // try the next loopback address
            }
        }
        return false;
    }

    private static ProcessResult run(Path repo, List<String> command, Path cwd,
                                     Map<String, String> extraEnv) throws Exception {
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(cwd.toFile());
        builder.redirectErrorStream(true);
        Map<String, String> env = builder.environment();
        for (String key : new ArrayList<>(env.keySet())) {
            if (key.startsWith("DB_") || key.startsWith("APP_") || key.startsWith("PG")
                    || key.equals("JWT_SECRET") || key.equals("SPRING_PROFILES_ACTIVE")
                    || key.endsWith("_PORT")
                    || key.startsWith("RAZORPAY_") || key.startsWith("BILLING_")) {
                env.remove(key);
            }
        }
        env.putAll(extraEnv);
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int exitCode = process.waitFor();
        return new ProcessResult(exitCode, output);
    }

    private static String removeLine(String content, String key) {
        List<String> kept = new ArrayList<>();
        for (String line : content.split("\\R")) {
            if (line.startsWith(key + "=")) {
                continue;
            }
            kept.add(line);
        }
        return String.join("\n", kept);
    }

    private static String replaceValue(String content, String key, String value) {
        List<String> replaced = new ArrayList<>();
        for (String line : content.split("\\R")) {
            replaced.add(line.startsWith(key + "=") ? key + "=" + value : line);
        }
        return String.join("\n", replaced);
    }

    private static String bashExecutable() {
        if (System.getProperty("os.name", "").toLowerCase().contains("win")) {
            for (String candidate : List.of(
                    "C:\\Program Files\\Git\\bin\\bash.exe",
                    "C:\\Program Files\\Git\\usr\\bin\\bash.exe")) {
                if (Files.isExecutable(Path.of(candidate))) {
                    return candidate;
                }
            }
        }
        return "bash";
    }

    private static void assumeBash() {
        boolean available;
        try {
            Process p = new ProcessBuilder(bashExecutable(), "-c", "exit 0").start();
            available = p.waitFor() == 0;
        } catch (Exception exception) {
            available = false;
        }
        Assumptions.assumeTrue(available, "bash is not available on this host");
    }

    private static String assumePowerShell() {
        for (String candidate : List.of("pwsh", "powershell", "powershell.exe")) {
            try {
                Process p = new ProcessBuilder(candidate, "-NoProfile", "-Command", "exit 0").start();
                if (p.waitFor() == 0) {
                    return candidate;
                }
            } catch (Exception ignored) {
                // try next shell name
            }
        }
        Assumptions.assumeTrue(false, "PowerShell is not available on this host");
        return "powershell.exe";
    }

    private static Path repoRoot() {
        Path current = Path.of("").toAbsolutePath().normalize();
        while (current != null) {
            if (Files.isDirectory(current.resolve(".git"))
                    && Files.isRegularFile(current.resolve("scripts/polar-hrms-start.sh"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Cannot locate repository root from " + Path.of("").toAbsolutePath());
    }

    private record ProcessResult(int exitCode, String output) {
    }
}
