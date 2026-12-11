package biohealthy.controllers;

import biohealthy.services.AuthDatabase;
import biohealthy.services.ClinicaDatabase;
import biohealthy.services.EnfermeriaDatabase;
import biohealthy.services.HistoriaClinicaDatabase;
import biohealthy.models.Paciente;
import java.sql.SQLException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class PanelController {
    private final AuthDatabase authDatabase;
    private final ClinicaDatabase clinica;
    private final EnfermeriaDatabase enfermeria;
    private final HistoriaClinicaDatabase historia;

    public PanelController(AuthDatabase authDatabase, ClinicaDatabase clinica, EnfermeriaDatabase enfermeria,
            HistoriaClinicaDatabase historia) {
        this.authDatabase = authDatabase;
        this.clinica = clinica;
        this.enfermeria = enfermeria;
        this.historia = historia;
    }

    @GetMapping("/admin/auditoria")
    public String auditoria(Model model) throws SQLException {
        model.addAttribute("entries", authDatabase.recentAudit(100));
        model.addAttribute("activo", "auditoria");
        return "auditoria";
    }

    @GetMapping("/expedientes")
    public String expedientes(@RequestParam(defaultValue = "") String q,
            Model model) throws SQLException {
        model.addAttribute("pacientes", clinica.listarPacientes(q, 100));
        model.addAttribute("q", q);
        model.addAttribute("activo", "expedientes");
        return "expedientes";
    }

    @GetMapping("/expedientes/{id}")
    public String expediente(@PathVariable long id, Model model)
            throws SQLException {
        Paciente paciente = clinica.buscarPaciente(id).orElse(null);
        if (paciente == null) {
            return "redirect:/expedientes";
        }
        model.addAttribute("paciente", paciente);
        model.addAttribute("citas", clinica.citasDePaciente(id).stream().filter(cita -> !cita.cancelada()).toList());
        model.addAttribute("hojas", enfermeria.recientes(id, 100));
        model.addAttribute("notasClinicas", historia.recientes(id, 100));
        model.addAttribute("activo", "expedientes");
        return "expediente";
    }

    @GetMapping("/recepcion")
    public String recepcion() {
        return "redirect:/agenda";
    }
}
