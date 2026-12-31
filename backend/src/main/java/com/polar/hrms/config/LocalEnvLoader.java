package com.polar.hrms.config;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Loads the untracked backend/.env and root .env files into system properties
 * for direct runs (IDE, mvn spring-boot:run, java -jar). Precedence is process
 * environment (or an existing system property), then backend/.env, then the
 * root .env. If a variable appears in both files with different values, loading
 * fails and names only the variable. The working directory may be the
 * repository root, the backend directory, or a subfolder of either. Automated
 * tests do not call the application main method, so they never read a
 * developer's .env.
 */
public final class LocalEnvLoader {

    private static final Set<String> SHARED_VARIABLES = Set.of(
            "DB_USERNAME",
            "DB_PASSWORD",
            "APP_DB_RUNTIME_USERNAME",
            "APP_DB_RUNTIME_PASSWORD",
            "APP_STORAGE_ROOT",
            "DB_PORT",
            "BACKEND_PORT",
            "FRONTEND_PORT",
            "MANAGEMENT_PORT");

    private LocalEnvLoader() {
    }

    public static void load() {
        for (Map.Entry<String, String> entry : read(Path.of(".")).entrySet()) {
            if (System.getProperty(entry.getKey()) == null
                    && System.getenv(entry.getKey()) == null) {
                System.setProperty(entry.getKey(), entry.getValue());
            }
        }
    }

    static Map<String, String> read(Path workingDir) {
        Path repoRoot = findRepoRoot(workingDir.toAbsolutePath().normalize());
        Path rootEnv = repoRoot.resolve(".env");
        Path backendEnv = repoRoot.resolve("backend").resolve(".env");

        Map<String, String> rootValues = loadFile(rootEnv);
        Map<String, String> backendValues = loadFile(backendEnv);
        assertNoConflicts(rootValues, backendValues);

        Map<String, String> values = new LinkedHashMap<>(rootValues);
        values.putAll(backendValues);
        return values;
    }

    private static Path findRepoRoot(Path workingDir) {
        Path current = workingDir;
        while (current != null) {
            Path backend = current.resolve("backend");
            if (Files.isRegularFile(backend.resolve("pom.xml"))
                    || (Files.isDirectory(backend)
                    && (Files.isRegularFile(backend.resolve(".env"))
                    || Files.isRegularFile(backend.resolve(".env.example"))))) {
                return current;
            }
            current = current.getParent();
        }
        // Fallback for a standalone backend directory without a parent marker.
        if (workingDir.getFileName() != null
                && "backend".equals(workingDir.getFileName().toString())
                && workingDir.getParent() != null) {
            return workingDir.getParent();
        }
        return workingDir;
    }

    private static void assertNoConflicts(Map<String, String> rootValues,
                                          Map<String, String> backendValues) {
        for (String key : SHARED_VARIABLES) {
            String rootValue = rootValues.get(key);
            String backendValue = backendValues.get(key);
            if (rootValue != null && backendValue != null && !rootValue.equals(backendValue)) {
                throw new IllegalStateException(
                        "Conflicting values for shared variable " + key
                                + " in .env and backend/.env");
            }
        }
    }

    private static Map<String, String> loadFile(Path path) {
        Map<String, String> values = new LinkedHashMap<>();
        if (!Files.isRegularFile(path)) {
            return values;
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException ex) {
            throw new UncheckedIOException("Unable to read local env file " + path, ex);
        }
        for (String name : properties.stringPropertyNames()) {
            String value = properties.getProperty(name);
            // Blank entries mean "use the application default", matching the
            // launchers. Setting an empty system property would otherwise
            // override Spring placeholders such as ${APP_ENCRYPTION_MASTER_KEY:default}.
            if (value != null && !value.isBlank()) {
                values.put(name, value);
            }
        }
        return values;
    }
}
