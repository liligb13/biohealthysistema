package biohealthy.models;

import java.time.LocalDate;
import java.time.Period;

public record Paciente(long id, String nombre, String direccion, String telefono, String correo,
                       LocalDate nacimiento, String notas) {
    public String expediente() {
        return String.format("%05d", id);
    }

    public Integer edad() {
        return nacimiento == null ? null : Period.between(nacimiento, Clinica.hoy()).getYears();
    }

    public String iniciales() {
        String[] partes = nombre.trim().split("\\s+");
        String a = partes[0].substring(0, 1);
        String b = partes.length > 1 ? partes[1].substring(0, 1) : "";
        return (a + b).toUpperCase();
    }

    public String telefonoWhatsapp() {
        String digitos = telefono == null ? "" : telefono.replaceAll("\\D", "");
        if (digitos.length() == 10) {
            return "52" + digitos;
        }
        return digitos;
    }
}
