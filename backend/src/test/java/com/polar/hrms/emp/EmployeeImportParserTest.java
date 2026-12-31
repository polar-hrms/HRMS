package com.polar.hrms.emp;

import com.polar.hrms.emp.service.EmployeeImportParser;
import com.polar.hrms.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * GAP-M4-01 parser hardening: CSV formula injection, XLSX limits and bounds.
 */
class EmployeeImportParserTest {

    private final EmployeeImportParser parser = new EmployeeImportParser();

    @Test
    void csvEscapeNeutralizesFormulaCells() {
        assertThat(EmployeeImportParser.csvEscape("=1+2")).isEqualTo("'=1+2");
        assertThat(EmployeeImportParser.csvEscape("+91")).isEqualTo("'+91");
        assertThat(EmployeeImportParser.csvEscape("-5")).isEqualTo("'-5");
        assertThat(EmployeeImportParser.csvEscape("@SUM")).isEqualTo("'@SUM");
        assertThat(EmployeeImportParser.csvEscape("  =HYPERLINK()"))
                .isEqualTo("'  =HYPERLINK()");
        assertThat(EmployeeImportParser.csvEscape("plain")).isEqualTo("plain");
        assertThat(EmployeeImportParser.csvEscape("a,b")).isEqualTo("\"a,b\"");
        assertThat(EmployeeImportParser.csvEscape("=a,b")).isEqualTo("\"'=a,b\"");
    }

    @Test
    void parsesValidInlineStringXlsxRows() throws Exception {
        byte[] xlsx = xlsxWithSheet("""
                <worksheet><sheetData>
                  <row r="1">
                    <c r="A1" t="inlineStr"><is><t>firstName</t></is></c>
                    <c r="B1" t="inlineStr"><is><t>lastName</t></is></c>
                    <c r="C1" t="inlineStr"><is><t>officialEmail</t></is></c>
                    <c r="D1" t="inlineStr"><is><t>dateOfJoining</t></is></c>
                  </row>
                  <row r="2">
                    <c r="A2" t="inlineStr"><is><t>Asha</t></is></c>
                    <c r="B2" t="inlineStr"><is><t>Rao</t></is></c>
                    <c r="C2" t="inlineStr"><is><t>asha@example.com</t></is></c>
                    <c r="D2"><v>46299</v></c>
                  </row>
                </sheetData></worksheet>
                """);

        EmployeeImportParser.ParsedImport parsed = parser.parse(new MockMultipartFile(
                "file", "employees.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx));
        assertThat(parsed.format()).isEqualTo("XLSX");
        assertThat(parsed.rows()).hasSize(1);
        assertThat(parsed.rows().get(0).values().get("firstName")).isEqualTo("Asha");
        assertThat(parsed.rows().get(0).values().get("dateOfJoining"))
                .isEqualTo("2026-10-04");
    }

    @Test
    void rejectsMalformedAndCorruptXlsx() throws Exception {
        assertThatThrownBy(() -> parser.parse(new MockMultipartFile(
                "file", "employees.xlsx", "application/octet-stream",
                "not-a-zip".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(BusinessException.class)
                .hasMessage("XLSX file has no worksheet");

        byte[] brokenXml = xlsxWithSheet("<worksheet><sheetData><row>");
        assertThatThrownBy(() -> parser.parse(new MockMultipartFile(
                "file", "employees.xlsx", "application/octet-stream", brokenXml)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Unable to read the import file");
    }

    @Test
    void rejectsOversizedUncompressedXlsxAndTooManyRows() throws Exception {
        StringBuilder huge = new StringBuilder("<worksheet><sheetData>");
        for (int index = 0; index < 1_200_000; index++) {
            huge.append("<row/>");
        }
        huge.append("</sheetData></worksheet>");
        byte[] bomb = xlsxWithSheet(huge.toString());
        assertThat(bomb.length).isLessThan(5 * 1024 * 1024);
        assertThatThrownBy(() -> parser.parse(new MockMultipartFile(
                "file", "employees.xlsx", "application/octet-stream", bomb)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("XLSX file is too large when uncompressed");

        StringBuilder manyRows = new StringBuilder("<worksheet><sheetData>");
        for (int index = 0; index < EmployeeImportParser.MAX_ROWS + 2; index++) {
            manyRows.append("<row r=\"").append(index + 1).append("\"/>");
        }
        manyRows.append("</sheetData></worksheet>");
        byte[] rows = xlsxWithSheet(manyRows.toString());
        assertThatThrownBy(() -> parser.parse(new MockMultipartFile(
                "file", "employees.xlsx", "application/octet-stream", rows)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Import supports at most 2000 rows");
    }

    @Test
    void rejectsFilesOverFiveMegabytes() {
        byte[] payload = new byte[5 * 1024 * 1024 + 1];
        assertThatThrownBy(() -> parser.parse(new MockMultipartFile(
                "file", "employees.csv", "text/csv", payload)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Import file exceeds the 5 MB limit");
    }

    @Test
    void templateCsvAndXlsxAreValid() {
        assertThat(new String(parser.templateCsv(), StandardCharsets.UTF_8))
                .startsWith("employeeCode,firstName,middleName,lastName");
        assertThat(parser.templateXlsx().length).isGreaterThan(100);
        BusinessException unsupported = org.assertj.core.api.Assertions
                .catchThrowableOfType(
                        () -> parser.parse(new MockMultipartFile(
                                "file", "employees.txt", "text/plain",
                                "x".getBytes(StandardCharsets.UTF_8))),
                        BusinessException.class);
        assertThat(unsupported.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private static byte[] xlsxWithSheet(String sheetXml) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            putEntry(zip, "xl/worksheets/sheet1.xml", sheetXml);
        }
        return output.toByteArray();
    }

    private static void putEntry(ZipOutputStream zip, String name, String content)
            throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
