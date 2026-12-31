package com.polar.hrms.report;

import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.report.service.ExportService;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExportServiceTest {

    private final ExportService exportService = new ExportService();

    @Test
    void csvNeutralisesSpreadsheetFormulasAndQuotesCells() {
        ExportService.ExportFile file = exportService.export(
                "csv",
                "report name/../x",
                "Report",
                List.of("name", "note"),
                List.of(
                        List.of("=SUM(A1:A2)", "normal, value"),
                        List.of("+cmd|' /C calc'!A0", "@evil"),
                        List.of("-1+1", "=HYPERLINK(\"http://x\")")));
        assertThat(file.filename()).isEqualTo("report-name-..-x.csv");
        String csv = new String(file.body(), StandardCharsets.UTF_8);
        assertThat(csv).contains("'=SUM(A1:A2)");
        assertThat(csv).contains("'+cmd|' /C calc'!A0");
        assertThat(csv).contains("'-1+1");
        assertThat(csv).contains("'=HYPERLINK");
        assertThat(csv).contains("\"normal, value\"");
    }

    @Test
    void xlsxIsGeneratedWithPlainInlineStringsAndFormulaGuard() throws Exception {
        ExportService.ExportFile file = exportService.export(
                "xlsx", "report", "Main", List.of("name"),
                List.of(List.of("=1+1")));
        assertThat(file.contentType()).contains("spreadsheetml");
        assertThat(file.filename()).isEqualTo("report.xlsx");
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(
                new java.io.ByteArrayInputStream(file.body()))) {
            String sheet = null;
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if ("xl/worksheets/sheet1.xml".equals(entry.getName())) {
                    sheet = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
            assertThat(sheet).isNotNull();
            assertThat(sheet).contains("t=\"inlineStr\"");
            assertThat(sheet).contains("'=1+1");
        }
    }

    @Test
    void rejectsUnknownFormatAndOversizedExport() {
        assertThatThrownBy(() -> exportService.export(
                "pdf", "report", "Main", List.of("a"), List.of()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("csv or xlsx");
        assertThatThrownBy(() -> exportService.export(
                "csv", "report", "Main", List.of("a"),
                List.of(List.of("1"), List.of("2")), 1))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("maximum row limit");
    }
}
