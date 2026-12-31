package com.polar.hrms.emp.service;

import com.polar.hrms.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Parses the employee import template in CSV or XLSX form and returns rows
 * keyed by the canonical template column name.
 */
@Component
public class EmployeeImportParser {

    public static final List<String> TEMPLATE_COLUMNS = List.of(
            "employeeCode", "firstName", "middleName", "lastName", "dateOfBirth",
            "gender", "personalEmail", "officialEmail", "contactNumber",
            "dateOfJoining", "departmentId", "designationId", "reportingManagerId",
            "employmentTypeId", "workLocationId", "qualification",
            "workExperienceYears", "employeeCategoryId");

    public static final Set<String> REQUIRED_COLUMNS = Set.of(
            "firstName", "lastName", "officialEmail", "dateOfJoining");

    public static final int MAX_ROWS = 2000;
    private static final long MAX_FILE_BYTES = 5L * 1024 * 1024;
    private static final int MAX_ZIP_ENTRIES = 64;
    private static final long MAX_ENTRY_BYTES = 6L * 1024 * 1024;
    private static final long MAX_TOTAL_UNCOMPRESSED_BYTES = 10L * 1024 * 1024;
    private static final int MAX_COLUMNS = 100;

    private static final Map<String, String> CANONICAL_BY_LOWER = buildCanonicalMap();

    public record ParsedRow(int rowNumber, Map<String, String> values) {
    }

    public record ParsedImport(String fileName, String format, List<ParsedRow> rows) {
    }

    public ParsedImport parse(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw validationError("Import file is required");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw validationError("Import file exceeds the 5 MB limit");
        }
        String fileName = file.getOriginalFilename() == null
                ? "employees.csv"
                : file.getOriginalFilename().replace('\\', '/');
        int slash = fileName.lastIndexOf('/');
        if (slash >= 0) {
            fileName = fileName.substring(slash + 1);
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        String format;
        if (lower.endsWith(".csv")) {
            format = "CSV";
        } else if (lower.endsWith(".xlsx")) {
            format = "XLSX";
        } else {
            throw validationError("Only CSV and XLSX files are supported");
        }

        try {
            byte[] bytes = file.getBytes();
            List<List<String>> records = "CSV".equals(format)
                    ? parseCsv(new String(bytes, StandardCharsets.UTF_8))
                    : parseXlsx(bytes);
            return new ParsedImport(fileName, format, buildRows(records));
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw validationError("Unable to read the import file");
        }
    }

    public byte[] templateCsv() {
        return (String.join(",", TEMPLATE_COLUMNS) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    public byte[] templateXlsx() {
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
                putEntry(zip, "[Content_Types].xml", """
                        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                          <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                          <Default Extension="xml" ContentType="application/xml"/>
                          <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                          <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                        </Types>
                        """);
                putEntry(zip, "_rels/.rels", """
                        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                        </Relationships>
                        """);
                putEntry(zip, "xl/workbook.xml", """
                        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                        <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                                  xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                          <sheets><sheet name="Employees" sheetId="1" r:id="rId1"/></sheets>
                        </workbook>
                        """);
                putEntry(zip, "xl/_rels/workbook.xml.rels", """
                        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                        </Relationships>
                        """);
                StringBuilder cells = new StringBuilder();
                for (int index = 0; index < TEMPLATE_COLUMNS.size(); index++) {
                    String ref = columnLetters(index) + "1";
                    cells.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t>")
                            .append(xmlEscape(TEMPLATE_COLUMNS.get(index)))
                            .append("</t></is></c>");
                }
                putEntry(zip, "xl/worksheets/sheet1.xml", """
                        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                        <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                          <sheetData><row r="1">%s</row></sheetData>
                        </worksheet>
                        """.formatted(cells));
            }
            return output.toByteArray();
        } catch (IOException exception) {
            throw new BusinessException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "IMPORT_TEMPLATE_FAILED",
                    "Unable to generate the XLSX template");
        }
    }

    private List<ParsedRow> buildRows(List<List<String>> records) {
        if (records.isEmpty()) {
            throw validationError("Import file is empty");
        }
        List<String> header = records.get(0);
        Map<String, Integer> headerIndex = new LinkedHashMap<>();
        List<String> missing = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        for (int index = 0; index < header.size(); index++) {
            String raw = header.get(index) == null ? "" : header.get(index).trim();
            if (raw.isEmpty()) {
                continue;
            }
            String canonical = CANONICAL_BY_LOWER.get(raw.toLowerCase(Locale.ROOT));
            if (canonical == null) {
                unknown.add(raw);
            } else if (headerIndex.containsKey(canonical)) {
                throw validationError("Duplicate import column: " + canonical);
            } else {
                headerIndex.put(canonical, index);
            }
        }
        for (String required : REQUIRED_COLUMNS) {
            if (!headerIndex.containsKey(required)) {
                missing.add(required);
            }
        }
        if (!missing.isEmpty()) {
            throw validationError(
                    "Template is missing required columns: " + String.join(", ", missing));
        }
        if (!unknown.isEmpty()) {
            throw validationError(
                    "Template contains unknown columns: " + String.join(", ", unknown));
        }

        List<ParsedRow> rows = new ArrayList<>();
        for (int recordIndex = 1; recordIndex < records.size(); recordIndex++) {
            List<String> record = records.get(recordIndex);
            boolean blank = true;
            for (String value : record) {
                if (value != null && !value.isBlank()) {
                    blank = false;
                    break;
                }
            }
            if (blank) {
                continue;
            }
            if (rows.size() >= MAX_ROWS) {
                throw validationError("Import supports at most " + MAX_ROWS + " rows");
            }
            Map<String, String> values = new LinkedHashMap<>();
            for (String column : TEMPLATE_COLUMNS) {
                Integer index = headerIndex.get(column);
                String value = index == null || index >= record.size() ? null : record.get(index);
                value = value == null ? null : value.trim();
                if ("dateOfBirth".equals(column) || "dateOfJoining".equals(column)) {
                    value = normalizeExcelDate(value);
                }
                values.put(column, value);
            }
            rows.add(new ParsedRow(recordIndex + 1, values));
        }
        if (rows.isEmpty()) {
            throw validationError("Import file has no employee rows");
        }
        return rows;
    }

    private String normalizeExcelDate(String value) {
        if (value == null || value.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
            return value;
        }
        if (value.matches("^\\d{5}(\\.\\d+)?$")) {
            try {
                long serial = (long) Double.parseDouble(value);
                return LocalDate.of(1899, 12, 30).plusDays(serial).toString();
            } catch (RuntimeException ignored) {
                return value;
            }
        }
        return value;
    }

    private List<List<String>> parseCsv(String text) {
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
            text = text.substring(1);
        }
        List<List<String>> records = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        for (int index = 0; index < text.length(); index++) {
            char current = text.charAt(index);
            if (inQuotes) {
                if (current == '"') {
                    if (index + 1 < text.length() && text.charAt(index + 1) == '"') {
                        field.append('"');
                        index++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(current);
                }
                continue;
            }
            if (current == '"' && field.length() == 0) {
                inQuotes = true;
            } else if (current == ',') {
                row.add(field.toString());
                field.setLength(0);
            } else if (current == '\n' || current == '\r') {
                if (current == '\r' && index + 1 < text.length() && text.charAt(index + 1) == '\n') {
                    index++;
                }
                row.add(field.toString());
                field.setLength(0);
                records.add(row);
                row = new ArrayList<>();
            } else {
                field.append(current);
            }
        }
        if (field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString());
            records.add(row);
        }
        return records;
    }

    private List<List<String>> parseXlsx(byte[] bytes) throws Exception {
        Map<String, byte[]> entries = new HashMap<>();
        int entryCount = 0;
        long totalBytes = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                if (++entryCount > MAX_ZIP_ENTRIES) {
                    throw validationError("XLSX file has too many entries");
                }
                byte[] content = readZipEntryBounded(zip, MAX_ENTRY_BYTES);
                totalBytes += content.length;
                if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                    throw validationError("XLSX file is too large when uncompressed");
                }
                entries.put(entry.getName(), content);
            }
        }
        byte[] sheetBytes = null;
        String sheetName = null;
        for (String name : entries.keySet()) {
            if (name.matches("xl/worksheets/sheet\\d+\\.xml")) {
                sheetBytes = entries.get(name);
                sheetName = name;
                break;
            }
        }
        if (sheetBytes == null) {
            throw validationError("XLSX file has no worksheet");
        }
        List<String> sharedStrings = new ArrayList<>();
        if (entries.containsKey("xl/sharedStrings.xml")) {
            Document shared = parseXml(entries.get("xl/sharedStrings.xml"));
            NodeList items = shared.getElementsByTagName("si");
            for (int index = 0; index < items.getLength(); index++) {
                sharedStrings.add(items.item(index).getTextContent());
            }
        }
        if (sheetBytes == null || sheetName == null) {
            throw validationError("XLSX file has no worksheet");
        }
        Document sheet = parseXml(sheetBytes);
        NodeList rowNodes = sheet.getElementsByTagName("row");
        if (rowNodes.getLength() > MAX_ROWS + 1) {
            throw validationError("Import supports at most " + MAX_ROWS + " rows");
        }
        List<List<String>> records = new ArrayList<>();
        for (int rowIndex = 0; rowIndex < rowNodes.getLength(); rowIndex++) {
            Element rowElement = (Element) rowNodes.item(rowIndex);
            NodeList cells = rowElement.getElementsByTagName("c");
            Map<Integer, String> cellValues = new HashMap<>();
            int maxColumn = -1;
            for (int cellIndex = 0; cellIndex < cells.getLength(); cellIndex++) {
                Element cell = (Element) cells.item(cellIndex);
                int column = columnIndex(cell.getAttribute("r"));
                if (column < 0) {
                    column = cellIndex;
                }
                String type = cell.getAttribute("t");
                String value;
                if ("inlineStr".equals(type)) {
                    NodeList texts = cell.getElementsByTagName("t");
                    value = texts.getLength() > 0 ? texts.item(0).getTextContent() : "";
                } else {
                    NodeList values = cell.getElementsByTagName("v");
                    value = values.getLength() > 0 ? values.item(0).getTextContent() : "";
                    if ("s".equals(type) && !value.isBlank()) {
                        int sharedIndex = Integer.parseInt(value.trim());
                        value = sharedIndex >= 0 && sharedIndex < sharedStrings.size()
                                ? sharedStrings.get(sharedIndex)
                                : "";
                    } else if ("b".equals(type)) {
                        value = "1".equals(value) ? "TRUE" : "FALSE";
                    }
                }
                if (column >= MAX_COLUMNS) {
                    throw validationError("XLSX file has too many columns");
                }
                cellValues.put(column, value);
                maxColumn = Math.max(maxColumn, column);
            }
            List<String> record = new ArrayList<>();
            for (int column = 0; column <= maxColumn; column++) {
                record.add(cellValues.getOrDefault(column, ""));
            }
            records.add(record);
        }
        return records;
    }

    private byte[] readZipEntryBounded(ZipInputStream zip, long limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        long total = 0;
        int read;
        while ((read = zip.read(buffer)) != -1) {
            total += read;
            if (total > limit) {
                throw validationError("XLSX file is too large when uncompressed");
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private Document parseXml(byte[] bytes) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        factory.setNamespaceAware(false);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
    }

    private int columnIndex(String ref) {
        if (ref == null || ref.isBlank()) {
            return -1;
        }
        int column = 0;
        for (int index = 0; index < ref.length(); index++) {
            char ch = ref.charAt(index);
            if (ch >= 'A' && ch <= 'Z') {
                column = column * 26 + (ch - 'A' + 1);
            } else if (ch >= 'a' && ch <= 'z') {
                column = column * 26 + (ch - 'a' + 1);
            } else {
                break;
            }
        }
        return column - 1;
    }

    private static String columnLetters(int zeroBasedIndex) {
        StringBuilder letters = new StringBuilder();
        int value = zeroBasedIndex + 1;
        while (value > 0) {
            int remainder = (value - 1) % 26;
            letters.insert(0, (char) ('A' + remainder));
            value = (value - 1) / 26;
        }
        return letters.toString();
    }

    private static void putEntry(ZipOutputStream zip, String name, String content)
            throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String xmlEscape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    public static String csvEscape(String value) {
        if (value == null) {
            return "";
        }
        // CSV formula injection guard: Excel treats these leading characters
        // as the start of a formula even inside a quoted cell.
        String safe = neutralizeFormula(value);
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\n")
                || safe.contains("\r")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }

    private static String neutralizeFormula(String value) {
        if (value.isEmpty()) {
            return value;
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@'
                || first == '\t' || first == '\r' || first == '\n') {
            return "'" + value;
        }
        if (Character.isWhitespace(first)) {
            int index = 0;
            while (index < value.length() && Character.isWhitespace(value.charAt(index))) {
                index++;
            }
            if (index < value.length()) {
                char next = value.charAt(index);
                if (next == '=' || next == '+' || next == '-' || next == '@') {
                    return "'" + value;
                }
            }
        }
        return value;
    }

    private static Map<String, String> buildCanonicalMap() {
        Map<String, String> map = new HashMap<>();
        for (String column : TEMPLATE_COLUMNS) {
            map.put(column.toLowerCase(Locale.ROOT), column);
        }
        return map;
    }

    private BusinessException validationError(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
