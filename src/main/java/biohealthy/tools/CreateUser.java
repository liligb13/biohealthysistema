package biohealthy.tools;

import biohealthy.services.AuthDatabase;

import java.io.Console;
import java.sql.SQLException;
import java.util.Locale;

public final class CreateUser {
    private CreateUser() {
    }

    public static void main(String[] args) throws Exception {
        Console console = System.console();
        if (console == null) {
            throw new IllegalStateException(
                    "Ejecuta esta herramienta desde una terminal real para ocultar la contraseña al escribirla.");
        }

        String username = console.readLine("Usuario: ");
        String email = console.readLine("Correo: ");
        String role = console.readLine("Tipo (RESPONSABLE, MEDICO, ENFERMERA, ADMIN): ").trim().toUpperCase(Locale.ROOT);
        char[] password = console.readPassword(
                "Contraseña (8-16 caracteres, mayúscula, número y carácter especial): ");

        try {
            AuthDatabase database = new AuthDatabase();
            database.createUser(username, email, role, password);
            console.printf("%nCuenta creada.%n");
            console.printf("El autenticador se configura al iniciar sesión por primera vez: el sistema mostrará un QR%n");
            console.printf("para Google Authenticator (esa pantalla solo aparece hasta confirmar el primer código).%n");
        } catch (SQLException exception) {
            if (exception.getMessage() != null && exception.getMessage().contains("UNIQUE")) {
                throw new IllegalArgumentException("Ese usuario o correo ya está registrado.");
            }
            throw exception;
        } finally {
            java.util.Arrays.fill(password, '\0');
        }
    }
}
