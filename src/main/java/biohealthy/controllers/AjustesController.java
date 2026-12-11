package biohealthy.controllers;

import biohealthy.models.Dinero;
import biohealthy.services.AuthDatabase;
import biohealthy.services.ClinicaDatabase;
import biohealthy.services.StockDatabase;
import biohealthy.services.StockDatabase.InsumoServicio;
import biohealthy.models.Servicio;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AjustesController {
    public record FilaInsumo(long articuloId, long cantidad) {
    }

    public record ConfiguracionServicio(Servicio servicio, List<FilaInsumo> filas) {
    }

    private final ClinicaDatabase clinica;
    private final AuthDatabase auth;
    private final StockDatabase stock;
    private static final List<String> FORMATOS = List.of(
            Servicio.SIN_FORMATO, Servicio.SIGNOS_VITALES, Servicio.OZONO_MENOR,
            Servicio.OZONO_MAYOR, Servicio.HOJA_ENFERMERIA);

    public AjustesController(ClinicaDatabase clinica, AuthDatabase auth, StockDatabase stock) {
        this.clinica = clinica;
        this.auth = auth;
        this.stock = stock;
    }

    @GetMapping("/ajustes")
    public String ver(Model model) throws SQLException {
        model.addAttribute("servicios", clinica.todosServicios());
        model.addAttribute("medicos", clinica.todosMedicos());
        model.addAttribute("articulos", stock.articulos());
        model.addAttribute("configuracionesInsumos", configuracionesInsumos());
        model.addAttribute("activo", "ajustes");
        return "ajustes";
    }

    private List<ConfiguracionServicio> configuracionesInsumos() throws SQLException {
        List<ConfiguracionServicio> lista = new ArrayList<>();
        for (var servicio : clinica.todosServicios()) {
            List<InsumoServicio> actuales = stock.insumosServicio(servicio.id());
            List<FilaInsumo> filas = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                if (i < actuales.size()) {
                    InsumoServicio actual = actuales.get(i);
                    filas.add(new FilaInsumo(actual.articuloId(), actual.cantidad()));
                } else {
                    filas.add(new FilaInsumo(0, 0));
                }
            }
            lista.add(new ConfiguracionServicio(servicio, filas));
        }
        return lista;
    }

    @PostMapping("/ajustes/servicios/{id}/insumos")
    public String guardarInsumos(@PathVariable long id,
            @RequestParam(name = "articulo", required = false) List<String> articuloIds,
            @RequestParam(name = "cantidad", required = false) List<String> cantidades,
            Authentication authentication, HttpServletRequest request, RedirectAttributes flash)
            throws SQLException {
        List<InsumoServicio> insumos = new ArrayList<>();
        java.util.Set<Long> usados = new HashSet<>();
        Servicio servicio = clinica.buscarServicio(id).orElse(null);
        if (servicio == null) {
            flash.addFlashAttribute("error", "El servicio ya no existe.");
            return "redirect:/ajustes";
        }
        if (articuloIds == null || cantidades == null || articuloIds.size() != cantidades.size()) {
            flash.addFlashAttribute("error", "Revisa los artículos y cantidades.");
            return "redirect:/ajustes";
        }
        for (int i = 0; i < articuloIds.size(); i++) {
            String articuloTexto = articuloIds.get(i);
            String cantidadTexto = cantidades.get(i);
            if ((articuloTexto == null || articuloTexto.isBlank())
                    && (cantidadTexto == null || cantidadTexto.isBlank())) {
                continue;
            }
            long articuloId;
            long cantidad;
            try {
                articuloId = Long.parseLong(articuloTexto);
                cantidad = Long.parseLong(cantidadTexto);
            } catch (NumberFormatException | NullPointerException exception) {
                flash.addFlashAttribute("error", "Cada artículo y cantidad deben ser numéricos.");
                return "redirect:/ajustes";
            }
            if (articuloId <= 0 && cantidad <= 0) {
                continue;
            }
            if (articuloId <= 0 || cantidad <= 0 || !usados.add(articuloId)) {
                flash.addFlashAttribute("error", "Cada artículo debe aparecer una sola vez con cantidad mayor a cero.");
                return "redirect:/ajustes";
            }
            String nombre = stock.articulos().stream().filter(a -> a.id() == articuloId)
                    .map(StockDatabase.Articulo::nombre).findFirst().orElse(null);
            if (nombre == null) {
                flash.addFlashAttribute("error", "Selecciona artículos válidos.");
                return "redirect:/ajustes";
            }
            insumos.add(new InsumoServicio(articuloId, nombre, cantidad, 0));
        }
        if (!insumos.isEmpty() && Servicio.SIN_FORMATO.equals(servicio.formatoEnfermeria())) {
            flash.addFlashAttribute("error", "Selecciona el formato de enfermería del tratamiento.");
            return "redirect:/ajustes";
        }
        stock.guardarInsumosServicio(id, insumos);
        auth.audit("INSUMOS_SERVICIO_GUARDADOS", authentication.getName(), request.getRemoteAddr(),
                "servicio=" + id);
        flash.addFlashAttribute("ok", "Insumos del tratamiento guardados.");
        return "redirect:/ajustes";
    }

    private static long[] comision(String tipo, String valor) {
        return switch (tipo) {
            case "NINGUNA" -> new long[] {0, 0};
            case "FIJA" -> new long[] {1, Dinero.parse(valor)};
            case "PORCENTAJE" -> {
                try {
                    BigDecimal pct = new BigDecimal(valor.replace("%", "").trim());
                    if (pct.signum() < 0 || pct.compareTo(BigDecimal.valueOf(100)) > 0) {
                        throw new IllegalArgumentException("El porcentaje debe estar entre 0 y 100.");
                    }
                    yield new long[] {2, pct.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).longValue()};
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("El porcentaje no es válido.");
                }
            }
            default -> throw new IllegalArgumentException("Tipo de comisión no válido.");
        };
    }

    private static String nombreTipo(long codigo) {
        return codigo == 1 ? "FIJA" : codigo == 2 ? "PORCENTAJE" : "NINGUNA";
    }

    @PostMapping("/ajustes/servicios")
    public String crearServicio(@RequestParam String nombre, @RequestParam String precio,
            @RequestParam String comisionTipo, @RequestParam(defaultValue = "") String comisionValor,
            @RequestParam String formatoEnfermeria,
            Authentication a, HttpServletRequest request, RedirectAttributes flash) throws SQLException {
        try {
            String limpio = nombre.trim();
            if (limpio.length() < 2 || limpio.length() > 60) {
                throw new IllegalArgumentException("Escribe el nombre del servicio (2 a 60 letras).");
            }
            long[] c = comision(comisionTipo, comisionValor);
            if (!FORMATOS.contains(formatoEnfermeria)) {
                throw new IllegalArgumentException("Selecciona un formato de enfermería válido.");
            }
            if (clinica.crearServicio(limpio, Dinero.parse(precio), nombreTipo(c[0]), c[1],
                    formatoEnfermeria)) {
                auth.audit("SERVICIO_CREADO", a.getName(), request.getRemoteAddr(), limpio);
                flash.addFlashAttribute("ok", "Servicio agregado.");
            } else {
                flash.addFlashAttribute("error", "Ya existe un servicio con ese nombre.");
            }
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/ajustes";
    }

    @PostMapping("/ajustes/servicios/{id}")
    public String guardarServicio(@PathVariable long id, @RequestParam String nombre, @RequestParam String precio,
            @RequestParam String comisionTipo, @RequestParam(defaultValue = "") String comisionValor,
            @RequestParam String formatoEnfermeria,
            @RequestParam(defaultValue = "false") boolean activo, Authentication a, HttpServletRequest request,
            RedirectAttributes flash) throws SQLException {
        try {
            String limpio = nombre.trim();
            if (limpio.length() < 2 || limpio.length() > 60) {
                throw new IllegalArgumentException("Escribe el nombre del servicio (2 a 60 letras).");
            }
            long[] c = comision(comisionTipo, comisionValor);
            if (!FORMATOS.contains(formatoEnfermeria)) {
                throw new IllegalArgumentException("Selecciona un formato de enfermería válido.");
            }
            if (clinica.guardarServicio(id, limpio, Dinero.parse(precio), nombreTipo(c[0]), c[1],
                    formatoEnfermeria, activo)) {
                auth.audit("SERVICIO_EDITADO", a.getName(), request.getRemoteAddr(),
                        limpio + " precio=" + precio + " comision=" + comisionTipo + ":" + comisionValor);
                flash.addFlashAttribute("ok", "Guardado. Los cobros anteriores no cambian; los nuevos usan este precio.");
            } else {
                flash.addFlashAttribute("error", "No se pudo guardar (¿ya hay otro servicio con ese nombre?).");
            }
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/ajustes";
    }

    @PostMapping("/ajustes/medicos")
    public String crearMedico(@RequestParam String nombre, @RequestParam(defaultValue = "") String cedula,
            @RequestParam String color, Authentication a, HttpServletRequest request, RedirectAttributes flash)
            throws SQLException {
        if (nombre.trim().length() < 3 || !color.matches("#[0-9A-Fa-f]{6}")) {
            flash.addFlashAttribute("error", "Escribe el nombre del médico y elige un color.");
        } else if (clinica.crearMedico(nombre.trim(), cedula.trim(), color)) {
            auth.audit("MEDICO_CREADO", a.getName(), request.getRemoteAddr(), nombre.trim());
            flash.addFlashAttribute("ok", "Médico agregado.");
        } else {
            flash.addFlashAttribute("error", "Ya existe un médico con ese nombre.");
        }
        return "redirect:/ajustes";
    }

    @PostMapping("/ajustes/medicos/{id}")
    public String guardarMedico(@PathVariable long id, @RequestParam String nombre,
            @RequestParam(defaultValue = "") String cedula, @RequestParam String color,
            @RequestParam(defaultValue = "false") boolean activo, Authentication a, HttpServletRequest request,
            RedirectAttributes flash) throws SQLException {
        if (nombre.trim().length() < 3 || !color.matches("#[0-9A-Fa-f]{6}")) {
            flash.addFlashAttribute("error", "Revisa el nombre y el color del médico.");
        } else if (clinica.guardarMedico(id, nombre.trim(), cedula.trim(), color, activo)) {
            auth.audit("MEDICO_EDITADO", a.getName(), request.getRemoteAddr(), nombre.trim());
            flash.addFlashAttribute("ok", "Médico guardado.");
        } else {
            flash.addFlashAttribute("error", "No se pudo guardar (¿nombre repetido?).");
        }
        return "redirect:/ajustes";
    }
}
