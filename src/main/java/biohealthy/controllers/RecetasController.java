package biohealthy.controllers;

import biohealthy.models.Clinica;
import biohealthy.models.Medico;
import biohealthy.models.Paciente;
import biohealthy.services.AuthDatabase;
import biohealthy.services.ClinicaDatabase;
import biohealthy.services.RecetaDatabase;
import biohealthy.services.RecetaDatabase.Receta;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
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
public class RecetasController {
    private final ClinicaDatabase clinica;
    private final RecetaDatabase recetas;
    private final AuthDatabase auth;

    public RecetasController(ClinicaDatabase clinica, RecetaDatabase recetas, AuthDatabase auth) {
        this.clinica = clinica;
        this.recetas = recetas;
        this.auth = auth;
    }

    @GetMapping("/expedientes/recetas")
    public String inicio(@RequestParam(defaultValue = "0") long paciente, Model model) throws SQLException {
        cargarFormulario(model, paciente, 0, Clinica.hoy().toString(), "", "", "", "", false, "", "", List.of());
        model.addAttribute("recetas", recetas.recientes(50));
        return "recetas";
    }

    @PostMapping("/expedientes/recetas")
    public String registrar(@RequestParam long paciente, @RequestParam long medico,
            @RequestParam(defaultValue = "") String fecha, @RequestParam(defaultValue = "") String nacimiento,
            @RequestParam(defaultValue = "") String sexo, @RequestParam(defaultValue = "false") boolean alergia,
            @RequestParam(defaultValue = "") String alergias, @RequestParam(defaultValue = "") String especialidad,
            @RequestParam(defaultValue = "") String cedulaEstatal,
            @RequestParam(defaultValue = "") String indicaciones, Authentication authentication,
            HttpServletRequest request, Model model, RedirectAttributes flash) throws SQLException {
        Paciente elegido = clinica.buscarPaciente(paciente).orElse(null);
        Medico doctor = clinica.medicosActivos().stream().filter(m -> m.id() == medico).findFirst().orElse(null);
        LocalDate emitida = parsear(fecha);
        LocalDate nacimientoPaciente = parsear(nacimiento);
        String detalleAlergias = alergias.trim();
        String rx = indicaciones.trim();
        List<String> errores = new ArrayList<>();

        if (elegido == null) {
            errores.add("Selecciona un paciente registrado.");
        }
        if (doctor == null) {
            errores.add("Selecciona un médico activo.");
        }
        if (emitida == null || emitida.isAfter(Clinica.hoy())) {
            errores.add("La fecha de expedición debe ser válida y no posterior a hoy.");
        }
        if (nacimientoPaciente == null || nacimientoPaciente.isAfter(Clinica.hoy())) {
            errores.add("Captura una fecha de nacimiento válida para el paciente.");
        }
        if (!List.of("F", "M", "O").contains(sexo)) {
            errores.add("Selecciona el sexo del paciente.");
        }
        if (alergia && detalleAlergias.isBlank()) {
            errores.add("Describe las alergias del paciente.");
        }
        if (detalleAlergias.length() > 500 || especialidad.trim().length() > 160
                || cedulaEstatal.trim().length() > 100 || rx.isBlank() || rx.length() > 8000) {
            errores.add("Revisa la extensión de las alergias, especialidad, cédula adicional o receta.");
        }
        if (!errores.isEmpty()) {
            cargarFormulario(model, paciente, medico, fecha, nacimiento, sexo, especialidad, cedulaEstatal,
                    alergia, detalleAlergias, rx, errores);
            model.addAttribute("recetas", recetas.recientes(50));
            return "recetas";
        }

        long id = recetas.registrar(paciente, medico, doctor.nombre(), doctor.cedula(), especialidad.trim(),
                cedulaEstatal.trim(), emitida, nacimientoPaciente, sexo, alergia,
                alergia ? detalleAlergias : "", rx, authentication.getName());
        auth.audit("RECETA_CREADA", authentication.getName(), request.getRemoteAddr(),
                "receta=" + id + " paciente=" + paciente + " medico=" + medico);
        flash.addFlashAttribute("ok", "Receta guardada. Puedes abrirla para imprimirla.");
        return "redirect:/expedientes/recetas/" + id;
    }

    @GetMapping("/expedientes/recetas/{id}")
    public String imprimir(@PathVariable long id, Authentication authentication, HttpServletRequest request,
            Model model) throws SQLException {
        Receta receta = recetas.buscar(id).orElse(null);
        if (receta == null) {
            return "redirect:/expedientes/recetas";
        }
        auth.audit("RECETA_CONSULTADA", authentication.getName(), request.getRemoteAddr(), "receta=" + id);
        model.addAttribute("receta", receta);
        model.addAttribute("activo", "expedientes");
        return "receta-imprimir";
    }

    private void cargarFormulario(Model model, long paciente, long medico, String fecha, String nacimiento, String sexo,
            String especialidad, String cedulaEstatal, boolean alergia, String alergias, String indicaciones,
            List<String> errores) throws SQLException {
        model.addAttribute("pacientes", clinica.listarPacientes("", 500));
        model.addAttribute("medicos", clinica.medicosActivos());
        model.addAttribute("pacienteSel", paciente);
        model.addAttribute("medicoSel", medico);
        model.addAttribute("fecha", fecha);
        model.addAttribute("nacimiento", nacimiento);
        model.addAttribute("sexo", sexo);
        model.addAttribute("especialidad", especialidad);
        model.addAttribute("cedulaEstatal", cedulaEstatal);
        model.addAttribute("alergia", alergia);
        model.addAttribute("alergias", alergias);
        model.addAttribute("indicaciones", indicaciones);
        model.addAttribute("errores", errores);
        model.addAttribute("activo", "expedientes");
    }

    private static LocalDate parsear(String value) {
        try {
            return value == null || value.isBlank() ? null : LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
