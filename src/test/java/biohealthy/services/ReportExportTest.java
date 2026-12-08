package biohealthy.services;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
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
}
