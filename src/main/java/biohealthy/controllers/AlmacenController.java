package biohealthy.controllers;

import biohealthy.models.Clinica;
import biohealthy.services.AuthDatabase;
import biohealthy.services.ReportExport;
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
import java.util.List;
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
        return ReportExport.excel("bitacora-stock-" + rango[0] + "_a_" + rango[1],
                "Bitácora de stock del " + rango[0] + " al " + rango[1], HEADERS,
                filas(stock.movimientos(rango[0], rango[1].plusDays(1))));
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
