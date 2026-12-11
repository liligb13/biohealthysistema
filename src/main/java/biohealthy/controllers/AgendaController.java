package biohealthy.controllers;

import biohealthy.models.Cita;
import biohealthy.models.Clinica;
import biohealthy.models.Medico;
import biohealthy.models.Paciente;
import biohealthy.models.Servicio;
import biohealthy.services.AuthDatabase;
import biohealthy.services.ClinicaDatabase;
import biohealthy.services.ReportExport;
import biohealthy.services.ReportExport.ExcelSheet;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AgendaController {
    public record Recordatorio(Cita cita, String enlace) {
    }

    private final ClinicaDatabase clinica;
    private final AuthDatabase auth;

    public AgendaController(ClinicaDatabase clinica, AuthDatabase auth) {
        this.clinica = clinica;
        this.auth = auth;
    }

    private static LocalDate fecha(String texto, LocalDate porDefecto) {
        try {
            return texto == null || texto.isBlank() ? porDefecto : LocalDate.parse(texto);
        } catch (DateTimeParseException e) {
            return porDefecto;
        }
    }

    @GetMapping("/agenda")
    public String semana(@RequestParam(required = false) String semana, @RequestParam(defaultValue = "0") long medico,
            Model model) throws SQLException {
        LocalDate lunes = Clinica.lunesDe(fecha(semana, Clinica.hoy()));
        LocalDate fin = lunes.plusDays(6); 
        List<Cita> citas = clinica.citasEntre(lunes, fin, medico);
        Map<String, List<Cita>> mapa = new HashMap<>();
        for (Cita cita : citas) {
            mapa.computeIfAbsent(cita.fechaHora().toString(), k -> new ArrayList<>()).add(cita);
        }
        List<LocalDate> dias = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            dias.add(lunes.plusDays(i));
        }
        String[] corto = {"Lun", "Mar", "Mié", "Jue", "Vie", "Sáb"};
        List<String> etiquetas = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            etiquetas.add(corto[i] + " " + dias.get(i).getDayOfMonth());
        }
        model.addAttribute("etiquetas", etiquetas);
        model.addAttribute("tituloSemana", "Semana del " + lunes.getDayOfMonth() + " de "
                + lunes.getMonth().getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.of("es", "MX")));
        model.addAttribute("dias", dias);
        model.addAttribute("horas", Clinica.horas());
        Map<String, List<LocalTime>> horasPorDia = new HashMap<>();
        for (LocalDate dia : dias) {
            horasPorDia.put(dia.toString(), Clinica.horas(dia));
        }
        model.addAttribute("horasPorDia", horasPorDia);
        model.addAttribute("mapa", mapa);
        model.addAttribute("lunes", lunes);
        model.addAttribute("anterior", lunes.minusWeeks(1));
        model.addAttribute("siguiente", lunes.plusWeeks(1));
        model.addAttribute("hoy", Clinica.hoy());
        model.addAttribute("medicoSel", medico);
        model.addAttribute("medicos", clinica.medicosActivos());
        model.addAttribute("totalSemana", citas.size());
        model.addAttribute("recordatorios", recordatorios());
        model.addAttribute("activo", "agenda");
        return "agenda";
    }

    private List<Recordatorio> recordatorios() throws SQLException {
        List<Recordatorio> lista = new ArrayList<>();
        for (Cita cita : clinica.citasDelDia(Clinica.hoy().plusDays(1))) {
            if (!cita.confirmada()) {
                String enlace = "https://wa.me/" + cita.telefonoWhatsapp() + "?text="
                        + URLEncoder.encode(cita.mensajeRecordatorio(), StandardCharsets.UTF_8);
                lista.add(new Recordatorio(cita, enlace));
            }
        }
        return lista;
    }

    @GetMapping("/agenda/nueva")
    public String nueva(@RequestParam(defaultValue = "0") long paciente, @RequestParam(defaultValue = "") String q,
            @RequestParam(required = false) String fecha, @RequestParam(required = false) String hora,
            @RequestParam(defaultValue = "0") long medico, Model model) throws SQLException {
        model.addAttribute("activo", "agenda");
        Paciente elegido = paciente > 0 ? clinica.buscarPaciente(paciente).orElse(null) : null;
        if (elegido == null) {
            model.addAttribute("q", q);
            model.addAttribute("pacientes", clinica.listarPacientes(q, 12));
            model.addAttribute("fecha", fecha);
            model.addAttribute("hora", hora);
            model.addAttribute("medicoSel", medico);
            return "cita-paciente";
        }
        return formularioCita(model, elegido, fecha(fecha, Clinica.hoy()), hora, medico, Set.of(), List.of());
    }

    private String formularioCita(Model model, Paciente paciente, LocalDate fecha, String hora, long medico,
            Set<Long> servicios, List<String> errores) throws SQLException {
        List<Medico> medicos = clinica.medicosActivos();
        model.addAttribute("paciente", paciente);
        model.addAttribute("medicos", medicos);
        model.addAttribute("servicios", clinica.serviciosActivos());
        model.addAttribute("horas", Clinica.horas(fecha));
        model.addAttribute("fecha", fecha);
        model.addAttribute("hora", hora == null ? "" : hora);
        model.addAttribute("medicoSel", medico > 0 ? medico : (medicos.isEmpty() ? 0 : medicos.get(0).id()));
        model.addAttribute("serviciosSel", servicios);
        model.addAttribute("errores", errores);
        model.addAttribute("hoy", Clinica.hoy());
        model.addAttribute("activo", "agenda");
        return "cita-form";
    }

    @PostMapping("/agenda")
    public String crear(@RequestParam long paciente, @RequestParam long medico,
            @RequestParam(name = "servicio", required = false) List<Long> servicios,
            @RequestParam String fecha, @RequestParam String hora, @RequestParam(defaultValue = "") String notas,
            Authentication authentication, HttpServletRequest request, Model model, RedirectAttributes flash)
            throws SQLException {
        Paciente elegido = clinica.buscarPaciente(paciente).orElse(null);
        if (elegido == null) {
            return "redirect:/agenda/nueva";
        }
        LocalDate dia = fecha(fecha, null);
        LocalTime hh = null;
        try {
            hh = LocalTime.parse(hora);
        } catch (DateTimeParseException ignored) {
        }
        List<String> errores = new ArrayList<>();
        boolean medicoOk = clinica.medicosActivos().stream().anyMatch(m -> m.id() == medico);
        Set<Long> elegidos = new LinkedHashSet<>(servicios == null ? List.of() : servicios);
        Set<Long> serviciosActivos = clinica.serviciosActivos().stream().map(Servicio::id)
                .collect(java.util.stream.Collectors.toSet());
        boolean serviciosOk = !elegidos.isEmpty() && serviciosActivos.containsAll(elegidos);
        if (!medicoOk) {
            errores.add("Elige el médico.");
        }
        if (!serviciosOk) {
            errores.add("Elige al menos una opción de tratamiento.");
        }
        if (dia == null) {
            errores.add("Elige la fecha.");
        } else if (Clinica.fechaPasada(dia)) {
            errores.add("No se pueden agendar citas en días anteriores a hoy.");
        }
        if (hh == null || dia == null || !Clinica.horas(dia).contains(hh)) {
            errores.add("Elige una hora de la lista.");
        }
        if (dia != null && !Clinica.fechaPasada(dia) && hh != null
                && LocalDateTime.of(dia, hh).isBefore(LocalDateTime.now(Clinica.ZONA).minusMinutes(30))) {
            errores.add("Esa hora ya pasó. Elige una fecha y hora de hoy en adelante.");
        }
        String limpias = notas.trim().length() > 300 ? notas.trim().substring(0, 300) : notas.trim();
        if (errores.isEmpty()) {
            long id = clinica.crearCita(paciente, medico, new ArrayList<>(elegidos),
                    LocalDateTime.of(dia, hh), limpias);
            if (id < 0) {
                errores.add("Ese médico ya tiene una cita a esa hora. Elige otra hora u otro médico.");
            } else {
                auth.audit("CITA_CREADA", authentication.getName(), request.getRemoteAddr(), "cita " + id);
                flash.addFlashAttribute("ok", "Cita guardada para " + elegido.nombre() + ".");
                return "redirect:/agenda?semana=" + dia;
            }
        }
        return formularioCita(model, elegido, dia == null ? Clinica.hoy() : dia, hora, medico,
                elegidos, errores);
    }

    @GetMapping("/agenda/{id}")
    public String detalle(@PathVariable long id, Model model) throws SQLException {
        Cita cita = clinica.buscarCita(id).orElse(null);
        if (cita == null) {
            return "redirect:/agenda";
        }
        model.addAttribute("cita", cita);
        model.addAttribute("enlace", "https://wa.me/" + cita.telefonoWhatsapp() + "?text="
                + URLEncoder.encode(cita.mensajeRecordatorio(), StandardCharsets.UTF_8));
        model.addAttribute("activo", "agenda");
        return "cita";
    }

    @PostMapping("/agenda/{id}/confirmar")
    public String confirmar(@PathVariable long id, @RequestParam(defaultValue = "") String volver,
            Authentication authentication, HttpServletRequest request, RedirectAttributes flash) throws SQLException {
        if (clinica.confirmarCita(id) > 0) {
            auth.audit("CITA_CONFIRMADA", authentication.getName(), request.getRemoteAddr(), "cita " + id);
            flash.addFlashAttribute("ok", "Cita confirmada");
        }
        return "agenda".equals(volver) ? "redirect:/agenda" : "redirect:/agenda/" + id;
    }

    @PostMapping("/agenda/{id}/cancelar")
    public String cancelar(@PathVariable long id, Authentication authentication, HttpServletRequest request,
            RedirectAttributes flash) throws SQLException {
        if (clinica.cancelarCita(id) > 0) {
            auth.audit("CITA_CANCELADA", authentication.getName(), request.getRemoteAddr(), "cita " + id);
            flash.addFlashAttribute("ok", "La cita se canceló. Ese horario quedó libre otra vez.");
        }
        return "redirect:/agenda";
    }

    public record ResumenMedico(Medico medico, int total, int confirmadas, int porConfirmar, List<Cita> citas) {
    }

    @GetMapping("/agenda/reporte")
    public String reporte(@RequestParam(required = false) String semana, Model model) throws SQLException {
        LocalDate lunes = Clinica.lunesDe(fecha(semana, Clinica.hoy()));
        LocalDate fin = lunes.plusDays(7);
        List<Cita> todas = clinica.citasEntre(lunes, fin, 0);
        List<ResumenMedico> resumen = new ArrayList<>();
        for (Medico m : clinica.medicosActivos()) {
            List<Cita> suyas = todas.stream().filter(c -> c.medicoId() == m.id()).toList();
            int confirmadas = (int) suyas.stream().filter(Cita::confirmada).count();
            resumen.add(new ResumenMedico(m, suyas.size(), confirmadas, suyas.size() - confirmadas, suyas));
        }
        model.addAttribute("resumen", resumen);
        model.addAttribute("lunes", lunes);
        model.addAttribute("domingo", lunes.plusDays(6));
        model.addAttribute("total", todas.size());
        model.addAttribute("canceladas", clinica.canceladasEntre(lunes, fin));
        model.addAttribute("anterior", lunes.minusWeeks(1));
        model.addAttribute("siguiente", lunes.plusWeeks(1));
        model.addAttribute("activo", "reporte-citas");
        return "agenda-reporte";
    }

    @GetMapping("/agenda/reporte.xlsx")
    public ResponseEntity<byte[]> reporteExcel(@RequestParam(required = false) String semana)
            throws SQLException, IOException {
        LocalDate lunes = Clinica.lunesDe(fecha(semana, Clinica.hoy()));
        LocalDate fin = lunes.plusDays(7);
        List<Cita> citas = clinica.citasEntre(lunes, fin, 0);
        List<ExcelSheet> sheets = List.of(
                new ExcelSheet("Resumen", List.of("Concepto", "Citas"),
                        List.of(List.of("Total", citas.size()),
                                List.of("Confirmadas", citas.stream().filter(Cita::confirmada).count()),
                                List.of("Por confirmar", citas.stream().filter(c -> !c.confirmada()
                                        && !c.cancelada()).count()),
                                List.of("Canceladas", clinica.canceladasEntre(lunes, fin)))),
                new ExcelSheet("Por médico", List.of("Médico", "Citas", "Confirmadas", "Por confirmar"),
                        porMedicoCitas(citas)),
                new ExcelSheet("Por estado", List.of("Estado", "Citas"), porEstadoCitas(citas)),
                new ExcelSheet("Detalle", columnasReporte(), filasReporteNumericas(citas)));
        return ReportExport.excel("citas-" + lunes, "Reporte semanal de citas del " + lunes,
                sheets);
    }

    private static List<List<Object>> porMedicoCitas(List<Cita> citas) {
        List<List<Object>> rows = new ArrayList<>();
        for (Medico medico : citas.stream().map(cita -> new Medico(cita.medicoId(), cita.medicoNombre(),
                        "", cita.medicoColor(), true)).distinct().toList()) {
            List<Cita> suyas = citas.stream().filter(cita -> cita.medicoId() == medico.id()).toList();
            rows.add(List.of(medico.nombre(), suyas.size(),
                    suyas.stream().filter(Cita::confirmada).count(),
                    suyas.stream().filter(cita -> !cita.confirmada() && !cita.cancelada()).count()));
        }
        return rows;
    }

    private static List<List<Object>> porEstadoCitas(List<Cita> citas) {
        Map<String, Long> estados = new LinkedHashMap<>();
        for (Cita cita : citas) {
            estados.merge(cita.estadoTexto(), 1L, Long::sum);
        }
        List<List<Object>> rows = new ArrayList<>();
        estados.forEach((estado, total) -> rows.add(List.of(estado, total)));
        return rows;
    }

    private static List<List<Object>> filasReporteNumericas(List<Cita> citas) {
        List<List<Object>> rows = new ArrayList<>();
        for (Cita cita : citas) {
            rows.add(List.of("Cita", cita.fecha().toString(), cita.hora().toString(), cita.pacienteNombre(),
                    cita.medicoNombre(), cita.servicioNombre(), cita.estadoTexto()));
        }
        return rows;
    }

    @GetMapping("/agenda/reporte.pdf")
    public ResponseEntity<byte[]> reportePdf(@RequestParam(required = false) String semana)
            throws SQLException, IOException {
        LocalDate lunes = Clinica.lunesDe(fecha(semana, Clinica.hoy()));
        return ReportExport.pdf("citas-" + lunes, "Reporte semanal de citas del " + lunes,
                columnasReporte(), filasReporte(lunes));
    }

    @GetMapping("/agenda/reporte.csv")
    public ResponseEntity<byte[]> reporteCsv(@RequestParam(required = false) String semana) throws SQLException {
        LocalDate lunes = Clinica.lunesDe(fecha(semana, Clinica.hoy()));
        StringBuilder csv = new StringBuilder("\uFEFF");
        csv.append(String.join(",", columnasReporte())).append("\r\n");
        for (List<String> fila : filasReporte(lunes)) {
            for (int i = 0; i < fila.size(); i++) {
                if (i > 0) {
                    csv.append(',');
                }
                csv.append(celdaCsv(fila.get(i)));
            }
            csv.append("\r\n");
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"citas-" + lunes + ".csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static List<String> columnasReporte() {
        return List.of("Tipo", "Fecha", "Hora", "Paciente", "Médico", "Tratamiento", "Estado / resumen");
    }

    private List<List<String>> filasReporte(LocalDate lunes) throws SQLException {
        LocalDate fin = lunes.plusDays(7);
        List<Cita> citas = clinica.citasEntre(lunes, fin, 0);
        List<List<String>> filas = new ArrayList<>();
        for (Cita cita : citas) {
            filas.add(List.of("Cita", cita.fecha().toString(), cita.hora().toString(), cita.pacienteNombre(),
                    cita.medicoNombre(), cita.servicioNombre(), cita.estadoTexto()));
        }
        for (Medico medico : clinica.medicosActivos()) {
            List<Cita> delMedico = citas.stream().filter(cita -> cita.medicoId() == medico.id()).toList();
            long confirmadas = delMedico.stream().filter(Cita::confirmada).count();
            filas.add(List.of("Resumen médico", "", "", "", medico.nombre(), "",
                    delMedico.size() + " citas; " + confirmadas + " confirmadas; "
                            + (delMedico.size() - confirmadas) + " por confirmar"));
        }
        filas.add(List.of("Resumen general", lunes.toString(), "", "", "", "",
                citas.size() + " citas activas; " + clinica.canceladasEntre(lunes, fin) + " canceladas"));
        return filas;
    }

    private static String celdaCsv(String value) {
        String text = value == null ? "" : value;
        if (!text.isEmpty() && "=+-@".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
