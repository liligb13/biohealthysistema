package biohealthy.tools;

import biohealthy.services.SecretCipher;

public final class GenerateKey {
    private GenerateKey() {
    }

    public static void main(String[] args) {
        System.out.println(SecretCipher.generateKey());
    }
}
