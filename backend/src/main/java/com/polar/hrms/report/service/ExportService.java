package com.polar.hrms.report.service;

import com.polar.hrms.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Shared CSV/XLSX export helper (GAP-M9-02). Callers must already enforce
 * authentication, permission, tenant and object scope. This helper enforces
 * the row cap, safe filenames and spreadsheet formula neutralisation.
 */
@Service
public class ExportService {

    public static final String FORMAT_CSV = "csv";
    public static final String FORMAT_XLSX = "xlsx";
    public static final int DEFAULT_MAX_ROWS = 10000;

    public record ExportFile(String filename, String contentType, byte[] body) {
    }

    public ExportFile export(
            String formatValue,
            String baseFilename,
            String sheetName,
            List<String> headers,
            List<List<?>> rows) {
        return export(formatValue, baseFilename, sheetName, headers, rows, DEFAULT_MAX_ROWS);
    }

    public ExportFile export(
            String formatValue,
            String baseFilename,
            String sheetName,
            List<String> headers,
            List<List<?>> rows,
            int maxRows) {
        String format = formatValue == null || formatValue.isBlank()
                ? FORMAT_CSV
                : formatValue.trim().toLowerCase(Locale.ROOT);
        if (!FORMAT_CSV.equals(format) && !FORMAT_XLSX.equals(format)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Export format must be csv or xlsx");
        }
        if (rows.size() > maxRows) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "EXPORT_TOO_LARGE",
                    "Export exceeds the maximum row limit of " + maxRows);
        }
        String safeBase = safeFilename(baseFilename);
        if (FORMAT_XLSX.equals(format)) {
            return new ExportFile(
                    safeBase + ".xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    xlsx(sheetName, headers, rows));
        }
        return new ExportFile(
                safeBase + ".csv",
                "text/csv;charset=UTF-8",
                csv(headers, rows));
    }

    public static String csvEscape(Object value) {
        String text = value == null ? "" : neutralizeFormula(value.toString());
        if (text.contains(",") || text.contains("\"") || text.contains("\n")
                || text.contains("\r")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }

    /**
     * Excel treats leading =, +, -, @, tab and newline as formula starts, even
     * inside quoted CSV cells. Prefix an apostrophe so the cell is plain text.
     */
    public static String neutralizeFormula(String value) {
        if (value == null || value.isEmpty()) {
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

    private byte[] csv(List<String> headers, List<List<?>> rows) {
        StringBuilder out = new StringBuilder();
        appendCsvRow(out, headers);
        for (List<?> row : rows) {
            appendCsvRow(out, row);
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private void appendCsvRow(StringBuilder out, List<?> values) {
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                out.append(',');
            }
            out.append(csvEscape(values.get(index)));
        }
        out.append('\n');
    }

    private byte[] xlsx(String sheetName, List<String> headers, List<List<?>> rows) {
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
                          <sheets><sheet name="%s" sheetId="1" r:id="rId1"/></sheets>
                        </workbook>
                        """.formatted(xmlEscape(safeSheetName(sheetName))));
                putEntry(zip, "xl/_rels/workbook.xml.rels", """
                        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                        </Relationships>
                        """);
                StringBuilder sheet = new StringBuilder();
                sheet.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
                sheet.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");
                sheet.append("<sheetData>");
                int rowNumber = 1;
                appendXlsxRow(sheet, rowNumber++, headers);
                for (List<?> row : rows) {
                    appendXlsxRow(sheet, rowNumber++, row);
                }
                sheet.append("</sheetData></worksheet>");
                putEntry(zip, "xl/worksheets/sheet1.xml", sheet.toString());
            }
            return output.toByteArray();
        } catch (IOException exception) {
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR, "EXPORT_FAILED",
                    "Unable to generate the XLSX export");
        }
    }

    private void appendXlsxRow(StringBuilder sheet, int rowNumber, List<?> values) {
        sheet.append("<row r=\"").append(rowNumber).append("\">");
        for (int index = 0; index < values.size(); index++) {
            String ref = columnLetters(index) + rowNumber;
            Object value = values.get(index);
            String text = value == null ? "" : neutralizeFormula(value.toString());
            sheet.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t>")
                    .append(xmlEscape(text))
                    .append("</t></is></c>");
        }
        sheet.append("</row>");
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
                .replace("\"", "&quot;");
    }

    private static String safeSheetName(String value) {
        String base = value == null || value.isBlank() ? "Report" : value.trim();
        base = base.replaceAll("[\\\\/?*\\[\\]:]", " ").trim();
        if (base.isEmpty()) {
            return "Report";
        }
        return base.length() > 31 ? base.substring(0, 31) : base;
    }

    private static String safeFilename(String value) {
        String base = value == null || value.isBlank() ? "export" : value.trim();
        base = base.replaceAll("[^A-Za-z0-9._-]", "-");
        if (base.isEmpty()) {
            return "export";
        }
        return base.length() > 80 ? base.substring(0, 80) : base;
    }
}
