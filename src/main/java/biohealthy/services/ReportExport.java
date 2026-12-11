package biohealthy.services;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

public final class ReportExport {
    public record ExcelSheet(String name, List<String> headers, List<List<Object>> rows) {
    }

    private ReportExport() {
    }

    public static ResponseEntity<byte[]> excel(String filename, String title, List<String> headers,
            List<List<String>> rows) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Reporte");
            Font titleFont = workbook.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 15);
            CellStyle titleStyle = workbook.createCellStyle();
            titleStyle.setFont(titleFont);
            Row titleRow = sheet.createRow(0);
            Cell titleCell = titleRow.createCell(0);
            titleCell.setCellValue(title);
            titleCell.setCellStyle(titleStyle);

            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            CellStyle headerStyle = workbook.createCellStyle();
            headerStyle.setFont(headerFont);
            Row headerRow = sheet.createRow(2);
            for (int i = 0; i < headers.size(); i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers.get(i));
                cell.setCellStyle(headerStyle);
            }
            int rowIndex = 3;
            for (List<String> values : rows) {
                Row row = sheet.createRow(rowIndex++);
                for (int i = 0; i < headers.size(); i++) {
                    row.createCell(i).setCellValue(i < values.size() ? safe(values.get(i)) : "");
                }
            }
            for (int i = 0; i < headers.size(); i++) {
                sheet.autoSizeColumn(i);
                sheet.setColumnWidth(i, Math.min(sheet.getColumnWidth(i) + 512, 12000));
            }
            workbook.write(output);
            return attachment(filename + ".xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    public static ResponseEntity<byte[]> excel(String filename, String title, List<ExcelSheet> sheets)
            throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            CellStyle currency = workbook.createCellStyle();
            currency.setDataFormat(workbook.createDataFormat().getFormat("$#,##0.00"));
            CellStyle integer = workbook.createCellStyle();
            integer.setDataFormat(workbook.createDataFormat().getFormat("#,##0"));
            for (ExcelSheet sheetData : sheets) {
                var sheet = workbook.createSheet(sheetData.name());
                Font titleFont = workbook.createFont();
                titleFont.setBold(true);
                titleFont.setFontHeightInPoints((short) 15);
                CellStyle titleStyle = workbook.createCellStyle();
                titleStyle.setFont(titleFont);
                Row titleRow = sheet.createRow(0);
                titleRow.createCell(0).setCellValue(title);
                titleRow.getCell(0).setCellStyle(titleStyle);

                Font headerFont = workbook.createFont();
                headerFont.setBold(true);
                CellStyle headerStyle = workbook.createCellStyle();
                headerStyle.setFont(headerFont);
                Row headerRow = sheet.createRow(2);
                for (int i = 0; i < sheetData.headers().size(); i++) {
                    Cell cell = headerRow.createCell(i);
                    cell.setCellValue(sheetData.headers().get(i));
                    cell.setCellStyle(headerStyle);
                }
                int rowIndex = 3;
                for (List<Object> values : sheetData.rows()) {
                    Row row = sheet.createRow(rowIndex++);
                    for (int i = 0; i < sheetData.headers().size(); i++) {
                        Object value = i < values.size() ? values.get(i) : "";
                        Cell cell = row.createCell(i);
                        if (value instanceof Number number) {
                            cell.setCellValue(number.doubleValue());
                            cell.setCellStyle(isCurrencyHeader(sheetData.headers().get(i)) ? currency : integer);
                        } else if (value instanceof String text && text.startsWith("=")) {
                            cell.setCellFormula(text.substring(1));
                        } else {
                            cell.setCellValue(value == null ? "" : value.toString());
                        }
                    }
                }
                for (int i = 0; i < sheetData.headers().size(); i++) {
                    sheet.autoSizeColumn(i);
                    sheet.setColumnWidth(i, Math.min(sheet.getColumnWidth(i) + 512, 12000));
                }
            }
            workbook.write(output);
            return attachment(filename + ".xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private static boolean isCurrencyHeader(String header) {
        String normalized = header.toLowerCase();
        return normalized.contains("importe") || normalized.contains("total") || normalized.contains("efectivo")
                || normalized.contains("tarjeta") || normalized.contains("comisión") || normalized.contains("clínica")
                || normalized.contains("ingreso");
    }

    public static ResponseEntity<byte[]> pdf(String filename, String title, List<String> headers,
            List<List<String>> rows) throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            List<String> lines = new ArrayList<>();
            lines.add(title);
            lines.add("");
            for (List<String> row : rows) {
                List<String> details = new ArrayList<>();
                for (int i = 0; i < headers.size(); i++) {
                    String value = i < row.size() ? safe(row.get(i)) : "";
                    details.add(headers.get(i) + ": " + value);
                }
                lines.addAll(wrap(String.join(" | ", details), font, 9, 520));
                lines.add("");
            }
            if (rows.isEmpty()) {
                lines.add("Sin registros.");
            }

            int lineIndex = 0;
            while (lineIndex < lines.size()) {
                PDPage page = new PDPage(PDRectangle.LETTER);
                document.addPage(page);
                try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                    float y = 750;
                    while (y > 42 && lineIndex < lines.size()) {
                        String line = lines.get(lineIndex++);
                        stream.beginText();
                        stream.setFont(lineIndex == 1 ? bold : font, lineIndex == 1 ? 14 : 9);
                        stream.newLineAtOffset(42, y);
                        stream.showText(pdfSafe(line));
                        stream.endText();
                        y -= line.isEmpty() ? 7 : 13;
                    }
                }
            }
            document.save(output);
            return attachment(filename + ".pdf", MediaType.APPLICATION_PDF_VALUE, output.toByteArray());
        }
    }

    private static List<String> wrap(String text, PDType1Font font, int size, float width) throws IOException {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("\\s+")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && font.getStringWidth(pdfSafe(candidate)) * size / 1000 > width) {
                lines.add(line.toString());
                line.setLength(0);
                line.append(word);
            } else {
                line.setLength(0);
                line.append(candidate);
            }
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        return lines;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String pdfSafe(String value) {
        return safe(value).replace('\u2013', '-').replace('\u2014', '-').replace('\u2022', '-');
    }

    private static ResponseEntity<byte[]> attachment(String filename, String contentType, byte[] body) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType(contentType))
                .body(body);
    }
}
