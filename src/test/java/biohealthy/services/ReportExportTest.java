package biohealthy.services;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.util.List;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class ReportExportTest {
    @Test
    void generaArchivosXlsxYPdfDescargables() throws Exception {
        List<String> headers = List.of("Fecha", "Detalle");
        List<List<String>> rows = List.of(List.of("2026-12-08", "Registro"));

        byte[] excel = ReportExport.excel("reporte", "Reporte", headers, rows).getBody();
        byte[] pdf = ReportExport.pdf("reporte", "Reporte", headers, rows).getBody();

        assertTrue(excel.length > 4);
        assertArrayEquals(new byte[] {'P', 'K'}, new byte[] {excel[0], excel[1]});
        assertTrue(new String(pdf, 0, 4, java.nio.charset.StandardCharsets.US_ASCII).startsWith("%PDF"));
    }

    @Test
    void generaExcelMultihojasConNumerosYFormulas() throws Exception {
        List<ReportExport.ExcelSheet> sheets = List.of(
                new ReportExport.ExcelSheet("Resumen", List.of("Concepto", "Importe"),
                        List.of(List.of("Total", 1250.0), List.of("Fórmula", "=SUM(B4:B4)"))),
                new ReportExport.ExcelSheet("Detalle", List.of("Fecha", "Importe"),
                        List.of(List.of("2026-12-11", 1250.0))));

        byte[] excel = ReportExport.excel("corte", "Corte", sheets).getBody();
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(excel))) {
            assertEquals(2, workbook.getNumberOfSheets());
            assertEquals("Resumen", workbook.getSheetAt(0).getSheetName());
            assertEquals(1250.0, workbook.getSheetAt(0).getRow(3).getCell(1).getNumericCellValue());
            assertEquals("SUM(B4:B4)", workbook.getSheetAt(0).getRow(4).getCell(1).getCellFormula());
        }
    }
}
