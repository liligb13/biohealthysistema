package biohealthy.controllers;

import biohealthy.models.Clinica;
import biohealthy.services.AuthDatabase;
import biohealthy.services.ReportExport;
import biohealthy.services.ReportExport.ExcelSheet;
import biohealthy.services.StockDatabase;
import biohealthy.services.StockDatabase.Movimiento;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AlmacenController {
    private static final List<String> HEADERS = List.of("Fecha y hora", "Artículo", "Movimiento", "Cantidad",
            "Variación", "Existencias resultantes", "Referencia", "Usuario");

    private final StockDatabase stock;
    private final AuthDatabase auth;

    public AlmacenController(StockDatabase stock, AuthDatabase auth) {
        this.stock = stock;
        this.auth = auth;
    }

    @GetMapping("/almacen")
    public String inicio(@RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta, Model model) throws SQLException {
        LocalDate hoy = Clinica.hoy();
        LocalDate fin = parseFecha(hasta, hoy);
        LocalDate inicio = parseFecha(desde, fin.minusDays(30));
        if (fin.isBefore(inicio)) {
            fin = inicio;
        }
        model.addAttribute("articulos", stock.articulos());
        model.addAttribute("movimientos", stock.movimientos(inicio, fin.plusDays(1)));
        model.addAttribute("desde", inicio);
        model.addAttribute("hasta", fin);
        model.addAttribute("activo", "almacen");
        return "almacen";
    }

    @PostMapping("/almacen/movimientos")
    public String registrar(@RequestParam String articulo, @RequestParam String tipo, @RequestParam long cantidad,
            @RequestParam(defaultValue = "") String referencia, Authentication authentication,
            HttpServletRequest request, RedirectAttributes flash) throws SQLException {
        try {
            stock.registrar(articulo, tipo, cantidad, referencia, authentication.getName(),
                    LocalDateTime.now(Clinica.ZONA));
            auth.audit("STOCK_MOVIMIENTO", authentication.getName(), request.getRemoteAddr(),
                    "tipo=" + tipo + " articulo=" + articulo.trim() + " cantidad=" + cantidad);
            flash.addFlashAttribute("ok", "Movimiento de inventario registrado.");
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/almacen";
    }

    @GetMapping("/almacen/bitacora.xlsx")
    public ResponseEntity<byte[]> excel(@RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta) throws SQLException, IOException {
        LocalDate[] rango = rango(desde, hasta);
        List<Movimiento> movimientos = stock.movimientos(rango[0], rango[1].plusDays(1));
        List<ExcelSheet> sheets = List.of(
                new ExcelSheet("Resumen", List.of("Movimiento", "Operaciones", "Cantidad"),
                        resumenStock(movimientos)),
                new ExcelSheet("Por artículo", List.of("Artículo", "Entradas", "Salidas", "Ajustes",
                        "Existencia actual"), porArticuloStock(movimientos, stock.articulos())),
                new ExcelSheet("Movimientos", HEADERS, filasNumericas(movimientos)));
        return ReportExport.excel("bitacora-stock-" + rango[0] + "_a_" + rango[1],
                "Bitácora de stock del " + rango[0] + " al " + rango[1], sheets);
    }

    private static List<List<Object>> resumenStock(List<Movimiento> movimientos) {
        long entradas = movimientos.stream().filter(m -> "ENTRADA".equals(m.tipo()))
                .mapToLong(Movimiento::cantidad).sum();
        long salidas = movimientos.stream().filter(m -> "SALIDA".equals(m.tipo()))
                .mapToLong(Movimiento::cantidad).sum();
        long ajustes = movimientos.stream().filter(m -> "AJUSTE".equals(m.tipo()))
                .mapToLong(Movimiento::cantidad).sum();
        return List.of(List.of("Entradas", movimientos.stream()
                        .filter(m -> "ENTRADA".equals(m.tipo())).count(), entradas),
                List.of("Salidas", movimientos.stream()
                        .filter(m -> "SALIDA".equals(m.tipo())).count(), salidas),
                List.of("Ajustes", movimientos.stream()
                        .filter(m -> "AJUSTE".equals(m.tipo())).count(), ajustes));
    }

    private static List<List<Object>> porArticuloStock(List<Movimiento> movimientos,
            List<StockDatabase.Articulo> articulos) {
        Map<String, long[]> resumen = new LinkedHashMap<>();
        for (Movimiento movimiento : movimientos) {
            long[] cantidades = resumen.computeIfAbsent(movimiento.articulo(), key -> new long[3]);
            if ("ENTRADA".equals(movimiento.tipo())) {
                cantidades[0] += movimiento.cantidad();
            } else if ("SALIDA".equals(movimiento.tipo())) {
                cantidades[1] += movimiento.cantidad();
            } else {
                cantidades[2] += movimiento.cantidad();
            }
        }
        List<List<Object>> rows = new ArrayList<>();
        for (StockDatabase.Articulo articulo : articulos) {
            long[] cantidades = resumen.getOrDefault(articulo.nombre(), new long[3]);
            rows.add(List.of(articulo.nombre(), cantidades[0], cantidades[1], cantidades[2],
                    articulo.existencia()));
        }
        return rows;
    }

    private static List<List<Object>> filasNumericas(List<Movimiento> movimientos) {
        List<List<Object>> rows = new ArrayList<>();
        for (Movimiento movimiento : movimientos) {
            rows.add(List.of(movimiento.fechaHora().toString(), movimiento.articulo(), movimiento.tipo(),
                    movimiento.cantidad(), movimiento.variacion(), movimiento.existencia(),
                    movimiento.referencia(), movimiento.usuario()));
        }
        return rows;
    }

    @GetMapping("/almacen/bitacora.pdf")
    public ResponseEntity<byte[]> pdf(@RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta) throws SQLException, IOException {
        LocalDate[] rango = rango(desde, hasta);
        return ReportExport.pdf("bitacora-stock-" + rango[0] + "_a_" + rango[1],
                "Bitácora de stock del " + rango[0] + " al " + rango[1], HEADERS,
                filas(stock.movimientos(rango[0], rango[1].plusDays(1))));
    }

    @GetMapping("/almacen/bitacora.csv")
    public ResponseEntity<byte[]> csv(@RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta) throws SQLException {
        LocalDate[] rango = rango(desde, hasta);
        StringBuilder text = new StringBuilder("\uFEFF").append(String.join(",", HEADERS)).append("\r\n");
        for (List<String> row : filas(stock.movimientos(rango[0], rango[1].plusDays(1)))) {
            for (int i = 0; i < row.size(); i++) {
                if (i > 0) {
                    text.append(',');
                }
                text.append(csvCell(row.get(i)));
            }
            text.append("\r\n");
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"bitacora-stock-" + rango[0] + "_a_" + rango[1] + ".csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(text.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static LocalDate[] rango(String desde, String hasta) {
        LocalDate hoy = Clinica.hoy();
        LocalDate fin = parseFecha(hasta, hoy);
        LocalDate inicio = parseFecha(desde, fin.minusDays(30));
        return new LocalDate[] {inicio, fin.isBefore(inicio) ? inicio : fin};
    }

    private static LocalDate parseFecha(String value, LocalDate fallback) {
        try {
            return value == null || value.isBlank() ? fallback : LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            return fallback;
        }
    }

    private static List<List<String>> filas(List<Movimiento> movimientos) {
        List<List<String>> rows = new ArrayList<>();
        for (Movimiento movimiento : movimientos) {
            rows.add(List.of(movimiento.fechaHora().toString(), movimiento.articulo(), movimiento.tipo(),
                    Long.toString(movimiento.cantidad()), Long.toString(movimiento.variacion()),
                    Long.toString(movimiento.existencia()), movimiento.referencia(), movimiento.usuario()));
        }
        return rows;
    }

    private static String csvCell(String value) {
        String text = value == null ? "" : value;
        if (!text.isEmpty() && "=+-@".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
