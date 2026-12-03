package biohealthy.models;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

public class PacienteForm {
    private String nombre = "";
    private String direccion = "";
    private String telefono = "";
    private String correo = "";
    private String nacimiento = "";
    private String notas = "";

    public String getNombre() { return nombre; }
    public void setNombre(String valor) { nombre = limpiar(valor); }
    public String getDireccion() { return direccion; }
    public void setDireccion(String valor) { direccion = limpiar(valor); }
    public String getTelefono() { return telefono; }
    public void setTelefono(String valor) { telefono = limpiar(valor); }
    public String getCorreo() { return correo; }
    public void setCorreo(String valor) { correo = limpiar(valor); }
    public String getNacimiento() { return nacimiento; }
    public void setNacimiento(String valor) { nacimiento = limpiar(valor); }
    public String getNotas() { return notas; }
    public void setNotas(String valor) { notas = limpiar(valor); }

    private static String limpiar(String valor) {
        return valor == null ? "" : valor.trim().replaceAll("\\s+", " ");
    }

    public static PacienteForm de(Paciente paciente) {
        PacienteForm form = new PacienteForm();
        form.setNombre(paciente.nombre());
        form.setDireccion(paciente.direccion());
        form.setTelefono(paciente.telefono());
        form.setCorreo(paciente.correo());
        form.setNacimiento(paciente.nacimiento() == null ? "" : paciente.nacimiento().toString());
        form.setNotas(paciente.notas());
        return form;
    }

    public LocalDate fechaNacimiento() {
        if (nacimiento.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(nacimiento);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    public List<String> errores() {
        List<String> errores = new ArrayList<>();
        if (nombre.length() < 3) {
            errores.add("Escribe el nombre completo del paciente.");
        }
        if (nombre.length() > 120) {
            errores.add("El nombre es demasiado largo.");
        }
        int digitos = telefono.replaceAll("\\D", "").length();
        if (digitos < 10 || digitos > 13) {
            errores.add("El teléfono debe tener 10 dígitos (con lada). Se usa para avisar de la cita.");
        }
        if (!correo.isEmpty() && !correo.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            errores.add("El correo no parece válido (ejemplo: nombre@correo.com). Puedes dejarlo vacío.");
        }
        if (!nacimiento.isEmpty()) {
            LocalDate fecha = fechaNacimiento();
            if (fecha == null || fecha.isAfter(Clinica.hoy()) || fecha.isBefore(LocalDate.of(1900, 1, 1))) {
                errores.add("La fecha de nacimiento no es válida.");
            }
        }
        if (direccion.length() > 200 || notas.length() > 500) {
            errores.add("La dirección o las notas son demasiado largas.");
        }
        return errores;
    }
}
