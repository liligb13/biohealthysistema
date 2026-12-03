package biohealthy.tools;

import biohealthy.services.SecretCipher;

/** Imprime una clave nueva de 256 bits para BIOHEALTHY_TOTP_KEY. Ejecútalo una sola vez y guarda la clave. */
public final class GenerateKey {
    private GenerateKey() {
    }

    public static void main(String[] args) {
        System.out.println(SecretCipher.generateKey());
    }
}
