package com.polar.hrms.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Current migration-head references in the release and operations docs must
 * agree with the latest Flyway migration file. Historical notes are not
 * scanned; only the current-state sentences listed in RULES are checked.
 */
class MigrationHeadDocsTest {

    private static final Pattern MIGRATION_FILE =
            Pattern.compile("^V(\\d+(?:\\.\\d+)?)__.*\\.sql$");
    private static final String VERSION = "(\\d+(?:\\.\\d+)?)";

    private record Rule(String doc, String description, Pattern pattern) {
    }

    private static final List<Rule> RULES = List.of(
            new Rule("RELEASE_CHECKLIST.md",
                    "applies all migrations V1–V<latest>",
                    Pattern.compile("all migrations V1\\s*[–-]\\s*V" + VERSION)),
            new Rule("RELEASE_CHECKLIST.md",
                    "flyway_schema_history shows V<latest> as the latest successful version",
                    Pattern.compile("shows\\s+\\*{0,2}V" + VERSION + "\\*{0,2}\\s+as the latest successful")),
            new Rule("docs/API_DESIGN.md",
                    "Migration head V<latest>",
                    Pattern.compile("(?i)Migration head\\s*V" + VERSION)),
            new Rule("docs/ARCHITECTURE.md",
                    "reapply V1–V<latest>",
                    Pattern.compile("reapply V1\\s*[–-]\\s*V" + VERSION)),
            new Rule("docs/DEPLOYMENT.md",
                    "Migrations V1–V<latest> must apply",
                    Pattern.compile("Migrations V1\\s*[–-]\\s*V" + VERSION + " must apply")),
            new Rule("docs/DEPLOYMENT.md",
                    "flyway_schema_history shows V<latest> as the latest successful version",
                    Pattern.compile("shows\\s+V" + VERSION + "\\s+as the latest successful")),
            new Rule("docs/MASTER_DEVELOPMENT.md",
                    "latest migration **V<latest>**",
                    Pattern.compile("(?is)latest migration\\s*\\*{0,2}V" + VERSION)),
            new Rule("docs/MASTER_ROADMAP.md",
                    "Migrations table row V1–V<latest>",
                    Pattern.compile("\\|\\s*Migrations\\s*\\|\\s*V1\\s*[–-]\\s*V" + VERSION + "\\s*\\|")),
            new Rule("docs/MASTER_ROADMAP.md",
                    "Gap remediation migration range V84–V<latest>",
                    Pattern.compile("(?i)Gap remediation[^\\n]*V84\\s*[–-]\\s*V" + VERSION)),
            new Rule("docs/OPERATIONS.md",
                    "current head is V<latest>",
                    Pattern.compile("(?i)current head is\\s*V" + VERSION)),
            new Rule("docs/OPERATIONS.md",
                    "current chain V1–V<latest>",
                    Pattern.compile("current chain V1\\s*[–-]\\s*V" + VERSION)),
            new Rule("docs/OPERATIONS.md",
                    "job constraint latest updated by V<latest>",
                    Pattern.compile("(?is)latest\\s+updated by\\s*V" + VERSION)));

    @Test
    void currentMigrationHeadDocsMatchLatestMigration() throws IOException {
        Path root = repoRoot();
        Path migrationDir = root.resolve("backend/src/main/resources/db/migration");

        String latestVersion = latestMigrationVersion(migrationDir);
        List<String> failures = new ArrayList<>();

        for (Rule rule : RULES) {
            String content = read(root.resolve(rule.doc()));
            Matcher matcher = rule.pattern().matcher(content);
            if (!matcher.find()) {
                failures.add(rule.doc() + " has no current-head reference for: " + rule.description());
                continue;
            }
            do {
                if (!matcher.group(1).equals(latestVersion)) {
                    failures.add(rule.doc() + " states V" + matcher.group(1)
                            + " where the latest migration is V" + latestVersion
                            + " (" + rule.description() + ")");
                }
            } while (matcher.find());
        }

        String releaseChecklist = read(root.resolve("RELEASE_CHECKLIST.md"));
        for (String version : migrationVersionsFrom(migrationDir, "123")) {
            if (!releaseChecklist.contains("V" + version)) {
                failures.add("RELEASE_CHECKLIST.md does not describe migration V" + version);
            }
        }

        String databaseDesign = read(root.resolve("docs/DATABASE_DESIGN.md"));
        if (!databaseDesign.contains("### V" + latestVersion + " ")) {
            failures.add("docs/DATABASE_DESIGN.md has no section for latest migration V" + latestVersion);
        }

        assertThat(failures)
                .as("docs that disagree with latest migration V%s", latestVersion)
                .isEmpty();
    }

    private static String latestMigrationVersion(Path migrationDir) throws IOException {
        BigDecimal latest = null;
        String latestRaw = null;
        try (var paths = Files.list(migrationDir)) {
            for (Path path : paths.toList()) {
                Matcher matcher = MIGRATION_FILE.matcher(path.getFileName().toString());
                if (!matcher.matches()) {
                    continue;
                }
                BigDecimal version = new BigDecimal(matcher.group(1));
                if (latest == null || version.compareTo(latest) > 0) {
                    latest = version;
                    latestRaw = matcher.group(1);
                }
            }
        }
        assertThat(latestRaw).as("latest migration file in %s", migrationDir).isNotNull();
        return latestRaw;
    }

    private static List<String> migrationVersionsFrom(Path migrationDir, String firstVersion)
            throws IOException {
        BigDecimal first = new BigDecimal(firstVersion);
        List<String> versions = new ArrayList<>();
        try (var paths = Files.list(migrationDir)) {
            for (Path path : paths.toList()) {
                Matcher matcher = MIGRATION_FILE.matcher(path.getFileName().toString());
                if (!matcher.matches()) {
                    continue;
                }
                if (new BigDecimal(matcher.group(1)).compareTo(first) >= 0) {
                    versions.add(matcher.group(1));
                }
            }
        }
        versions.sort((left, right) -> new BigDecimal(left).compareTo(new BigDecimal(right)));
        return versions;
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static Path repoRoot() {
        Path current = Paths.get("").toAbsolutePath();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("RELEASE_CHECKLIST.md"))
                    && Files.isDirectory(current.resolve("backend/src/main/resources/db/migration"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Cannot find repository root from " + Paths.get("").toAbsolutePath());
    }
}
