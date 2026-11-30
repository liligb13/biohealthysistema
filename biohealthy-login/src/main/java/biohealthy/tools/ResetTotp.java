package biohealthy.tools;

import biohealthy.services.AuthDatabase;

import java.io.Console;

public final class ResetTotp {
    private ResetTotp() {
    }

    public static void main(String[] args) throws Exception {
        Console console = System.console();
        if (console == null) {
            throw new IllegalStateException("Ejecuta esta herramienta desde una terminal real.");
        }
        String identifier = console.readLine("Usuario o correo: ");
        String secret = new AuthDatabase().resetTotp(identifier);
        if (secret == null) {
            console.printf("No existe ese usuario.%n");
        } else {
            console.printf("Listo. En su próximo inicio de sesión el sistema mostrará un QR nuevo para Google Authenticator.%n");
        }
    }
}
