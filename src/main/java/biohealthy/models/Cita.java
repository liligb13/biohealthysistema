package biohealthy.models;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

public record Cita(long id, long pacienteId, String pacienteNombre, String pacienteTelefono, long medicoId,
                   String medicoNombre, String medicoColor, long servicioPrincipalId,
                   String servicioPrincipalNombre, String formatoEnfermeriaPrincipal, LocalDateTime fechaHora,
                   String estado, String flujoEstado, String notas, List<Servicio> servicios) {
    public LocalDate fecha() { return fechaHora.toLocalDate(); }
    public LocalTime hora() { return fechaHora.toLocalTime(); }
    public long servicioId() { return servicioPrincipalId; }
    public String servicioNombre() {
        return servicios.stream().map(Servicio::nombre).reduce((a, b) -> a + ", " + b).orElse("");
    }
    public String formatoEnfermeria() {
        return servicios.stream().map(Servicio::formatoEnfermeria)
                .filter(formato -> !Servicio.SIN_FORMATO.equals(formato))
                .findFirst().orElse(formatoEnfermeriaPrincipal);
    }
    public List<Long> servicioIds() { return servicios.stream().map(Servicio::id).toList(); }
    public boolean cancelada() { return "CANCELADA".equals(estado); }
    public boolean confirmada() { return "CONFIRMADA".equals(estado); }
    public boolean porPreparar() { return "POR_PREPARAR".equals(flujoEstado); }
    public boolean preparado() { return "PREPARADO".equals(flujoEstado); }
    public boolean porCobrar() { return "POR_COBRAR".equals(flujoEstado); }
    public boolean cobrada() { return "COBRADA".equals(flujoEstado); }

    public String estadoTexto() {
        return switch (flujoEstado == null || flujoEstado.isBlank() ? estado : flujoEstado) {
            case "CONFIRMADA" -> "Confirmada";
            case "CANCELADA" -> "Cancelada";
            case "POR_PREPARAR" -> "Por preparar";
            case "PREPARADO" -> "En tratamiento";
            case "POR_COBRAR" -> "Por cobrar";
            case "COBRADA" -> "Cobrada";
            default -> "Por confirmar";
        };
    }

    public String fechaTexto() {
        String dia = fecha().getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.of("es", "MX"));
        return dia + " " + fecha().getDayOfMonth() + " de "
                + fecha().getMonth().getDisplayName(TextStyle.FULL, Locale.of("es", "MX"));
    }

    public String mensajeRecordatorio() {
        return "Hola " + pacienteNombre.split(" ")[0] + ", le recordamos su cita en BioHealthy el "
                + fechaTexto() + " a las " + hora() + " con " + medicoNombre
                + ". ¿Nos confirma su asistencia? Gracias.";
    }

    public String telefonoWhatsapp() {
        String digitos = pacienteTelefono == null ? "" : pacienteTelefono.replaceAll("\\D", "");
        return digitos.length() == 10 ? "52" + digitos : digitos;
    }
}
