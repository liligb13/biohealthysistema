package biohealthy.controllers;

import biohealthy.models.Paciente;
import biohealthy.models.Cita;
import biohealthy.services.AuthDatabase;
import biohealthy.services.ClinicaDatabase;
import biohealthy.services.HistoriaClinicaDatabase;
import biohealthy.services.StockDatabase;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class HistoriaClinicaController {
    private static final Set<String> CAMPOS = Set.of(
            "motivoConsulta", "padecimientoActual", "antecedentes", "alergias", "medicamentos",
            "exploracion", "signosVitales", "diagnostico", "plan", "evolucion", "respuestaTratamiento",
            "proximaRevision");

    private final ClinicaDatabase clinica;
    private final HistoriaClinicaDatabase historia;
    private final AuthDatabase auth;
    private final StockDatabase stock;

    public HistoriaClinicaController(ClinicaDatabase clinica, HistoriaClinicaDatabase historia,
            AuthDatabase auth, StockDatabase stock) {
        this.clinica = clinica;
        this.historia = historia;
        this.auth = auth;
        this.stock = stock;
    }

    @GetMapping("/expedientes/{id}/historia")
    public String ver(@PathVariable long id, @RequestParam(defaultValue = "0") long cita, Model model)
            throws SQLException {
        Paciente paciente = clinica.buscarPaciente(id).orElse(null);
        if (paciente == null) {
            return "redirect:/expedientes";
        }
        model.addAttribute("paciente", paciente);
        model.addAttribute("notas", historia.recientes(id, 100));
        model.addAttribute("fecha", LocalDate.now(biohealthy.models.Clinica.ZONA));
        model.addAttribute("hora", LocalTime.now(biohealthy.models.Clinica.ZONA).withSecond(0).withNano(0));
        model.addAttribute("cita", cita);
        model.addAttribute("activo", "expedientes");
        return "historia-clinica";
    }

    @PostMapping("/expedientes/{id}/historia")
    public String registrar(@PathVariable long id, @RequestParam(defaultValue = "0") long cita,
            @RequestParam String tipo,
            @RequestParam String fecha, @RequestParam String hora,
            @RequestParam Map<String, String> parametros, Authentication authentication,
            HttpServletRequest request, RedirectAttributes flash) throws SQLException {
        if (!List.of("HISTORIA_CLINICA", "NOTA_EVOLUCION").contains(tipo)) {
            flash.addFlashAttribute("error", "Selecciona un formato clínico válido.");
            return redireccion(id, cita);
        }
        LocalDate dia;
        LocalTime horaNota;
        try {
            dia = LocalDate.parse(fecha);
            horaNota = LocalTime.parse(hora);
        } catch (DateTimeParseException exception) {
            flash.addFlashAttribute("error", "La fecha y hora no son válidas.");
            return redireccion(id, cita);
        }
        Map<String, String> datos = new LinkedHashMap<>();
        CAMPOS.forEach(nombre -> datos.put(nombre, parametros.getOrDefault(nombre, "").trim()));
        if (datos.get("motivoConsulta").isBlank() && "HISTORIA_CLINICA".equals(tipo)) {
            flash.addFlashAttribute("error", "Captura el motivo de consulta.");
            return redireccion(id, cita);
        }
        if (datos.get("evolucion").isBlank() && "NOTA_EVOLUCION".equals(tipo)) {
            flash.addFlashAttribute("error", "Captura la evolución del paciente.");
            return redireccion(id, cita);
        }
        if (cita > 0) {
            Cita seleccionada = clinica.buscarCita(cita).orElse(null);
            if (seleccionada == null || seleccionada.pacienteId() != id || seleccionada.cancelada()) {
                flash.addFlashAttribute("error", "La cita no corresponde al paciente.");
                return "redirect:/expedientes/" + id + "/historia";
            }
        }
        long notaId = historia.registrar(id, tipo, LocalDateTime.of(dia, horaNota), datos,
                authentication.getName());
        if (cita > 0) {
            Cita seleccionada = clinica.buscarCita(cita).orElseThrow();
            clinica.avanzarDespuesDeNota(cita,
                    !stock.insumosServicios(seleccionada.servicioIds()).isEmpty());
        }
        auth.audit("NOTA_CLINICA_CREADA", authentication.getName(), request.getRemoteAddr(),
                "nota=" + notaId + " paciente=" + id + " tipo=" + tipo);
        flash.addFlashAttribute("ok", "Nota clínica guardada.");
        return redireccion(id, cita);
    }

    private static String redireccion(long pacienteId, long citaId) {
        return "redirect:/expedientes/" + pacienteId + "/historia"
                + (citaId > 0 ? "?cita=" + citaId : "");
    }
}
