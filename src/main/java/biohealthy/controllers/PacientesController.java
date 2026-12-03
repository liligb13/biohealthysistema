package biohealthy.controllers;

import biohealthy.models.Paciente;
import biohealthy.models.PacienteForm;
import biohealthy.services.AuthDatabase;
import biohealthy.services.ClinicaDatabase;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class PacientesController {
    private final ClinicaDatabase clinica;
    private final AuthDatabase auth;

    public PacientesController(ClinicaDatabase clinica, AuthDatabase auth) {
        this.clinica = clinica;
        this.auth = auth;
    }

    @GetMapping("/pacientes")
    public String lista(@RequestParam(defaultValue = "") String q, Model model) throws SQLException {
        List<Paciente> pacientes = clinica.listarPacientes(q, 50);
        model.addAttribute("pacientes", pacientes);
        model.addAttribute("q", q);
        model.addAttribute("activo", "pacientes");
        return "pacientes";
    }

    @GetMapping("/pacientes/nuevo")
    public String nuevo(@RequestParam(defaultValue = "") String siguiente, Model model) {
        return formulario(model, new PacienteForm(), null, siguiente, List.of());
    }

    @PostMapping("/pacientes")
    public String crear(@ModelAttribute("form") PacienteForm form, @RequestParam(defaultValue = "") String siguiente,
            Authentication authentication, HttpServletRequest request, Model model, RedirectAttributes flash)
            throws SQLException {
        List<String> errores = form.errores();
        if (!errores.isEmpty()) {
            return formulario(model, form, null, siguiente, errores);
        }
        long id = clinica.crearPaciente(form);
        auth.audit("PACIENTE_CREADO", authentication.getName(), request.getRemoteAddr(), "paciente " + id);
        if ("cita".equals(siguiente)) {
            return "redirect:/agenda/nueva?paciente=" + id;
        }
        flash.addFlashAttribute("ok", "Paciente guardado. Su número de expediente es "
                + String.format("%05d", id) + ".");
        return "redirect:/pacientes/" + id;
    }

    @GetMapping("/pacientes/{id}")
    public String ficha(@PathVariable long id, Model model) throws SQLException {
        Paciente paciente = clinica.buscarPaciente(id).orElse(null);
        if (paciente == null) {
            return "redirect:/pacientes";
        }
        model.addAttribute("paciente", paciente);
        model.addAttribute("citas", clinica.citasDePaciente(id));
        model.addAttribute("activo", "pacientes");
        return "paciente";
    }

    @GetMapping("/pacientes/{id}/editar")
    public String editar(@PathVariable long id, Model model) throws SQLException {
        Paciente paciente = clinica.buscarPaciente(id).orElse(null);
        if (paciente == null) {
            return "redirect:/pacientes";
        }
        return formulario(model, PacienteForm.de(paciente), paciente, "", List.of());
    }

    @PostMapping("/pacientes/{id}")
    public String guardar(@PathVariable long id, @ModelAttribute("form") PacienteForm form,
            Authentication authentication, HttpServletRequest request, Model model, RedirectAttributes flash)
            throws SQLException {
        Paciente paciente = clinica.buscarPaciente(id).orElse(null);
        if (paciente == null) {
            return "redirect:/pacientes";
        }
        List<String> errores = form.errores();
        if (!errores.isEmpty()) {
            return formulario(model, form, paciente, "", errores);
        }
        clinica.actualizarPaciente(id, form);
        auth.audit("PACIENTE_EDITADO", authentication.getName(), request.getRemoteAddr(), "paciente " + id);
        flash.addFlashAttribute("ok", "Datos actualizados.");
        return "redirect:/pacientes/" + id;
    }

    private String formulario(Model model, PacienteForm form, Paciente existente, String siguiente,
            List<String> errores) {
        model.addAttribute("form", form);
        model.addAttribute("paciente", existente);
        model.addAttribute("siguiente", siguiente);
        model.addAttribute("errores", errores);
        model.addAttribute("activo", "pacientes");
        return "paciente-form";
    }
}
