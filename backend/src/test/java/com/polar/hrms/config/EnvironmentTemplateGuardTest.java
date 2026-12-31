package com.polar.hrms.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the environment templates against drift and accidental secrets:
 * every variable read by runtime code or scripts must be listed in its
 * template, every listed variable must be used, and no template may contain
 * a real-looking key or password.
 */
class EnvironmentTemplateGuardTest {

    private static final Pattern TEMPLATE_ENTRY = Pattern.compile(
            "^\\s*#?\\s*(?:export\\s+)?([A-Z][A-Z0-9_]*)\\s*=\\s*(.*)$");
    private static final Pattern YML_PLACEHOLDER = Pattern.compile(
            "\\$\\{([A-Z][A-Z0-9_]*)(?=[:}])");
    private static final Pattern JAVA_ENV_READ = Pattern.compile(
            "(?:getProperty|getenv)\\(\\s*\"([A-Z][A-Z0-9_]*)\"");
    private static final Pattern PS_ENV_READ = Pattern.compile(
            "Get-ProcessEnv\\s+'([A-Z][A-Z0-9_]*)'");
    private static final Pattern SH_BRACED_VAR = Pattern.compile(
            "\\$\\{([A-Z][A-Z0-9_]*)(?::[-=][^}]*)?\\}");
    private static final Pattern COMPOSE_VAR = Pattern.compile(
            "\\$\\{([A-Z][A-Z0-9_]*)(?::[-?=][^}]*)?\\}");
    private static final Pattern VITE_ENV_READ = Pattern.compile(
            "import\\.meta\\.env\\.(VITE_[A-Z0-9_]+)");

    private static final Pattern SECRET_VARIABLE_NAME = Pattern.compile(
            ".*(PASSWORD|PASSWD|SECRET|TOKEN|JWT|CREDENTIAL|PRIVATE_KEY|API_KEY|ACCESS_KEY|MASTER_KEY).*");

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

    // Derived by the database scripts from the shared variables; never stored.
    private static final Set<String> DERIVED_DATABASE_VARIABLES = Set.of(
            "PGPASSWORD",
            "PGPORT",
            "PGUSER");

    private static final List<Pattern> HARD_SECRET_PATTERNS = List.of(
            Pattern.compile("rzp_(?:live|test)_[A-Za-z0-9]{8,}"),
            Pattern.compile("AKIA[0-9A-Z]{16}"),
            Pattern.compile("ghp_[A-Za-z0-9]{20,}"),
            Pattern.compile("sk_(?:live|test)_[A-Za-z0-9]{10,}"),
            Pattern.compile("xox[bap]-[A-Za-z0-9-]{10,}"),
            Pattern.compile("AIza[0-9A-Za-z_-]{30,}"),
            Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----"),
            Pattern.compile("eyJ[A-Za-z0-9_-]{10,}\\.eyJ[A-Za-z0-9_-]{10,}")
    );

    @Test
    void backendTemplateListsExactlyTheBackendOnlyVariablesReadByBackendAndLauncher() throws IOException {
        Path root = repoRoot();
        Set<String> expected = new LinkedHashSet<>(backendCodeVariables(root));
        expected.removeAll(SHARED_VARIABLES);
        assertTemplateMatches(root.resolve("backend/.env.example"), expected);
    }

    @Test
    void databaseTemplateListsExactlyTheDatabaseOnlyVariablesReadByDatabaseTooling() throws IOException {
        Path root = repoRoot();
        Set<String> expected = new LinkedHashSet<>(databaseCodeVariables(root));
        expected.removeAll(SHARED_VARIABLES);
        expected.removeAll(DERIVED_DATABASE_VARIABLES);
        assertTemplateMatches(root.resolve("database/.env.example"), expected);
    }

    @Test
    void frontendTemplateListsExactlyTheViteVariablesReadByFrontendCode() throws IOException {
        Path root = repoRoot();
        Set<String> template = templateVariables(root.resolve("frontend/.env.example"));
        assertThat(template)
                .as("frontend/.env.example must contain only VITE_ variables")
                .allMatch(name -> name.startsWith("VITE_"));
        assertTemplateMatches(root.resolve("frontend/.env.example"), frontendCodeVariables(root));
    }

    @Test
    void rootTemplateListsExactlyTheSharedVariables() throws IOException {
        Path root = repoRoot();
        Set<String> template = templateVariables(root.resolve(".env.example"));
        assertThat(template)
                .as("root .env.example must list exactly the shared backend/database variables")
                .containsExactlyInAnyOrderElementsOf(SHARED_VARIABLES);
    }

    @Test
    void templatesDefineEachVariableInExactlyOneFile() throws IOException {
        Path root = repoRoot();
        Map<String, String> owners = new LinkedHashMap<>();
        for (String relative : List.of(".env.example", "backend/.env.example",
                "database/.env.example", "frontend/.env.example")) {
            for (String name : templateVariables(root.resolve(relative))) {
                assertThat(owners)
                        .as(name + " is listed in both " + owners.get(name) + " and " + relative)
                        .doesNotContainKey(name);
                owners.put(name, relative);
            }
        }
    }

    @Test
    void templatesContainNoDuplicatesAndNoRealLookingSecrets() throws IOException {
        Path root = repoRoot();
        for (String relative : List.of("backend/.env.example", "database/.env.example",
                "frontend/.env.example", ".env.example")) {
            Path template = root.resolve(relative);
            String content = Files.readString(template, StandardCharsets.UTF_8);
            List<String> names = new java.util.ArrayList<>();
            String[] lines = content.split("\\R");
            for (int index = 0; index < lines.length; index++) {
                Matcher entry = TEMPLATE_ENTRY.matcher(lines[index]);
                if (!entry.matches()) {
                    continue;
                }
                String name = entry.group(1);
                String value = stripValue(entry.group(2));
                names.add(name);
                if (SECRET_VARIABLE_NAME.matcher(name).matches() && !value.isEmpty()) {
                    assertThat(isAllowedPlaceholder(value))
                            .as(relative + " line " + (index + 1) + " has a non-placeholder value for "
                                    + name + " (value hidden)")
                            .isTrue();
                }
            }
            assertThat(names)
                    .as(relative + " must not list a variable twice")
                    .doesNotHaveDuplicates();
            for (Pattern pattern : HARD_SECRET_PATTERNS) {
                assertThat(pattern.matcher(content).find())
                        .as(relative + " must not contain a real-looking secret")
                        .isFalse();
            }
        }
    }

    private static void assertTemplateMatches(Path templatePath, Set<String> expected) throws IOException {
        Set<String> template = templateVariables(templatePath);
        Set<String> missing = new LinkedHashSet<>(expected);
        missing.removeAll(template);
        Set<String> unused = new LinkedHashSet<>(template);
        unused.removeAll(expected);
        assertThat(missing)
                .as(templatePath.getFileName() + " is missing variables read by code/scripts")
                .isEmpty();
        assertThat(unused)
                .as(templatePath.getFileName() + " lists variables that no code/script reads")
                .isEmpty();
    }

    private static Set<String> templateVariables(Path templatePath) throws IOException {
        Set<String> names = new LinkedHashSet<>();
        for (String line : Files.readAllLines(templatePath, StandardCharsets.UTF_8)) {
            Matcher matcher = TEMPLATE_ENTRY.matcher(line);
            if (matcher.matches()) {
                names.add(matcher.group(1));
            }
        }
        return names;
    }

    private static String stripValue(String raw) {
        String value = raw.trim();
        if (value.startsWith("\"") || value.startsWith("'")) {
            char quote = value.charAt(0);
            int end = value.lastIndexOf(quote);
            return end > 0 ? value.substring(1, end).trim() : value.substring(1).trim();
        }
        int comment = value.indexOf(" #");
        if (comment >= 0) {
            value = value.substring(0, comment).trim();
        }
        return value;
    }

    private static boolean isAllowedPlaceholder(String value) {
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return true;
        }
        if (normalized.startsWith("<") && normalized.endsWith(">")) {
            return true;
        }
        if (normalized.equals("change-me")
                || normalized.equals("change_me")
                || normalized.equals("changeme")
                || normalized.equals("replace-me")
                || normalized.equals("replace_me")
                || normalized.equals("your_secure_password_here")
                || normalized.equals("your_secure_password")
                || normalized.equals("example")
                || normalized.equals("placeholder")) {
            return true;
        }
        return normalized.startsWith("change-me")
                || normalized.startsWith("replace-me")
                || normalized.startsWith("your_secure")
                || normalized.contains("placeholder");
    }

    private static Set<String> backendCodeVariables(Path root) throws IOException {
        Set<String> names = new LinkedHashSet<>();
        Path resources = root.resolve("backend/src/main/resources");
        try (Stream<Path> files = Files.list(resources)) {
            for (Path file : files.filter(path -> {
                String name = path.getFileName().toString();
                return name.startsWith("application") && name.endsWith(".yml");
            }).toList()) {
                addMatches(names, Files.readString(file, StandardCharsets.UTF_8), YML_PLACEHOLDER);
            }
        }
        try (Stream<Path> files = Files.walk(root.resolve("backend/src/main/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                addMatches(names, Files.readString(file, StandardCharsets.UTF_8), JAVA_ENV_READ);
            }
        }
        Path launcher = root.resolve("scripts/polar-hrms-start.ps1");
        addMatches(names, Files.readString(launcher, StandardCharsets.UTF_8), PS_ENV_READ);
        // Spring profile selected by the launcher and deployment configuration.
        names.add("SPRING_PROFILES_ACTIVE");
        return names;
    }

    private static Set<String> databaseCodeVariables(Path root) throws IOException {
        Set<String> names = new LinkedHashSet<>();
        Path database = root.resolve("database");
        addMatches(names, Files.readString(database.resolve("docker-compose.yml"), StandardCharsets.UTF_8),
                COMPOSE_VAR);
        try (Stream<Path> files = Files.list(database)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".sh")).toList()) {
                addMatches(names, Files.readString(file, StandardCharsets.UTF_8), SH_BRACED_VAR);
            }
        }
        return names;
    }

    private static Set<String> frontendCodeVariables(Path root) throws IOException {
        Set<String> names = new LinkedHashSet<>();
        try (Stream<Path> files = Files.walk(root.resolve("frontend/src"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".ts")
                    || path.toString().endsWith(".tsx")
                    || path.toString().endsWith(".js")
                    || path.toString().endsWith(".jsx")).toList()) {
                addMatches(names, Files.readString(file, StandardCharsets.UTF_8), VITE_ENV_READ);
            }
        }
        return names;
    }

    private static void addMatches(Set<String> target, String content, Pattern pattern) {
        Matcher matcher = pattern.matcher(content);
        while (matcher.find()) {
            target.add(matcher.group(1));
        }
    }

    private static Path repoRoot() {
        Path current = Path.of("").toAbsolutePath().normalize();
        while (current != null) {
            if (Files.isDirectory(current.resolve(".git"))
                    && Files.isRegularFile(current.resolve("backend/.env.example"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Cannot locate repository root from " + Path.of("").toAbsolutePath());
    }
}
