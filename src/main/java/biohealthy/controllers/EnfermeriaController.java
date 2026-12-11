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
        model.addAttribute("tipo", "SIGNOS_VITALES");
        model.addAttribute("puedeRegistrar", authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals(biohealthy.models.Permission.REGISTRAR_ENFERMERIA.name())));
        model.addAttribute("activo", "enfermeria");
        return "enfermeria";
    }

    @PostMapping("/enfermeria")
    public String registrar(@RequestParam Map<String, String> parametros,
            Authentication authentication, HttpServletRequest request, RedirectAttributes flash) throws SQLException {
        List<String> errores = new ArrayList<>();
        long paciente = parseLong(parametros.get("paciente"), errores);
        String tipo = parametros.getOrDefault("tipo", "");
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
            return "redirect:/enfermeria?paciente=" + paciente;
        }
        datos.put("tratamiento", tratamientoPara(tipo, datos));
        long id = enfermeria.registrar(paciente, LocalDateTime.of(dia, horaRegistro), tipo, datos,
                authentication.getName());
        auth.audit("HOJA_ENFERMERIA_CREADA", authentication.getName(), request.getRemoteAddr(),
                "hoja " + id + " paciente=" + paciente);
        flash.addFlashAttribute("ok", "Registro de enfermería guardado.");
        return "redirect:/enfermeria?paciente=" + paciente;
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
