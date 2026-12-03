package biohealthy.controllers;

import biohealthy.models.Cita;
import biohealthy.models.Clinica;
import biohealthy.models.Cobro;
import biohealthy.models.Dinero;
import biohealthy.models.Medico;
import biohealthy.models.Paciente;
import biohealthy.models.Servicio;
import biohealthy.services.AuthDatabase;
import biohealthy.services.CajaDatabase;
import biohealthy.services.ClinicaDatabase;
import biohealthy.services.Cobros;
import biohealthy.services.Corte;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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

/** Caja: cobrar, corte del día y reporte de comisiones. */
@Controller
public class CajaController {
    private final ClinicaDatabase clinica;
    private final CajaDatabase caja;
    private final AuthDatabase auth;

    public CajaController(ClinicaDatabase clinica, CajaDatabase caja, AuthDatabase auth) {
        this.clinica = clinica;
        this.caja = caja;
        this.auth = auth;
    }

    private static LocalDate fecha(String texto, LocalDate porDefecto) {
        try {
            return texto == null || texto.isBlank() ? porDefecto : LocalDate.parse(texto);
        } catch (DateTimeParseException e) {
            return porDefecto;
        }
    }

    // ------------------------------------------------------------------ Caja del día

    @GetMapping("/caja")
    public String inicio(@RequestParam(required = false) String dia, Model model) throws SQLException {
        LocalDate d = fecha(dia, Clinica.hoy());
        Set<Long> cobradas = caja.citasCobradas();
        List<Cita> porCobrar = new ArrayList<>();
        for (Cita cita : clinica.citasDelDia(d)) {
            if (!cobradas.contains(cita.id())) {
                porCobrar.add(cita);
            }
        }
        List<Cobro> cobros = caja.cobrosEntre(d, d.plusDays(1), 0);
        model.addAttribute("dia", d);
        model.addAttribute("esHoy", d.equals(Clinica.hoy()));
        model.addAttribute("porCobrar", porCobrar);
        model.addAttribute("cobros", cobros);
        model.addAttribute("corte", Corte.de(cobros));
        model.addAttribute("activo", "caja");
        return "caja";
    }

    // ------------------------------------------------------------------ Cobrar

    @GetMapping("/caja/cobrar")
    public String cobrar(@RequestParam(defaultValue = "0") long cita, @RequestParam(defaultValue = "0") long paciente,
            @RequestParam(defaultValue = "") String q, Model model) throws SQLException {
        model.addAttribute("activo", "caja");
        Cita laCita = cita > 0 ? clinica.buscarCita(cita).orElse(null) : null;
        if (laCita != null) {
            if (caja.citasCobradas().contains(laCita.id())) {
                return "redirect:/caja";
            }
            Paciente p = clinica.buscarPaciente(laCita.pacienteId()).orElseThrow();
            return formulario(model, p, laCita, laCita.medicoId(), Set.of(laCita.servicioId()), Set.of(), "EFECTIVO",
                    "", List.of());
        }
        Paciente p = paciente > 0 ? clinica.buscarPaciente(paciente).orElse(null) : null;
        if (p != null) {
            return formulario(model, p, null, 0, Set.of(), Set.of(), "EFECTIVO", "", List.of());
        }
        model.addAttribute("q", q);
        model.addAttribute("pacientes", clinica.listarPacientes(q, 12));
        return "cobrar-paciente";
    }

    private String formulario(Model model, Paciente paciente, Cita cita, long medico, Set<Long> servicios,
            Set<Long> cortesias, String metodo, String efectivo, List<String> errores) throws SQLException {
        model.addAttribute("paciente", paciente);
        model.addAttribute("cita", cita);
        model.addAttribute("medicos", clinica.medicosActivos());
        model.addAttribute("servicios", clinica.serviciosActivos());
        model.addAttribute("medicoSel", medico);
        model.addAttribute("serviciosSel", servicios);
        model.addAttribute("cortesiasSel", cortesias);
        model.addAttribute("metodo", metodo);
        model.addAttribute("efectivo", efectivo);
        model.addAttribute("errores", errores);
        model.addAttribute("activo", "caja");
        return "cobrar";
    }

    @PostMapping("/caja/cobrar")
    public String registrar(@RequestParam(defaultValue = "0") long cita, @RequestParam long paciente,
            @RequestParam(defaultValue = "0") long medico,
            @RequestParam(name = "servicio", required = false) List<Long> servicioIds,
            @RequestParam(name = "cortesia", required = false) List<Long> cortesiaIds,
            @RequestParam(defaultValue = "") String metodo, @RequestParam(defaultValue = "") String efectivo,
            Authentication a, HttpServletRequest request, Model model, RedirectAttributes flash) throws SQLException {
        Paciente p = clinica.buscarPaciente(paciente).orElse(null);
        if (p == null) {
            return "redirect:/caja";
        }
        Cita laCita = cita > 0 ? clinica.buscarCita(cita).orElse(null) : null;
        Set<Long> elegidos = new HashSet<>(servicioIds == null ? List.of() : servicioIds);
        Set<Long> cortesias = new HashSet<>(cortesiaIds == null ? List.of() : cortesiaIds);
        cortesias.retainAll(elegidos);
        List<String> errores = new ArrayList<>();

        long medicoFinal = laCita != null ? laCita.medicoId() : medico;
        if (clinica.medicosActivos().stream().noneMatch(m -> m.id() == medicoFinal)) {
            errores.add("Elige qué médico atendió.");
        }
        List<Cobros.Item> items = new ArrayList<>();
        for (Servicio s : clinica.serviciosActivos()) {
            if (elegidos.contains(s.id())) {
                items.add(new Cobros.Item(s, cortesias.contains(s.id())));
            }
        }
        Cobros.Calculo calculo = null;
        if (errores.isEmpty()) {
            try {
                long efectivoCentavos = "COMBINADO".equals(metodo) ? Dinero.parse(efectivo) : 0;
                calculo = Cobros.calcular(items, metodo, efectivoCentavos);
            } catch (IllegalArgumentException e) {
                errores.add(e.getMessage());
            }
        }
        if (errores.isEmpty()) {
            long id = caja.registrar(laCita != null ? laCita.id() : 0, paciente, medicoFinal,
                    LocalDateTime.now(Clinica.ZONA), items, calculo, a.getName());
            if (id < 0) {
                flash.addFlashAttribute("error", "Esa cita ya estaba cobrada.");
                return "redirect:/caja";
            }
            auth.audit("COBRO_REGISTRADO", a.getName(), request.getRemoteAddr(),
                    "cobro " + id + " total=" + calculo.total());
            flash.addFlashAttribute("ok", "Cobro registrado: " + Dinero.texto(calculo.total()) + " de " + p.nombre() + ".");
            return "redirect:/caja";
        }
        return formulario(model, p, laCita, medicoFinal, elegidos, cortesias, metodo, efectivo, errores);
    }

    // ------------------------------------------------------------------ Corte del día

    @GetMapping("/caja/corte")
    public String corte(@RequestParam(required = false) String dia, Model model) throws SQLException {
        LocalDate d = fecha(dia, Clinica.hoy());
        List<Cobro> cobros = caja.cobrosEntre(d, d.plusDays(1), 0);
        model.addAttribute("dia", d);
        model.addAttribute("anterior", d.minusDays(1));
        model.addAttribute("siguiente", d.plusDays(1));
        model.addAttribute("cobros", cobros);
        model.addAttribute("corte", Corte.de(cobros));
        model.addAttribute("activo", "corte");
        return "corte";
    }

    @GetMapping("/caja/corte.csv")
    public ResponseEntity<byte[]> corteCsv(@RequestParam(required = false) String dia) throws SQLException {
        LocalDate d = fecha(dia, Clinica.hoy());
        return csv("corte-" + d, caja.cobrosEntre(d, d.plusDays(1), 0));
    }

    // ------------------------------------------------------------------ Comisiones

    @GetMapping("/caja/comisiones")
    public String comisiones(@RequestParam(required = false) String desde, @RequestParam(required = false) String hasta,
            @RequestParam(defaultValue = "0") long medico, Model model) throws SQLException {
        LocalDate hoy = Clinica.hoy();
        LocalDate d = fecha(desde, hoy.withDayOfMonth(1));
        LocalDate h = fecha(hasta, hoy);
        if (h.isBefore(d)) {
            h = d;
        }
        List<Cobro> cobros = caja.cobrosEntre(d, h.plusDays(1), medico);
        model.addAttribute("desde", d);
        model.addAttribute("hasta", h);
        model.addAttribute("medicoSel", medico);
        model.addAttribute("medicos", clinica.todosMedicos());
        model.addAttribute("cobros", cobros);
        model.addAttribute("corte", Corte.de(cobros));
        model.addAttribute("activo", "comisiones");
        return "comisiones";
    }

    @GetMapping("/caja/comisiones.csv")
    public ResponseEntity<byte[]> comisionesCsv(@RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta, @RequestParam(defaultValue = "0") long medico)
            throws SQLException {
        LocalDate hoy = Clinica.hoy();
        LocalDate d = fecha(desde, hoy.withDayOfMonth(1));
        LocalDate h = fecha(hasta, hoy);
        if (h.isBefore(d)) {
            h = d;
        }
        return csv("comisiones-" + d + "_a_" + h, caja.cobrosEntre(d, h.plusDays(1), medico));
    }

    // ------------------------------------------------------------------ CSV (se abre directo en Excel)

    private static String celda(String texto) {
        String t = texto == null ? "" : texto;
        // Evita que Excel ejecute fórmulas escritas en nombres.
        if (!t.isEmpty() && "=+-@".indexOf(t.charAt(0)) >= 0) {
            t = "'" + t;
        }
        return "\"" + t.replace("\"", "\"\"") + "\"";
    }

    private static String pesos(long centavos) {
        return Dinero.entrada(centavos);
    }

    private static ResponseEntity<byte[]> csv(String nombre, List<Cobro> cobros) {
        StringBuilder sb = new StringBuilder("﻿");
        sb.append("Fecha,Hora,Paciente,Médico,Servicios,Total,Efectivo,Tarjeta,Comisión médico,Parte clínica,Cobró\r\n");
        for (Cobro c : cobros) {
            sb.append(c.fechaHora().toLocalDate()).append(',')
                    .append(c.fechaHora().toLocalTime().withNano(0)).append(',')
                    .append(celda(c.pacienteNombre())).append(',').append(celda(c.medicoNombre())).append(',')
                    .append(celda(c.servicios())).append(',').append(pesos(c.totalCentavos())).append(',')
                    .append(pesos(c.efectivoCentavos())).append(',').append(pesos(c.tarjetaCentavos())).append(',')
                    .append(pesos(c.comisionCentavos())).append(',')
                    .append(pesos(c.totalCentavos() - c.comisionCentavos())).append(',')
                    .append(celda(c.cobradoPor())).append("\r\n");
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nombre + ".csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }
}
