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
import biohealthy.services.CajaDatabase.ItemCobro;
import biohealthy.services.ClinicaDatabase;
import biohealthy.services.Cobros;
import biohealthy.services.Corte;
import biohealthy.services.ReportExport;
import biohealthy.services.ReportExport.ExcelSheet;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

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

    @GetMapping("/caja")
    public String inicio(@RequestParam(required = false) String dia, Model model) throws SQLException {
        LocalDate d = fecha(dia, Clinica.hoy());
        Set<Long> cobradas = caja.citasCobradas();
        List<Cita> porCobrar = new ArrayList<>();
        for (Cita cita : clinica.citasDelDia(d)) {
            if (cita.porCobrar() && !cobradas.contains(cita.id())) {
                porCobrar.add(cita);
            }
        }
        List<Cobro> cobros = caja.cobrosEntre(d, d.plusDays(1), 0);
        model.addAttribute("dia", d);
        model.addAttribute("esHoy", d.equals(Clinica.hoy()));
        model.addAttribute("cerrado", caja.diaCerrado(d));
        model.addAttribute("cajaBloqueada", caja.diaCerrado(Clinica.hoy()));
        model.addAttribute("porCobrar", porCobrar);
        model.addAttribute("cobros", cobros);
        model.addAttribute("corte", Corte.de(cobros));
        model.addAttribute("activo", "caja");
        return "caja";
    }


    @GetMapping("/caja/cobrar")
    public String cobrar(@RequestParam(defaultValue = "0") long cita, @RequestParam(defaultValue = "0") long paciente,
            @RequestParam(defaultValue = "") String q, Model model) throws SQLException {
        model.addAttribute("activo", "caja");
        if (caja.diaCerrado(Clinica.hoy())) {
            return "redirect:/caja";
        }
        Cita laCita = cita > 0 ? clinica.buscarCita(cita).orElse(null) : null;
        if (laCita != null && !laCita.porCobrar()) {
            return "redirect:/caja";
        }
        if (laCita != null) {
            if (caja.citasCobradas().contains(laCita.id())) {
                return "redirect:/caja";
            }
            Paciente p = clinica.buscarPaciente(laCita.pacienteId()).orElseThrow();
            return formulario(model, p, laCita, laCita.medicoId(), Set.copyOf(laCita.servicioIds()), Set.of(), "EFECTIVO",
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
        if (laCita != null && !laCita.porCobrar()) {
            flash.addFlashAttribute("error", "La cita todavía no está lista para cobro.");
            return "redirect:/caja";
        }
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
            if (id == -2) {
                flash.addFlashAttribute("error", "La caja de hoy ya está cerrada. No se puede registrar el cobro.");
                return "redirect:/caja";
            }
            if (id < 0) {
                flash.addFlashAttribute("error", "Esa cita ya estaba cobrada.");
                return "redirect:/caja";
            }
            auth.audit("COBRO_REGISTRADO", a.getName(), request.getRemoteAddr(),
                    "cobro " + id + " total=" + calculo.total());
            if (laCita != null) {
                clinica.marcarCobrada(laCita.id());
            }
            flash.addFlashAttribute("ok", "Cobro registrado: " + Dinero.texto(calculo.total()) + " de " + p.nombre() + ".");
            return "redirect:/caja";
        }
        return formulario(model, p, laCita, medicoFinal, elegidos, cortesias, metodo, efectivo, errores);
    }

    @GetMapping("/caja/corte")
    public String corte(@RequestParam(required = false) String dia, Model model) throws SQLException {
        LocalDate d = fecha(dia, Clinica.hoy());
        List<Cobro> cobros = caja.cobrosEntre(d, d.plusDays(1), 0);
        model.addAttribute("dia", d);
        model.addAttribute("anterior", d.minusDays(1));
        model.addAttribute("siguiente", d.plusDays(1));
        model.addAttribute("cobros", cobros);
        model.addAttribute("corte", Corte.de(cobros));
        model.addAttribute("cerrado", caja.diaCerrado(d));
        model.addAttribute("cierre", caja.cierre(d));
        model.addAttribute("esHoy", d.equals(Clinica.hoy()));
        model.addAttribute("activo", "corte");
        return "corte";
    }

    @GetMapping("/caja/corte.csv")
    public ResponseEntity<byte[]> corteCsv(@RequestParam(required = false) String dia) throws SQLException {
        LocalDate d = fecha(dia, Clinica.hoy());
        return csv("corte-" + d, caja.cobrosEntre(d, d.plusDays(1), 0));
    }

    @GetMapping("/caja/corte.xlsx")
    public ResponseEntity<byte[]> corteExcel(@RequestParam(required = false) String dia)
            throws SQLException, IOException {
        LocalDate d = fecha(dia, Clinica.hoy());
        List<Cobro> cobros = caja.cobrosEntre(d, d.plusDays(1), 0);
        Corte corte = Corte.de(cobros);
        List<ExcelSheet> sheets = List.of(
                new ExcelSheet("Resumen", List.of("Concepto", "Cobros", "Importe"),
                        List.of(
                                List.of("Total", corte.cobros(), corte.total() / 100.0),
                                List.of("Efectivo", corte.cobrosEfectivo(), corte.efectivoSimple() / 100.0),
                                List.of("Tarjeta", corte.cobrosTarjeta(), corte.tarjetaSimple() / 100.0),
                                List.of("Combinado", corte.cobrosCombinados(), corte.efectivoCombinado() / 100.0),
                                List.of("Comisiones", "", corte.comisiones() / 100.0),
                                List.of("Parte clínica", "", corte.clinica() / 100.0))),
                new ExcelSheet("Por forma de pago", List.of("Forma", "Cobros", "Efectivo", "Tarjeta", "Total"),
                        List.of(
                                List.of("Efectivo", corte.cobrosEfectivo(), corte.efectivoSimple() / 100.0,
                                        0.0, corte.efectivoSimple() / 100.0),
                                List.of("Tarjeta", corte.cobrosTarjeta(), 0.0,
                                        corte.tarjetaSimple() / 100.0, corte.tarjetaSimple() / 100.0),
                                List.of("Combinado", corte.cobrosCombinados(),
                                        corte.efectivoCombinado() / 100.0, corte.tarjetaCombinada() / 100.0,
                                        (corte.efectivoCombinado() + corte.tarjetaCombinada()) / 100.0),
                                List.of("TOTAL", "=SUM(B4:B6)", "=SUM(C4:C6)", "=SUM(D4:D6)", "=SUM(E4:E6)"))),
                new ExcelSheet("Por médico", List.of("Médico", "Cobros", "Ingreso", "Comisión", "Parte clínica"),
                        porMedicoExcel(corte)),
                new ExcelSheet("Detalle", columnasCobros(), filasCobrosNumericos(cobros)));
        return ReportExport.excel("corte-" + d, "Corte del día " + d, sheets);
    }

    private static List<List<Object>> porMedicoExcel(Corte corte) {
        List<List<Object>> rows = new ArrayList<>();
        for (Corte.Linea linea : corte.porMedico()) {
            rows.add(List.of(linea.medico(), linea.cobros(), linea.ingreso() / 100.0,
                    linea.comision() / 100.0, linea.clinica() / 100.0));
        }
        rows.add(List.of("TOTAL", "=SUM(B4:B" + (corte.porMedico().size() + 3) + ")",
                "=SUM(C4:C" + (corte.porMedico().size() + 3) + ")",
                "=SUM(D4:D" + (corte.porMedico().size() + 3) + ")",
                "=SUM(E4:E" + (corte.porMedico().size() + 3) + ")"));
        return rows;
    }

    private static List<List<Object>> filasCobrosNumericos(List<Cobro> cobros) {
        List<List<Object>> rows = new ArrayList<>();
        for (Cobro cobro : cobros) {
            rows.add(List.of(cobro.fechaHora().toLocalDate().toString(),
                    cobro.fechaHora().toLocalTime().withNano(0).toString(), cobro.pacienteNombre(),
                    cobro.medicoNombre(), cobro.servicios(), cobro.totalCentavos() / 100.0,
                    cobro.efectivoCentavos() / 100.0, cobro.tarjetaCentavos() / 100.0,
                    cobro.comisionCentavos() / 100.0,
                    (cobro.totalCentavos() - cobro.comisionCentavos()) / 100.0,
                    cobro.cobradoPor()));
        }
        return rows;
    }

    @GetMapping("/caja/corte.pdf")
    public ResponseEntity<byte[]> cortePdf(@RequestParam(required = false) String dia)
            throws SQLException, IOException {
        LocalDate d = fecha(dia, Clinica.hoy());
        return ReportExport.pdf("corte-" + d, "Corte del día " + d, columnasCobros(),
                filasCobros(caja.cobrosEntre(d, d.plusDays(1), 0)));
    }

    @PostMapping("/caja/corte/confirmar")
    public String confirmarCorte(@RequestParam String dia, @RequestParam String contrasena, Authentication a,
            HttpServletRequest request, RedirectAttributes flash) throws SQLException {
        LocalDate d;
        try {
            d = LocalDate.parse(dia);
        } catch (DateTimeParseException e) {
            flash.addFlashAttribute("error", "La fecha del corte no es válida.");
            return "redirect:/caja/corte";
        }
        if (!d.equals(Clinica.hoy())) {
            flash.addFlashAttribute("error", "Solo se puede confirmar y cerrar el corte del día actual.");
            return "redirect:/caja/corte?dia=" + d;
        }

        if (caja.diaCerrado(d)) {
            flash.addFlashAttribute("error", "Este corte ya fue confirmado y la caja está cerrada.");
            return "redirect:/caja/corte?dia=" + d;
        }

        AuthDatabase.PasswordCheck verificacion = auth.verifyPassword(a.getName(), contrasena.toCharArray());
        if (verificacion.result() != AuthDatabase.Result.SUCCESS) {
            auth.audit("CORTE_CONFIRMACION_FALLIDA", a.getName(), request.getRemoteAddr(), "dia=" + d);
            flash.addFlashAttribute("error", "La contraseña no es correcta. No se cerró la caja.");
            return "redirect:/caja/corte?dia=" + d;
        }
        if (!caja.cerrarDia(d, LocalDateTime.now(Clinica.ZONA), a.getName())) {
            flash.addFlashAttribute("error", "Otro usuario ya confirmó este corte.");
            return "redirect:/caja/corte?dia=" + d;
        }
        auth.audit("CORTE_CONFIRMADO", a.getName(), request.getRemoteAddr(), "dia=" + d);
        flash.addFlashAttribute("ok", "Corte confirmado. La caja quedó bloqueada para este día.");
        return "redirect:/caja/corte?dia=" + d;
    }

    @PostMapping("/caja/corte/desbloquear")
    public String desbloquearCorte(@RequestParam String dia, @RequestParam String contrasena,
            Authentication authentication, HttpServletRequest request, RedirectAttributes flash)
            throws SQLException {
        LocalDate d;
        try {
            d = LocalDate.parse(dia);
        } catch (DateTimeParseException exception) {
            flash.addFlashAttribute("error", "La fecha del corte no es válida.");
            return "redirect:/caja/corte";
        }
        if (!caja.diaCerrado(d)) {
            flash.addFlashAttribute("error", "Este corte no está bloqueado.");
            return "redirect:/caja/corte?dia=" + d;
        }
        AuthDatabase.PasswordCheck verificacion = auth.verifyPassword(authentication.getName(),
                contrasena.toCharArray());
        if (verificacion.result() != AuthDatabase.Result.SUCCESS) {
            auth.audit("CORTE_DESBLOQUEO_FALLIDO", authentication.getName(), request.getRemoteAddr(),
                    "dia=" + d);
            flash.addFlashAttribute("error", "La contraseña no es correcta. El corte sigue bloqueado.");
            return "redirect:/caja/corte?dia=" + d;
        }
        if (!caja.desbloquearDia(d)) {
            flash.addFlashAttribute("error", "El corte ya fue desbloqueado por otro usuario.");
            return "redirect:/caja/corte?dia=" + d;
        }
        auth.audit("CORTE_DESBLOQUEADO", authentication.getName(), request.getRemoteAddr(), "dia=" + d);
        flash.addFlashAttribute("ok", "Corte desbloqueado. Se pueden registrar nuevos cobros.");
        return "redirect:/caja/corte?dia=" + d;
    }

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

    @GetMapping("/caja/comisiones.xlsx")
    public ResponseEntity<byte[]> comisionesExcel(@RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta, @RequestParam(defaultValue = "0") long medico)
            throws SQLException, IOException {
        LocalDate[] rango = rango(desde, hasta);
        List<Cobro> cobros = caja.cobrosEntre(rango[0], rango[1].plusDays(1), medico);
        Set<Long> cobroIds = cobros.stream().map(Cobro::id).collect(java.util.stream.Collectors.toSet());
        List<ItemCobro> items = caja.itemsEntre(rango[0], rango[1].plusDays(1)).stream()
                .filter(item -> cobroIds.contains(item.cobroId())).toList();
        List<ExcelSheet> sheets = List.of(
                new ExcelSheet("Por médico", List.of("Médico", "Cobros", "Ingreso", "Comisión médico",
                        "Parte clínica"), porMedicoComisiones(cobros)),
                new ExcelSheet("Por tratamiento", List.of("Tratamiento", "Cobros", "Ingreso",
                        "Comisión médico", "Parte clínica"), porTratamientoComisiones(items)),
                new ExcelSheet("Cortesías", List.of("Tratamiento", "Cortesías", "Importe autorizado"),
                        cortesiasComisiones(items)),
                new ExcelSheet("Reparto", List.of("Concepto", "Importe"),
                        List.of(List.of("Ingreso total", Corte.de(cobros).total() / 100.0),
                                List.of("Comisión médico", Corte.de(cobros).comisiones() / 100.0),
                                List.of("Parte clínica", Corte.de(cobros).clinica() / 100.0))),
                new ExcelSheet("Detalle", columnasCobros(), filasCobrosNumericos(cobros)));
        return ReportExport.excel("comisiones-" + rango[0] + "_a_" + rango[1],
                "Comisiones del " + rango[0] + " al " + rango[1], sheets);
    }

    private static List<List<Object>> porMedicoComisiones(List<Cobro> cobros) {
        Map<Long, Corte.Linea> porMedico = new LinkedHashMap<>();
        for (Cobro cobro : cobros) {
            porMedico.merge(cobro.medicoId(),
                    new Corte.Linea(cobro.medicoId(), cobro.medicoNombre(), cobro.medicoColor(), 1,
                            cobro.totalCentavos(), cobro.comisionCentavos()),
                    (a, b) -> new Corte.Linea(a.medicoId(), a.medico(), a.color(), a.cobros() + 1,
                            a.ingreso() + b.ingreso(), a.comision() + b.comision()));
        }
        List<List<Object>> rows = new ArrayList<>();
        for (Corte.Linea linea : porMedico.values()) {
            rows.add(List.of(linea.medico(), linea.cobros(), linea.ingreso() / 100.0,
                    linea.comision() / 100.0, linea.clinica() / 100.0));
        }
        return rows;
    }

    private static List<List<Object>> porTratamientoComisiones(List<ItemCobro> items) {
        Map<String, long[]> resumen = new LinkedHashMap<>();
        for (ItemCobro item : items) {
            if (item.cortesia()) {
                continue;
            }
            long[] totales = resumen.computeIfAbsent(item.nombre(), key -> new long[4]);
            totales[0]++;
            totales[1] += item.precioRegularCentavos();
            totales[2] += item.comisionCentavos();
            totales[3] = totales[1] - totales[2];
        }
        List<List<Object>> rows = new ArrayList<>();
        for (Map.Entry<String, long[]> entry : resumen.entrySet()) {
            long[] totales = entry.getValue();
            rows.add(List.of(entry.getKey(), totales[0], totales[1] / 100.0,
                    totales[2] / 100.0, totales[3] / 100.0));
        }
        return rows;
    }

    private static List<List<Object>> cortesiasComisiones(List<ItemCobro> items) {
        Map<String, long[]> resumen = new LinkedHashMap<>();
        for (ItemCobro item : items) {
            if (!item.cortesia()) {
                continue;
            }
            long[] totales = resumen.computeIfAbsent(item.nombre(), key -> new long[2]);
            totales[0]++;
            totales[1] += item.precioRegularCentavos();
        }
        List<List<Object>> rows = new ArrayList<>();
        for (Map.Entry<String, long[]> entry : resumen.entrySet()) {
            long[] totales = entry.getValue();
            rows.add(List.of(entry.getKey(), totales[0], totales[1] / 100.0));
        }
        return rows;
    }

    @GetMapping("/caja/comisiones.pdf")
    public ResponseEntity<byte[]> comisionesPdf(@RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta, @RequestParam(defaultValue = "0") long medico)
            throws SQLException, IOException {
        LocalDate[] rango = rango(desde, hasta);
        return ReportExport.pdf("comisiones-" + rango[0] + "_a_" + rango[1],
                "Comisiones del " + rango[0] + " al " + rango[1], columnasCobros(),
                filasCobros(caja.cobrosEntre(rango[0], rango[1].plusDays(1), medico)));
    }

    private static LocalDate[] rango(String desde, String hasta) {
        LocalDate hoy = Clinica.hoy();
        LocalDate d = fecha(desde, hoy.withDayOfMonth(1));
        LocalDate h = fecha(hasta, hoy);
        return new LocalDate[] {d, h.isBefore(d) ? d : h};
    }

    private static List<String> columnasCobros() {
        return List.of("Fecha", "Hora", "Paciente", "Médico", "Servicios", "Total", "Efectivo", "Tarjeta",
                "Comisión médico", "Parte clínica", "Cobró");
    }

    private static List<List<String>> filasCobros(List<Cobro> cobros) {
        List<List<String>> filas = new ArrayList<>();
        for (Cobro c : cobros) {
            filas.add(List.of(c.fechaHora().toLocalDate().toString(),
                    c.fechaHora().toLocalTime().withNano(0).toString(), c.pacienteNombre(), c.medicoNombre(),
                    c.servicios(), pesos(c.totalCentavos()), pesos(c.efectivoCentavos()),
                    pesos(c.tarjetaCentavos()), pesos(c.comisionCentavos()),
                    pesos(c.totalCentavos() - c.comisionCentavos()), c.cobradoPor()));
        }
        Corte total = Corte.de(cobros);
        filas.add(List.of("TOTAL", "", "", "", "", pesos(total.total()), pesos(total.efectivo()),
                pesos(total.tarjeta()), pesos(total.comisiones()), pesos(total.clinica()), ""));
        return filas;
    }

    // ------------------------------------------------------------------ CSV (se abre directo en Excel)

    private static String celda(String texto) {
        String t = texto == null ? "" : texto;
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
        Corte total = Corte.de(cobros);
        sb.append("TOTAL,,,,,").append(pesos(total.total())).append(',').append(pesos(total.efectivo())).append(',')
                .append(pesos(total.tarjeta())).append(',').append(pesos(total.comisiones())).append(',')
                .append(pesos(total.clinica())).append(",\r\n");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nombre + ".csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }
}
