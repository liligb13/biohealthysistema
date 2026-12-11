package biohealthy.controllers;

import biohealthy.models.Paciente;
import biohealthy.services.AuthDatabase;
import biohealthy.services.ClinicaDatabase;
import biohealthy.services.EnfermeriaDatabase;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class EnfermeriaController {
    private final ClinicaDatabase clinica;
    private final EnfermeriaDatabase enfermeria;
    private final AuthDatabase auth;

    public EnfermeriaController(ClinicaDatabase clinica, EnfermeriaDatabase enfermeria, AuthDatabase auth) {
        this.clinica = clinica;
        this.enfermeria = enfermeria;
        this.auth = auth;
    }

    @GetMapping("/enfermeria")
    public String inicio(@RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") long paciente, Authentication authentication, Model model)
            throws SQLException {
        model.addAttribute("pacientes", clinica.listarPacientes(q, 30));
        model.addAttribute("pacienteSel", paciente);
        model.addAttribute("registros", enfermeria.recientes(paciente, 100));
        model.addAttribute("q", q);
        model.addAttribute("fecha", LocalDate.now(biohealthy.models.Clinica.ZONA));
        model.addAttribute("hora", LocalTime.now(biohealthy.models.Clinica.ZONA).withSecond(0).withNano(0));
        model.addAttribute("puedeRegistrar", authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals(biohealthy.models.Permission.REGISTRAR_ENFERMERIA.name())));
        model.addAttribute("activo", "enfermeria");
        return "enfermeria";
    }

    @PostMapping("/enfermeria")
    public String registrar(@RequestParam long paciente, @RequestParam String fecha, @RequestParam String hora,
            @RequestParam(defaultValue = "") String peso, @RequestParam(defaultValue = "") String temperatura,
            @RequestParam(defaultValue = "") String frecuenciaCardiaca,
            @RequestParam(defaultValue = "") String saturacionOxigeno,
            @RequestParam(defaultValue = "") String glucosa,
            @RequestParam(defaultValue = "") String presionArterial,
            @RequestParam(defaultValue = "") String tratamiento,
            @RequestParam(defaultValue = "") String observaciones,
            Authentication authentication, HttpServletRequest request, RedirectAttributes flash) throws SQLException {
        List<String> errores = new ArrayList<>();
        Paciente seleccionado = clinica.buscarPaciente(paciente).orElse(null);
        if (seleccionado == null) {
            errores.add("Selecciona un paciente válido.");
        }
        LocalDate dia = parseDate(fecha, errores);
        LocalTime horaRegistro = parseTime(hora, errores);
        Double pesoValor = parseDouble(peso, "Peso", errores);
        Double temperaturaValor = parseDouble(temperatura, "Temperatura", errores);
        Integer frecuencia = parseInteger(frecuenciaCardiaca, "Frecuencia cardiaca", errores);
        Integer saturacion = parseInteger(saturacionOxigeno, "Saturación de oxígeno", errores);
        Double glucosaValor = parseDouble(glucosa, "Glucosa", errores);
        if (pesoValor != null && (pesoValor < 0 || pesoValor > 500)) {
            errores.add("El peso debe estar entre 0 y 500 kg.");
        }
        if (temperaturaValor != null && (temperaturaValor < 20 || temperaturaValor > 45)) {
            errores.add("La temperatura debe estar entre 20 y 45 °C.");
        }
        if (frecuencia != null && (frecuencia < 0 || frecuencia > 300)) {
            errores.add("La frecuencia cardiaca debe estar entre 0 y 300.");
        }
        if (saturacion != null && (saturacion < 0 || saturacion > 100)) {
            errores.add("La saturación debe estar entre 0 y 100.");
        }
        if (glucosaValor != null && (glucosaValor < 0 || glucosaValor > 1000)) {
            errores.add("La glucosa debe estar entre 0 y 1000 mg/dL.");
        }
        if (!errores.isEmpty()) {
            flash.addFlashAttribute("error", String.join(" ", errores));
            return "redirect:/enfermeria?paciente=" + paciente;
        }
        long id = enfermeria.registrar(paciente, LocalDateTime.of(dia, horaRegistro), pesoValor, temperaturaValor,
                frecuencia, saturacion, glucosaValor, presionArterial, tratamiento, observaciones,
                authentication.getName());
        auth.audit("HOJA_ENFERMERIA_CREADA", authentication.getName(), request.getRemoteAddr(),
                "hoja " + id + " paciente=" + paciente);
        flash.addFlashAttribute("ok", "Hoja de enfermería BH-F06 registrada.");
        return "redirect:/enfermeria?paciente=" + paciente;
    }

    private static LocalDate parseDate(String value, List<String> errores) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            errores.add("La fecha no es válida.");
            return LocalDate.now(biohealthy.models.Clinica.ZONA);
        }
    }

    private static LocalTime parseTime(String value, List<String> errores) {
        try {
            return LocalTime.parse(value);
        } catch (DateTimeParseException exception) {
            errores.add("La hora no es válida.");
            return LocalTime.NOON;
        }
    }

    private static Double parseDouble(String value, String label, List<String> errores) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Double.parseDouble(value.replace(',', '.'));
        } catch (NumberFormatException exception) {
            errores.add(label + " debe ser numérico.");
            return null;
        }
    }

    private static Integer parseInteger(String value, String label, List<String> errores) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            errores.add(label + " debe ser un número entero.");
            return null;
        }
    }
}
