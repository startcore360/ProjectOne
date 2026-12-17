package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Base64;

import org.junit.jupiter.api.Test;

class BankAccountFieldEncryptionTest {
    private static final String OLD_KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final byte[] NEW_KEY_BYTES = new byte[32];
    static { NEW_KEY_BYTES[0] = 1; }
    private static final String NEW_KEY = Base64.getEncoder().encodeToString(NEW_KEY_BYTES);

    @Test
    void encryptsAndDecryptsWithAuthenticatedEncryptionWithoutPlaintextInCiphertext() {
        BankAccountFieldEncryption encryption = new BankAccountFieldEncryption("k1", "k1:" + OLD_KEY);
        String accountNumber = "1234567890123456";

        var encrypted = encryption.encrypt(accountNumber);

        assertEquals("k1", encrypted.keyId());
        assertEquals(accountNumber, encryption.decrypt(encrypted.ciphertext(), encrypted.keyId()));
        assertFalse(new String(encrypted.ciphertext(), java.nio.charset.StandardCharsets.ISO_8859_1)
                .contains(accountNumber));
        assertFalse(encrypted.toString().contains(accountNumber));
        assertEquals("3456", BankAccountFieldEncryption.lastFour(accountNumber));
    }

    @Test
    void supportsKeyRotationByKeepingOldKeyIdsForDecryption() {
        BankAccountFieldEncryption beforeRotation = new BankAccountFieldEncryption("old", "old:" + OLD_KEY);
        var oldValue = beforeRotation.encrypt("1234567890123456");
        BankAccountFieldEncryption afterRotation = new BankAccountFieldEncryption(
                "new", "old:" + OLD_KEY + ";new:" + NEW_KEY);

        assertEquals("1234567890123456", afterRotation.decrypt(oldValue.ciphertext(), oldValue.keyId()));
        var newValue = afterRotation.encrypt("1234567890123456");
        assertEquals("new", newValue.keyId());
        assertEquals("1234567890123456", afterRotation.decrypt(newValue.ciphertext(), newValue.keyId()));
    }

    @Test
    void rejectsUnknownKeyIdsAndTamperedCiphertext() {
        BankAccountFieldEncryption encryption = new BankAccountFieldEncryption("k1", "k1:" + OLD_KEY);
        var encrypted = encryption.encrypt("1234567890123456");
        byte[] tampered = encrypted.ciphertext();
        tampered[tampered.length - 1] ^= 1;

        assertThrows(IllegalStateException.class, () -> encryption.decrypt(encrypted.ciphertext(), "missing"));
        assertThrows(IllegalStateException.class, () -> encryption.decrypt(tampered, "k1"));
    }
}
