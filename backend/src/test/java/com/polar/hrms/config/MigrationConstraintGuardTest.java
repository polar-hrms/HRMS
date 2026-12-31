package com.polar.hrms.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Recurrence guards for the GAP-M1-01 migration regression:
 *
 * <ul>
 *   <li>A migration must not remove an allowed value from a CHECK allowlist
 *       unless the migration is a documented historical exception.</li>
 *   <li>Every audit action the application emits must be allowed by the final
 *       {@code ck_audit_events_action} constraint.</li>
 * </ul>
 */
class MigrationConstraintGuardTest {

    private static final Pattern CONSTRAINT_CHECK = Pattern.compile(
            "(?i)\\bCONSTRAINT\\s+\"?([A-Za-z0-9_]+)\"?\\s+CHECK\\s*\\(");
    private static final Pattern DROP_CONSTRAINT = Pattern.compile(
            "(?i)\\bDROP\\s+CONSTRAINT\\s+(?:IF\\s+EXISTS\\s+)?\"?([A-Za-z0-9_]+)\"?");
    private static final Pattern IN_LIST = Pattern.compile("(?i)\\bIN\\s*\\(");
    private static final Pattern SQL_LITERAL = Pattern.compile("'((?:[^']|'')*)'");

    private static final Pattern AUDIT_CALL = Pattern.compile(
            "\\bauditService\\.(recordSystem|recordPlatformTenantEvent|recordAuthEvent|recordPlatformEvent|record)\\s*\\(");
    private static final Map<String, Integer> AUDIT_ACTION_ARG_INDEX = Map.of(
            "record", 0,
            "recordSystem", 1,
            "recordPlatformTenantEvent", 2,
            "recordAuthEvent", 2,
            "recordPlatformEvent", 1);
    private static final Pattern METHOD_HEADER_NAME = Pattern.compile(
            "([A-Za-z_$][A-Za-z0-9_$]*)\\s*$");
    private static final Set<String> CONTROL_KEYWORDS = Set.of(
            "if", "while", "for", "switch", "catch", "try", "synchronized", "do");

    /**
     * Intentional, documented historical replacements outside the V100+ bug:
     * V58 translates the Phase 11 two-value punch source vocabulary to the
     * Phase 13 vocabulary before replacing the checks; V72 replaces the enum
     * checks with the sys_punch_types FK plus null-pair checks. Both are below
     * V100 and must not be edited on this branch.
     */
    private static final Map<String, String> DOCUMENTED_EXCEPTIONS = Map.of(
            "V58/ck_att_records_check_in_source",
            "V58 updates SELF/HR to SELF_WEB/HR_MANUAL before replacing the source check",
            "V58/ck_att_records_check_out_source",
            "V58 updates SELF/HR to SELF_WEB/HR_MANUAL before replacing the source check",
            "V72/ck_att_records_check_in_source",
            "V72 replaces the source enum with the sys_punch_types FK and null-pair check",
            "V72/ck_att_records_check_out_source",
            "V72 replaces the source enum with the sys_punch_types FK and null-pair check",
            "V142/ck_audit_events_action",
            "The earlier applied V142 checksum omitted COMPLIANCE_REVIEW_SIGNED; "
                    + "V144 restores it as a forward fix without editing V142");

    @Test
    void migrationsDoNotRemoveAllowedConstraintValuesWithoutDocumentedException() throws IOException {
        ConstraintScan scan = scanMigrations();
        assertThat(scan.violations())
                .as("CHECK allowlist removals without a documented exception; "
                        + "a rebuilt allowlist must be a superset of its predecessor")
                .isEmpty();
    }

    @Test
    void everyApplicationAuditActionIsAllowedByLatestConstraint() throws IOException {
        ConstraintScan scan = scanMigrations();
        Set<String> allowed = scan.finalAllowlists().get("ck_audit_events_action");
        assertThat(allowed)
                .as("final ck_audit_events_action allowlist")
                .isNotNull()
                .contains(
                        "AUTH_MFA_ENROLLED",
                        "AUTH_MFA_VERIFIED",
                        "AUTH_MFA_DISABLED",
                        "AUTH_MFA_RESET",
                        "PRIVACY_NOTICE_ACCEPTED",
                        "EMPLOYEE_IMPORT_COMPLETED");

        Set<String> emitted = scanApplicationAuditActions();
        Set<String> missing = new TreeSet<>(emitted);
        missing.removeAll(allowed);
        assertThat(missing)
                .as("application audit actions emitted by main sources but absent from "
                        + "the final ck_audit_events_action constraint")
                .isEmpty();
        assertThat(emitted)
                .as("parsed application audit actions")
                .contains(
                        "AUTH_MFA_ENROLLED",
                        "AUTH_LOGIN_FAILED",
                        "BREACH_INCIDENT_CLOSED",
                        "TENANT_ACTIVATED",
                        "EMPLOYEE_BULK_UPDATED");
    }

    private static ConstraintScan scanMigrations() throws IOException {
        List<MigrationFile> migrations = migrationFiles();
        Map<String, Set<String>> currentAllowlists = new HashMap<>();
        Map<String, String> currentVersions = new HashMap<>();
        List<String> violations = new ArrayList<>();

        for (MigrationFile migration : migrations) {
            String sql = stripSqlComments(Files.readString(migration.path()));
            List<ConstraintEvent> events = new ArrayList<>();
            Matcher checks = CONSTRAINT_CHECK.matcher(sql);
            while (checks.find()) {
                int open = checks.end() - 1;
                int close = matchingParen(sql, open);
                String expression = sql.substring(open + 1, close);
                events.add(new ConstraintEvent(
                        checks.start(), false, checks.group(1), extractInLiterals(expression)));
            }
            Matcher drops = DROP_CONSTRAINT.matcher(sql);
            while (drops.find()) {
                events.add(new ConstraintEvent(drops.start(), true, drops.group(1), Set.of()));
            }
            events.sort(Comparator.comparingInt(ConstraintEvent::position));

            Map<String, Set<String>> droppedWithValues = new LinkedHashMap<>();
            for (ConstraintEvent event : events) {
                if (event.drop()) {
                    Set<String> previous = currentAllowlists.get(event.name());
                    if (previous != null && !previous.isEmpty()) {
                        droppedWithValues.put(event.name(), previous);
                    }
                    continue;
                }
                Set<String> previous = currentAllowlists.get(event.name());
                if (previous != null && !previous.isEmpty()) {
                    Set<String> lost = new TreeSet<>(previous);
                    lost.removeAll(event.values());
                    String key = "V" + migration.version() + "/" + event.name();
                    if (!lost.isEmpty() && !DOCUMENTED_EXCEPTIONS.containsKey(key)) {
                        violations.add(migration.version() + " " + event.name()
                                + " lost allowed values " + lost
                                + " (previous definition in " + currentVersions.get(event.name()) + ")");
                    }
                }
                currentAllowlists.put(event.name(), event.values());
                currentVersions.put(event.name(), migration.version());
                droppedWithValues.remove(event.name());
            }

            for (Map.Entry<String, Set<String>> dropped : droppedWithValues.entrySet()) {
                String key = "V" + migration.version() + "/" + dropped.getKey();
                if (!DOCUMENTED_EXCEPTIONS.containsKey(key)) {
                    violations.add(migration.version() + " dropped " + dropped.getKey()
                            + " without replacement; previously allowed " + dropped.getValue());
                }
            }
        }
        return new ConstraintScan(Map.copyOf(currentAllowlists), List.copyOf(violations));
    }

    private static Set<String> extractInLiterals(String expression) {
        Set<String> values = new LinkedHashSet<>();
        Matcher in = IN_LIST.matcher(expression);
        while (in.find()) {
            int open = in.end() - 1;
            int close = matchingParen(expression, open);
            String inner = expression.substring(open + 1, close);
            Matcher literal = SQL_LITERAL.matcher(inner);
            while (literal.find()) {
                values.add(literal.group(1).replace("''", "'"));
            }
        }
        return Set.copyOf(values);
    }

    private static Set<String> scanApplicationAuditActions() throws IOException {
        Path root = resolveDirectory("src/main/java", "backend/src/main/java");
        Set<String> actions = new TreeSet<>();
        List<String> unresolved = new ArrayList<>();

        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(path -> path.toString().endsWith(".java")).sorted().toList();
        }
        for (Path file : files) {
            String source = stripJavaComments(Files.readString(file));
            Matcher calls = AUDIT_CALL.matcher(source);
            while (calls.find()) {
                String method = calls.group(1);
                int actionIndex = AUDIT_ACTION_ARG_INDEX.get(method);
                int open = calls.end() - 1;
                int close = matchingParenJava(source, open);
                List<String> args = splitTopLevelArguments(source.substring(open + 1, close));
                String location = root.relativize(file) + ":" + lineNumber(source, calls.start())
                        + " " + method;
                if (actionIndex >= args.size()) {
                    unresolved.add(location + " has too few arguments");
                    continue;
                }
                String actionExpression = args.get(actionIndex);
                List<String> literals = extractActionStringLiterals(actionExpression);
                if (!literals.isEmpty()) {
                    actions.addAll(literals);
                    continue;
                }
                String identifier = actionExpression.trim();
                if (!identifier.matches("[A-Za-z_$][A-Za-z0-9_$]*")) {
                    unresolved.add(location + " action argument is not a literal or simple identifier: "
                            + actionExpression);
                    continue;
                }
                Set<String> resolved = resolveIdentifier(source, calls.start(), identifier);
                if (resolved.isEmpty()) {
                    unresolved.add(location + " could not resolve action variable '" + identifier + "'");
                } else {
                    actions.addAll(resolved);
                }
            }
        }
        assertThat(unresolved)
                .as("audit actions that could not be analysed statically; "
                        + "use a literal action string or extend the test scanner")
                .isEmpty();
        return actions;
    }

    private static Set<String> resolveIdentifier(String source, int callPosition, String identifier) {
        MethodBlock method = enclosingMethod(source, callPosition);
        if (method == null) {
            return Set.of();
        }
        Set<String> resolved = new TreeSet<>();

        Pattern assignment = Pattern.compile(
                "(?s)\\b" + Pattern.quote(identifier) + "\\s*=\\s*(.*?);");
        Matcher assignments = assignment.matcher(method.body());
        while (assignments.find()) {
            resolved.addAll(extractActionStringLiterals(assignments.group(1)));
        }
        if (!resolved.isEmpty()) {
            return resolved;
        }

        int parameterIndex = -1;
        for (int i = 0; i < method.parameters().size(); i++) {
            String parameter = method.parameters().get(i).trim();
            int space = parameter.lastIndexOf(' ');
            String name = space >= 0 ? parameter.substring(space + 1).trim() : parameter;
            if (name.equals(identifier)) {
                parameterIndex = i;
                break;
            }
        }
        if (parameterIndex < 0) {
            return Set.of();
        }

        Pattern calls = Pattern.compile("\\b" + Pattern.quote(method.name()) + "\\s*\\(");
        Matcher callMatcher = calls.matcher(source);
        while (callMatcher.find()) {
            int open = callMatcher.end() - 1;
            int close = matchingParenJava(source, open);
            List<String> args = splitTopLevelArguments(source.substring(open + 1, close));
            if (parameterIndex < args.size()) {
                resolved.addAll(extractActionStringLiterals(args.get(parameterIndex)));
            }
        }
        return resolved;
    }

    private static MethodBlock enclosingMethod(String source, int callPosition) {
        List<int[]> blocks = braceBlocks(source);
        blocks.sort(Comparator.comparingInt((int[] block) -> block[0]).reversed());
        for (int[] block : blocks) {
            int open = block[0];
            int close = block[1];
            if (!(open < callPosition && callPosition < close)) {
                continue;
            }
            int boundary = -1;
            for (char separator : new char[]{';', '{', '}'}) {
                boundary = Math.max(boundary, source.lastIndexOf(separator, open - 1));
            }
            String header = source.substring(boundary + 1, open).trim();
            int closeParen = header.lastIndexOf(')');
            if (closeParen < 0) {
                continue;
            }
            String tail = header.substring(closeParen + 1).trim();
            if (!tail.isEmpty() && !tail.startsWith("throws")) {
                continue;
            }
            int openParen = matchingOpenParen(header, closeParen);
            if (openParen < 0) {
                continue;
            }
            Matcher name = METHOD_HEADER_NAME.matcher(header.substring(0, openParen));
            if (!name.find() || CONTROL_KEYWORDS.contains(name.group(1))) {
                continue;
            }
            List<String> parameters = splitTopLevelArguments(
                    header.substring(openParen + 1, closeParen));
            return new MethodBlock(name.group(1), parameters, source.substring(open + 1, close));
        }
        return null;
    }

    private static List<int[]> braceBlocks(String source) {
        Deque<Integer> openBraces = new ArrayDeque<>();
        List<int[]> blocks = new ArrayList<>();
        char quote = 0;
        boolean escaped = true;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if (quote != 0) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '{') {
                openBraces.push(i);
            } else if (c == '}' && !openBraces.isEmpty()) {
                blocks.add(new int[]{openBraces.pop(), i});
            }
        }
        return blocks;
    }

    private static int matchingOpenParen(String text, int closePosition) {
        Deque<Integer> stack = new ArrayDeque<>();
        char quote = 0;
        boolean escaped = false;
        for (int i = 0; i <= closePosition; i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '(') {
                stack.push(i);
            } else if (c == ')') {
                if (stack.isEmpty()) {
                    return -1;
                }
                int open = stack.pop();
                if (i == closePosition) {
                    return open;
                }
            }
        }
        return -1;
    }

    private static List<String> splitTopLevelArguments(String text) {
        List<String> args = new ArrayList<>();
        int depth = 0;
        int start = 0;
        char quote = 0;
        boolean escaped = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '(' || c == '[' || c == '{') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}') {
                depth--;
            } else if (c == ',' && depth == 0) {
                args.add(text.substring(start, i).trim());
                start = i + 1;
            }
        }
        String last = text.substring(start).trim();
        if (!last.isEmpty() || !args.isEmpty()) {
            args.add(last);
        }
        return args;
    }

    /**
     * Extracts the action values produced by a literal or a ternary expression.
     * A ternary condition is ignored so state comparisons such as
     * {@code "CLOSED".equals(status) ? "BREACH_INCIDENT_CLOSED" : ...} do not
     * get mistaken for emitted audit actions.
     */
    private static List<String> extractActionStringLiterals(String expression) {
        int question = topLevelQuestionMark(expression);
        if (question < 0) {
            return extractJavaStringLiterals(expression);
        }
        int colon = matchingTernaryColon(expression, question + 1);
        if (colon < 0) {
            return extractJavaStringLiterals(expression);
        }
        List<String> values = new ArrayList<>();
        values.addAll(extractActionStringLiterals(expression.substring(question + 1, colon)));
        values.addAll(extractActionStringLiterals(expression.substring(colon + 1)));
        return values;
    }

    private static int topLevelQuestionMark(String expression) {
        int depth = 0;
        char quote = 0;
        for (int i = 0; i < expression.length(); i++) {
            char c = expression.charAt(i);
            if (quote != 0) {
                if (c == '\\' && i + 1 < expression.length()) {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '(' || c == '[' || c == '{') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}') {
                depth--;
            } else if (c == '?' && depth == 0) {
                return i;
            }
        }
        return -1;
    }

    private static int matchingTernaryColon(String expression, int fromIndex) {
        int depth = 0;
        int nestedQuestions = 0;
        char quote = 0;
        for (int i = fromIndex; i < expression.length(); i++) {
            char c = expression.charAt(i);
            if (quote != 0) {
                if (c == '\\' && i + 1 < expression.length()) {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '(' || c == '[' || c == '{') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}') {
                depth--;
            } else if (depth == 0 && c == '?') {
                nestedQuestions++;
            } else if (depth == 0 && c == ':') {
                if (nestedQuestions == 0) {
                    return i;
                }
                nestedQuestions--;
            }
        }
        return -1;
    }

    private static List<String> extractJavaStringLiterals(String text) {
        List<String> literals = new ArrayList<>();
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '\'') {
                i++;
                while (i < text.length()) {
                    char inner = text.charAt(i);
                    if (inner == '\\') {
                        i += 2;
                    } else if (inner == '\'') {
                        i++;
                        break;
                    } else {
                        i++;
                    }
                }
                continue;
            }
            if (c != '"') {
                i++;
                continue;
            }
            StringBuilder value = new StringBuilder();
            i++;
            while (i < text.length()) {
                char inner = text.charAt(i);
                if (inner == '\\' && i + 1 < text.length()) {
                    char escaped = text.charAt(i + 1);
                    switch (escaped) {
                        case 'n' -> value.append('\n');
                        case 'r' -> value.append('\r');
                        case 't' -> value.append('\t');
                        case 'b' -> value.append('\b');
                        case 'f' -> value.append('\f');
                        case '"' -> value.append('"');
                        case '\\' -> value.append('\\');
                        default -> value.append(escaped);
                    }
                    i += 2;
                } else if (inner == '"') {
                    i++;
                    break;
                } else {
                    value.append(inner);
                    i++;
                }
            }
            literals.add(value.toString());
        }
        return literals;
    }

    private static String stripSqlComments(String sql) {
        StringBuilder out = new StringBuilder(sql.length());
        int i = 0;
        char quote = 0;
        while (i < sql.length()) {
            char c = sql.charAt(i);
            char next = i + 1 < sql.length() ? sql.charAt(i + 1) : '\0';
            if (quote != 0) {
                out.append(c);
                if (c == quote) {
                    if (next == quote) {
                        out.append(next);
                        i += 2;
                        continue;
                    }
                    quote = 0;
                }
                i++;
            } else if (c == '\'' || c == '"') {
                quote = c;
                out.append(c);
                i++;
            } else if (c == '-' && next == '-') {
                while (i < sql.length() && sql.charAt(i) != '\n') {
                    i++;
                }
            } else if (c == '/' && next == '*') {
                i += 2;
                while (i + 1 < sql.length()
                        && !(sql.charAt(i) == '*' && sql.charAt(i + 1) == '/')) {
                    if (sql.charAt(i) == '\n') {
                        out.append('\n');
                    }
                    i++;
                }
                i += 2;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    private static String stripJavaComments(String java) {
        StringBuilder out = new StringBuilder(java.length());
        int i = 0;
        char quote = 0;
        while (i < java.length()) {
            char c = java.charAt(i);
            char next = i + 1 < java.length() ? java.charAt(i + 1) : '\0';
            if (quote != 0) {
                out.append(c);
                if (c == '\\' && i + 1 < java.length()) {
                    out.append(next);
                    i += 2;
                    continue;
                }
                if (c == quote) {
                    quote = 0;
                }
                i++;
            } else if (c == '"' || c == '\'') {
                quote = c;
                out.append(c);
                i++;
            } else if (c == '/' && next == '/') {
                while (i < java.length() && java.charAt(i) != '\n') {
                    i++;
                }
            } else if (c == '/' && next == '*') {
                i += 2;
                while (i + 1 < java.length()
                        && !(java.charAt(i) == '*' && java.charAt(i + 1) == '/')) {
                    if (java.charAt(i) == '\n') {
                        out.append('\n');
                    }
                    i++;
                }
                i += 2;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    private static int matchingParen(String text, int openPosition) {
        int depth = 0;
        char quote = 0;
        for (int i = openPosition; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    if (i + 1 < text.length() && text.charAt(i + 1) == quote) {
                        i++;
                    } else {
                        quote = 0;
                    }
                }
                continue;
            }
            if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        throw new IllegalArgumentException("Unbalanced parentheses at index " + openPosition);
    }

    private static int matchingParenJava(String text, int openPosition) {
        int depth = 0;
        char quote = 0;
        boolean escaped = false;
        for (int i = openPosition; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        throw new IllegalArgumentException("Unbalanced parentheses at index " + openPosition);
    }

    private static int lineNumber(String source, int position) {
        int line = 1;
        for (int i = 0; i < position; i++) {
            if (source.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    private static List<MigrationFile> migrationFiles() throws IOException {
        Path directory = resolveDirectory(
                "src/main/resources/db/migration",
                "backend/src/main/resources/db/migration");
        List<Path> paths;
        try (Stream<Path> list = Files.list(directory)) {
            paths = list.filter(path -> path.getFileName().toString()
                            .matches("V[0-9.]+__.*\\.sql"))
                    .toList();
        }
        List<MigrationFile> migrations = new ArrayList<>();
        for (Path path : paths) {
            String fileName = path.getFileName().toString();
            String version = fileName.substring(1, fileName.indexOf("__"));
            migrations.add(new MigrationFile(version, path));
        }
        migrations.sort(Comparator.comparing(
                MigrationFile::version, Comparator.comparing(BigDecimal::new)));
        return migrations;
    }

    private static Path resolveDirectory(String... candidates) {
        for (String candidate : candidates) {
            Path path = Path.of(candidate);
            if (Files.isDirectory(path)) {
                return path;
            }
        }
        throw new IllegalStateException("Could not locate directory: " + String.join(" or ", candidates));
    }

    private record MigrationFile(String version, Path path) {
    }

    private record ConstraintEvent(int position, boolean drop, String name, Set<String> values) {
    }

    private record ConstraintScan(
            Map<String, Set<String>> finalAllowlists,
            List<String> violations) {
    }

    private record MethodBlock(String name, List<String> parameters, String body) {
    }
}
