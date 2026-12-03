package biohealthy.controllers;

import biohealthy.models.Dinero;
import biohealthy.services.AuthDatabase;
import biohealthy.services.ClinicaDatabase;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.sql.SQLException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Precios, reglas de comisión y médicos. Todo editable sin programar. */
@Controller
public class AjustesController {
    private final ClinicaDatabase clinica;
    private final AuthDatabase auth;

    public AjustesController(ClinicaDatabase clinica, AuthDatabase auth) {
        this.clinica = clinica;
        this.auth = auth;
    }

    @GetMapping("/ajustes")
    public String ver(Model model) throws SQLException {
        model.addAttribute("servicios", clinica.todosServicios());
        model.addAttribute("medicos", clinica.todosMedicos());
        model.addAttribute("activo", "ajustes");
        return "ajustes";
    }

    /** Devuelve {tipo, valor} ya validados. Lanza IllegalArgumentException con mensaje para la pantalla. */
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
            Authentication a, HttpServletRequest request, RedirectAttributes flash) throws SQLException {
        try {
            String limpio = nombre.trim();
            if (limpio.length() < 2 || limpio.length() > 60) {
                throw new IllegalArgumentException("Escribe el nombre del servicio (2 a 60 letras).");
            }
            long[] c = comision(comisionTipo, comisionValor);
            if (clinica.crearServicio(limpio, Dinero.parse(precio), nombreTipo(c[0]), c[1])) {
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
            @RequestParam(defaultValue = "false") boolean activo, Authentication a, HttpServletRequest request,
            RedirectAttributes flash) throws SQLException {
        try {
            String limpio = nombre.trim();
            if (limpio.length() < 2 || limpio.length() > 60) {
                throw new IllegalArgumentException("Escribe el nombre del servicio (2 a 60 letras).");
            }
            long[] c = comision(comisionTipo, comisionValor);
            if (clinica.guardarServicio(id, limpio, Dinero.parse(precio), nombreTipo(c[0]), c[1], activo)) {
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
