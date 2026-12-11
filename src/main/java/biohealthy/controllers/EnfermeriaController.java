package biohealthy.controllers;

import biohealthy.models.Paciente;
import biohealthy.services.AuthDatabase;
import biohealthy.services.ClinicaDatabase;
import biohealthy.services.EnfermeriaDatabase;
import biohealthy.services.StockDatabase;
import biohealthy.models.Cita;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class EnfermeriaController {
    private static final Set<String> TIPOS = Set.of(
            "SIGNOS_VITALES", "OZONO_MENOR", "OZONO_MAYOR", "HOJA_ENFERMERIA");
    private static final Set<String> NUMERICOS = Set.of(
            "peso", "temperatura", "frecuenciaCardiaca", "frecuenciaRespiratoria", "saturacionOxigeno",
            "glucosa", "talla", "edad", "temperaturaInicial", "frecuenciaCardiacaInicial",
            "frecuenciaRespiratoriaInicial", "temperaturaFinal", "frecuenciaCardiacaFinal",
            "frecuenciaRespiratoriaFinal", "solucionHartmann", "equipo", "mariposa21g", "mariposa19g",
            "mariposa24g", "mariposa22g", "cateter21g", "cateter19g", "cateter24g", "cateter22g",
            "jeringa5ml", "jeringa20ml", "jeringa50ml", "aguja20g", "mlMVI", "minerales",
            "ampBicarbonato", "mlBicarbonato", "czNv", "lineaTransferencia", "filtro", "equipoVidrio");
    private static final Set<String> CAMPOS_COMUNES = Set.of(
            "doctor", "dxTx", "observaciones", "tratamiento", "peso", "temperatura", "frecuenciaCardiaca",
            "frecuenciaRespiratoria", "saturacionOxigeno", "glucosa", "presionArterial");
    private static final Set<String> CAMPOS_OZONO = Set.of(
            "solucionHartmann", "equipo", "mariposa21g", "mariposa19g", "mariposa24g", "mariposa22g",
            "cateter21g", "cateter19g", "cateter24g", "cateter22g", "jeringa5ml", "jeringa20ml",
            "jeringa50ml", "aguja20g", "mlMVI", "minerales", "ampBicarbonato", "mlBicarbonato", "czNv",
            "otro", "horaAplicacion", "horaRetiro", "aplica", "lineaTransferencia", "filtro", "equipoVidrio");
    private static final Set<String> CAMPOS_HOJA = Set.of(
            "sexo", "fechaNacimiento", "edad", "talla", "horaInicial", "temperaturaInicial",
            "presionArterialInicial", "frecuenciaCardiacaInicial", "frecuenciaRespiratoriaInicial",
            "horaFinal", "temperaturaFinal", "presionArterialFinal", "frecuenciaCardiacaFinal",
            "frecuenciaRespiratoriaFinal", "habitusExterior", "medicamento1", "medicamento1Fecha",
            "medicamento1Hora", "medicamento1Dosis", "medicamento1Via", "medicamento1Aplica",
            "medicamento2", "medicamento2Fecha", "medicamento2Hora", "medicamento2Dosis",
            "medicamento2Via", "medicamento2Aplica", "medicamento3", "medicamento3Fecha",
            "medicamento3Hora", "medicamento3Dosis", "medicamento3Via", "medicamento3Aplica",
            "procedimientos", "profesional", "firma");

    private final ClinicaDatabase clinica;
    private final EnfermeriaDatabase enfermeria;
    private final AuthDatabase auth;
    private final StockDatabase stock;

    public EnfermeriaController(ClinicaDatabase clinica, EnfermeriaDatabase enfermeria, AuthDatabase auth,
            StockDatabase stock) {
        this.clinica = clinica;
        this.enfermeria = enfermeria;
        this.auth = auth;
        this.stock = stock;
    }

    @GetMapping("/enfermeria")
    public String inicio(@RequestParam(defaultValue = "0") long cita,
            Authentication authentication, Model model)
            throws SQLException {
        List<Cita> citas = clinica.citasDelDia(biohealthy.models.Clinica.hoy());
        model.addAttribute("porPreparar", citas.stream().filter(Cita::porPreparar).toList());
        model.addAttribute("enTratamiento", citas.stream().filter(Cita::preparado).toList());
        model.addAttribute("porCobrar", citas.stream().filter(Cita::porCobrar).toList());
        Cita seleccionada = cita > 0 ? clinica.buscarCita(cita).orElse(null) : null;
        model.addAttribute("citaSel", seleccionada);
        if (seleccionada != null) {
            List<StockDatabase.InsumoServicio> insumos = stock.insumosServicio(seleccionada.servicioId());
            model.addAttribute("insumos", insumos);
            model.addAttribute("cantidadesInsumos", cantidadesInsumos(insumos));
            model.addAttribute("camposInsumos", camposInsumos(insumos));
            model.addAttribute("registros", enfermeria.recientes(seleccionada.pacienteId(), 100));
            model.addAttribute("tipo", tipoFormato(seleccionada.servicioNombre()));
        }
        model.addAttribute("fecha", LocalDate.now(biohealthy.models.Clinica.ZONA));
        model.addAttribute("hora", LocalTime.now(biohealthy.models.Clinica.ZONA).withSecond(0).withNano(0));
        model.addAttribute("puedeRegistrar", authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals(biohealthy.models.Permission.REGISTRAR_ENFERMERIA.name())));
        model.addAttribute("activo", "enfermeria");
        return "enfermeria";
    }

    @PostMapping("/enfermeria/iniciar")
    public String iniciar(@RequestParam long cita, Authentication authentication,
            HttpServletRequest request, RedirectAttributes flash) throws SQLException {
        if (clinica.iniciarTratamiento(cita) == 1) {
            auth.audit("TRATAMIENTO_INICIADO", authentication.getName(), request.getRemoteAddr(),
                    "cita=" + cita);
            flash.addFlashAttribute("ok", "Tratamiento iniciado.");
        } else {
            flash.addFlashAttribute("error", "La cita ya no está por preparar.");
        }
        return "redirect:/enfermeria?cita=" + cita;
    }

    @PostMapping("/enfermeria")
    public String registrar(@RequestParam long cita, @RequestParam Map<String, String> parametros,
            Authentication authentication, HttpServletRequest request, RedirectAttributes flash) throws SQLException {
        Cita seleccionada = clinica.buscarCita(cita).orElse(null);
        if (seleccionada == null || (!seleccionada.porPreparar() && !seleccionada.preparado())) {
            flash.addFlashAttribute("error", "La cita ya no está disponible para preparación.");
            return "redirect:/enfermeria";
        }
        long paciente = seleccionada.pacienteId();
        String tipo = tipoFormato(seleccionada.servicioNombre());
        List<String> errores = new ArrayList<>();
        List<StockDatabase.InsumoServicio> ajustes = insumos(parametros, seleccionada.servicioId(), errores);
        if (ajustes.isEmpty()) {
            if (errores.isEmpty()) {
                errores.add("Captura las cantidades utilizadas.");
            }
            flash.addFlashAttribute("error", String.join(" ", errores));
            return "redirect:/enfermeria?cita=" + cita;
        }
        String fecha = parametros.getOrDefault("fecha", "");
        String hora = parametros.getOrDefault("hora", "");
        Paciente seleccionado = clinica.buscarPaciente(paciente).orElse(null);
        if (seleccionado == null) {
            errores.add("Selecciona un paciente válido.");
        }
        if (!TIPOS.contains(tipo)) {
            errores.add("Selecciona un formato de enfermería válido.");
        }
        LocalDate dia = parseDate(fecha, errores);
        LocalTime horaRegistro = parseTime(hora, errores);
        Map<String, String> datos = datosFormato(tipo, parametros, errores);
        validarRangos(datos, errores);
        if (!errores.isEmpty()) {
            flash.addFlashAttribute("error", String.join(" ", errores));
            return "redirect:/enfermeria?cita=" + cita;
        }
        datos.put("tratamiento", tratamientoPara(tipo, datos));
        try {
            if (!stock.prepararCita(cita, ajustes, authentication.getName(),
                    LocalDateTime.now(biohealthy.models.Clinica.ZONA))) {
                flash.addFlashAttribute("error", "La cita ya no está por preparar.");
                return "redirect:/enfermeria";
            }
        } catch (IllegalArgumentException exception) {
            flash.addFlashAttribute("error", exception.getMessage());
            return "redirect:/enfermeria?cita=" + cita;
        }
        long id = enfermeria.registrar(paciente, LocalDateTime.of(dia, horaRegistro), tipo, datos,
                authentication.getName());
        auth.audit("HOJA_ENFERMERIA_CREADA", authentication.getName(), request.getRemoteAddr(),
                "hoja " + id + " paciente=" + paciente);
        flash.addFlashAttribute("ok", "Registro de enfermería guardado.");
        return "redirect:/enfermeria?cita=" + cita;
    }

    private List<StockDatabase.InsumoServicio> insumos(Map<String, String> parametros, long servicioId,
            List<String> errores) throws SQLException {
        List<StockDatabase.InsumoServicio> ajustes = new ArrayList<>();
        for (StockDatabase.InsumoServicio configurado : stock.insumosServicio(servicioId)) {
            String valor = parametros.getOrDefault("insumo_" + configurado.articuloId(), "").trim();
            if (valor.isBlank()) {
                continue;
            }
            try {
                long cantidad = Long.parseLong(valor);
                if (cantidad > 0) {
                    ajustes.add(new StockDatabase.InsumoServicio(configurado.articuloId(),
                            configurado.articulo(), cantidad, configurado.existencia()));
                }
            } catch (NumberFormatException exception) {
                errores.add("La cantidad de " + configurado.articulo() + " debe ser un número.");
            }
        }
        return ajustes;
    }

    private static String tipoFormato(String servicio) {
        String nombre = servicio == null ? "" : servicio.toLowerCase();
        if (nombre.contains("ozono menor")) {
            return "OZONO_MENOR";
        }
        if (nombre.contains("ozono mayor")) {
            return "OZONO_MAYOR";
        }
        if (nombre.contains("consulta")) {
            return "HOJA_ENFERMERIA";
        }
        return "SIGNOS_VITALES";
    }

    private static Map<String, String> cantidadesInsumos(List<StockDatabase.InsumoServicio> insumos) {
        Map<String, String> cantidades = new LinkedHashMap<>();
        for (StockDatabase.InsumoServicio insumo : insumos) {
            String clave = campoInsumo(insumo.articulo());
            if (!clave.isEmpty()) {
                cantidades.put(clave, Long.toString(insumo.cantidad()));
            }
        }
        return cantidades;
    }

    private static Map<Long, String> camposInsumos(List<StockDatabase.InsumoServicio> insumos) {
        Map<Long, String> campos = new LinkedHashMap<>();
        for (StockDatabase.InsumoServicio insumo : insumos) {
            String clave = campoInsumo(insumo.articulo());
            if (!clave.isEmpty()) {
                campos.put(insumo.articuloId(), clave);
            }
        }
        return campos;
    }

    private static String campoInsumo(String articulo) {
        String nombre = articulo.toLowerCase(java.util.Locale.ROOT);
        return switch (nombre) {
                case String value when value.contains("sol. hartmann") || value.contains("hartmann") ->
                        "solucionHartmann";
                case String value when value.contains("equipo vidrio") -> "equipoVidrio";
                case String value when value.contains("equipo") -> "equipo";
                case String value when value.contains("mariposa") && value.contains("21") -> "mariposa21g";
                case String value when value.contains("mariposa") && value.contains("19") -> "mariposa19g";
                case String value when value.contains("mariposa") && value.contains("24") -> "mariposa24g";
                case String value when value.contains("mariposa") && value.contains("22") -> "mariposa22g";
                case String value when value.contains("catéter") && value.contains("21")
                        || value.contains("cateter") && value.contains("21") -> "cateter21g";
                case String value when value.contains("catéter") && value.contains("19")
                        || value.contains("cateter") && value.contains("19") -> "cateter19g";
                case String value when value.contains("catéter") && value.contains("24")
                        || value.contains("cateter") && value.contains("24") -> "cateter24g";
                case String value when value.contains("catéter") && value.contains("22")
                        || value.contains("cateter") && value.contains("22") -> "cateter22g";
                case String value when value.contains("jeringa") && value.contains("5") -> "jeringa5ml";
                case String value when value.contains("jeringa") && value.contains("20") -> "jeringa20ml";
                case String value when value.contains("jeringa") && value.contains("50") -> "jeringa50ml";
                case String value when value.contains("aguja") && value.contains("20") -> "aguja20g";
                case String value when value.contains("mvi") -> "mlMVI";
                case String value when value.contains("mineral") -> "minerales";
                case String value when value.contains("bicarbonato") && value.contains("amp") -> "ampBicarbonato";
                case String value when value.contains("bicarbonato") -> "mlBicarbonato";
                case String value when value.contains("cz") || value.contains("nv") -> "czNv";
                case String value when value.contains("línea") || value.contains("linea") -> "lineaTransferencia";
                case String value when value.contains("filtro") -> "filtro";
                default -> "";
            };
    }

    private static Map<String, String> datosFormato(String tipo, Map<String, String> parametros,
            List<String> errores) {
        Set<String> permitidos = switch (tipo) {
            case "SIGNOS_VITALES" -> CAMPOS_COMUNES;
            case "OZONO_MENOR" -> union(CAMPOS_COMUNES, CAMPOS_OZONO);
            case "OZONO_MAYOR" -> union(CAMPOS_COMUNES, CAMPOS_OZONO);
            case "HOJA_ENFERMERIA" -> union(CAMPOS_COMUNES, CAMPOS_HOJA);
            default -> Set.of();
        };
        Map<String, String> datos = new LinkedHashMap<>();
        permitidos.forEach(nombre -> {
            String valor = parametros.getOrDefault(nombre, "").trim();
            int limite = nombre.equals("observaciones") || nombre.equals("procedimientos")
                    || nombre.equals("habitusExterior") ? 2000 : 500;
            if (valor.length() > limite) {
                errores.add("El campo " + nombre + " es demasiado largo.");
                valor = valor.substring(0, limite);
            }
            if (NUMERICOS.contains(nombre) && !valor.isBlank()) {
                try {
                    Double.parseDouble(valor.replace(',', '.'));
                } catch (NumberFormatException exception) {
                    errores.add("El campo " + nombre + " debe ser numérico.");
                }
            }
            datos.put(nombre, valor);
        });
        return datos;
    }

    private static Set<String> union(Set<String> primero, Set<String> segundo) {
        Set<String> resultado = new java.util.HashSet<>(primero);
        resultado.addAll(segundo);
        return resultado;
    }

    private static void validarRangos(Map<String, String> datos, List<String> errores) {
        validarRango(datos, "peso", 0, 500, "El peso debe estar entre 0 y 500 kg.", errores);
        validarRango(datos, "temperatura", 20, 45, "La temperatura debe estar entre 20 y 45 °C.", errores);
        validarRango(datos, "temperaturaInicial", 20, 45,
                "La temperatura inicial debe estar entre 20 y 45 °C.", errores);
        validarRango(datos, "temperaturaFinal", 20, 45,
                "La temperatura final debe estar entre 20 y 45 °C.", errores);
        validarRango(datos, "frecuenciaCardiaca", 0, 300,
                "La frecuencia cardiaca debe estar entre 0 y 300.", errores);
        validarRango(datos, "frecuenciaCardiacaInicial", 0, 300,
                "La frecuencia cardiaca inicial debe estar entre 0 y 300.", errores);
        validarRango(datos, "frecuenciaCardiacaFinal", 0, 300,
                "La frecuencia cardiaca final debe estar entre 0 y 300.", errores);
        validarRango(datos, "frecuenciaRespiratoria", 0, 100,
                "La frecuencia respiratoria debe estar entre 0 y 100.", errores);
        validarRango(datos, "frecuenciaRespiratoriaInicial", 0, 100,
                "La frecuencia respiratoria inicial debe estar entre 0 y 100.", errores);
        validarRango(datos, "frecuenciaRespiratoriaFinal", 0, 100,
                "La frecuencia respiratoria final debe estar entre 0 y 100.", errores);
        validarRango(datos, "saturacionOxigeno", 0, 100,
                "La saturación debe estar entre 0 y 100.", errores);
        validarRango(datos, "glucosa", 0, 1000, "La glucosa debe estar entre 0 y 1000 mg/dL.", errores);
        validarRango(datos, "talla", 0, 3, "La talla debe estar entre 0 y 3 m.", errores);
    }

    private static void validarRango(Map<String, String> datos, String nombre, double minimo, double maximo,
            String mensaje, List<String> errores) {
        String valor = datos.getOrDefault(nombre, "");
        if (valor.isBlank()) {
            return;
        }
        try {
            double numero = Double.parseDouble(valor.replace(',', '.'));
            if (numero < minimo || numero > maximo) {
                errores.add(mensaje);
            }
        } catch (NumberFormatException ignored) {
            // El error numérico ya fue agregado en datosFormato.
        }
    }

    private static String tratamientoPara(String tipo, Map<String, String> datos) {
        return switch (tipo) {
            case "SIGNOS_VITALES" -> datos.getOrDefault("dxTx", "");
            case "OZONO_MENOR" -> "Ozono menor";
            case "OZONO_MAYOR" -> "Ozono mayor";
            case "HOJA_ENFERMERIA" -> datos.getOrDefault("procedimientos", "");
            default -> "";
        };
    }

    private static long parseLong(String value, List<String> errores) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            errores.add("Selecciona un paciente válido.");
            return 0;
        }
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
