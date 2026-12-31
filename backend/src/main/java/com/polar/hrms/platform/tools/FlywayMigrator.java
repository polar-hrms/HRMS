package com.polar.hrms.platform.tools;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.output.MigrateResult;
import org.flywaydb.core.api.output.RepairResult;

/**
 * Standalone Flyway entry point used by the developer launcher (menu option
 * "Run Database Migrations"). It applies pending migrations using the same
 * schema owner credentials and placeholders as the Spring Boot application,
 * then exits without starting the web server.
 *
 * <p>Pass {@code repair} after the launcher class to align the schema history
 * with edited migration files instead of migrating:</p>
 * <pre>
 * java -Dloader.main=com.polar.hrms.platform.tools.FlywayMigrator \
 *      -cp target/polar-hrms-*.jar \
 *      org.springframework.boot.loader.launch.PropertiesLauncher repair
 * </pre>
 */
public final class FlywayMigrator {

    private FlywayMigrator() {
    }

    public static void main(String[] args) {
        boolean repair = false;
        if (args.length > 0) {
            if (args.length != 1
                    || !("repair".equalsIgnoreCase(args[0])
                            || "--repair".equalsIgnoreCase(args[0]))) {
                System.err.println("[flyway] Usage: FlywayMigrator [repair]");
                System.exit(2);
            }
            repair = true;
        }

        String url = setting("DB_URL");
        String user = setting("DB_USERNAME");
        String password = setting("DB_PASSWORD");
        String runtimePassword = setting("APP_DB_RUNTIME_PASSWORD");

        if (!hasText(url) || !hasText(user) || !hasText(password)) {
            System.err.println("[flyway] DB_URL, DB_USERNAME and DB_PASSWORD are required.");
            System.exit(3);
        }
        if (!hasText(runtimePassword)) {
            System.err.println("[flyway] APP_DB_RUNTIME_PASSWORD is required (V6 creates the runtime role).");
            System.exit(3);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(url, user, password)
                    .locations("classpath:db/migration")
                    .placeholderPrefix("#{")
                    .placeholderSuffix("}")
                    .placeholders(java.util.Map.of("runtimePassword", runtimePassword))
                    .validateOnMigrate(true)
                    .load();

            if (repair) {
                RepairResult result = flyway.repair();
                System.out.println("[flyway] Repair actions: "
                        + (result.repairActions == null ? 0 : result.repairActions.size()));
                if (result.repairActions != null) {
                    for (String action : result.repairActions) {
                        System.out.println("[flyway] Repair: " + action);
                    }
                }
                System.out.println("[flyway] Schema history repaired; run migrations next.");
                return;
            }

            MigrateResult result = flyway.migrate();

            MigrationInfo current = flyway.info().current();
            String version = (current == null || current.getVersion() == null)
                    ? "none"
                    : current.getVersion().getVersion();

            System.out.println("[flyway] Migrations applied: " + result.migrationsExecuted);
            System.out.println("[flyway] Current schema version: " + version);

            if (!result.success) {
                System.err.println("[flyway] Migration run did not report success.");
                System.exit(1);
            }
        } catch (Exception ex) {
            System.err.println("[flyway] "
                    + (repair ? "Repair" : "Migration") + " failed: " + ex.getMessage());
            ex.printStackTrace(System.err);
            System.exit(1);
        }
    }

    private static String setting(String name) {
        String value = System.getProperty(name);
        return hasText(value) ? value : System.getenv(name);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
