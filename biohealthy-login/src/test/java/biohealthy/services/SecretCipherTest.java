package biohealthy.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SecretCipherTest {
    private static SecretCipher cipherWithKeyByte(int value) {
        byte[] key = new byte[32];
        java.util.Arrays.fill(key, (byte) value);
        return new SecretCipher(key);
    }

    @Test
    void encryptsAndDecrypts() {
        SecretCipher cipher = cipherWithKeyByte(1);
        String stored = cipher.encrypt("JBSWY3DPEHPK3PXP");
        assertTrue(stored.startsWith("v1:"));
        assertEquals("JBSWY3DPEHPK3PXP", cipher.decrypt(stored));
    }

    @Test
    void sameTextProducesDifferentCiphertext() {
        SecretCipher cipher = cipherWithKeyByte(1);
        assertNotEquals(cipher.encrypt("JBSWY3DPEHPK3PXP"), cipher.encrypt("JBSWY3DPEHPK3PXP"));
    }

    @Test
    void wrongKeyOrTamperedDataFails() {
        String stored = cipherWithKeyByte(1).encrypt("JBSWY3DPEHPK3PXP");
        assertThrows(IllegalStateException.class, () -> cipherWithKeyByte(2).decrypt(stored));
        String tampered = stored.substring(0, stored.length() - 3) + (stored.endsWith("AAA") ? "BBB" : "AAA");
        assertThrows(IllegalStateException.class, () -> cipherWithKeyByte(1).decrypt(tampered));
    }
}
