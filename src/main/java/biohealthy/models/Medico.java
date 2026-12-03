package biohealthy.models;

public record Medico(long id, String nombre, String cedula, String color, boolean activo) {
    public Medico {
        if (color == null || !color.matches("#[0-9A-Fa-f]{6}")) {
            throw new IllegalArgumentException("Color inválido: " + color);
        }
    }

    public String corto() {
        String[] partes = nombre.split(" ");
        return partes.length >= 3 ? partes[0] + " " + partes[1] : nombre;
    }
}
