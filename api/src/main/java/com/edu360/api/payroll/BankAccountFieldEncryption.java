package com.edu360.api.payroll;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * JDK-only AES-256-GCM field encryption. The key ring contains key identifiers and
 * Base64 key material supplied by the deployment environment/secrets manager:
 * keyId:base64-32-byte-key;previousKeyId:base64-32-byte-key.
 */
@Component
public class BankAccountFieldEncryption {
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final String activeKeyId;
    private final Map<String, SecretKeySpec> keys;

    public BankAccountFieldEncryption(
            @Value("${edu360.security.bank-account.active-key-id:}") String activeKeyId,
            @Value("${edu360.security.bank-account.keys:}") String keyRing) {
        this.activeKeyId = activeKeyId == null ? "" : activeKeyId.trim();
        this.keys = parseKeyRing(keyRing);
        if (!this.activeKeyId.isBlank() && !this.keys.containsKey(this.activeKeyId)) {
            throw new IllegalStateException(
                    "The active bank account encryption key ID is not present in the configured key ring. Contact Security/Platform Operations.");
        }
    }

    public String activeKeyId() {
        return activeKeyId;
    }

    public EncryptedValue encrypt(String accountNumber) {
        String normalized = normalize(accountNumber);
        SecretKeySpec key = keys.get(activeKeyId);
        if (activeKeyId.isBlank() || key == null) {
            throw new IllegalStateException(
                    "Bank account encryption is not configured. Contact Security/Platform Operations.");
        }
        try {
            byte[] nonce = new byte[NONCE_BYTES];
            RANDOM.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            byte[] encrypted = cipher.doFinal(normalized.getBytes(StandardCharsets.UTF_8));
            byte[] combined = ByteBuffer.allocate(nonce.length + encrypted.length)
                    .put(nonce).put(encrypted).array();
            return new EncryptedValue(combined, activeKeyId);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Bank account encryption failed. Contact Security/Platform Operations.");
        }
    }

    public String decrypt(byte[] ciphertext, String keyId) {
        if (ciphertext == null || ciphertext.length < NONCE_BYTES + 16 || keyId == null || keyId.isBlank()) {
            throw new IllegalStateException("Encrypted bank account data is incomplete. Contact Payroll Operations.");
        }
        SecretKeySpec key = keys.get(keyId);
        if (key == null) {
            throw new IllegalStateException("The bank account encryption key is unavailable. Contact Security/Platform Operations.");
        }
        try {
            byte[] nonce = Arrays.copyOfRange(ciphertext, 0, NONCE_BYTES);
            byte[] encrypted = Arrays.copyOfRange(ciphertext, NONCE_BYTES, ciphertext.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Bank account decryption failed. Contact Payroll and Security Operations.");
        }
    }

    public static String lastFour(String accountNumber) {
        String normalized = normalize(accountNumber);
        return normalized.substring(normalized.length() - 4);
    }

    private static String normalize(String accountNumber) {
        if (accountNumber == null) throw new IllegalArgumentException("A bank account number is required.");
        String value = accountNumber.trim();
        if (!value.matches("[0-9]{6,34}")) {
            throw new IllegalArgumentException("Enter a valid bank account number using 6 to 34 digits.");
        }
        return value;
    }

    private static Map<String, SecretKeySpec> parseKeyRing(String keyRing) {
        Map<String, SecretKeySpec> parsed = new LinkedHashMap<>();
        if (keyRing == null || keyRing.isBlank()) return Map.of();
        for (String item : keyRing.split(";")) {
            String[] pair = item.trim().split(":", 2);
            if (pair.length != 2 || !pair[0].matches("[A-Za-z0-9._-]{1,100}")) {
                throw new IllegalStateException("Bank account encryption key configuration is invalid; contact Security/Platform Operations.");
            }
            try {
                byte[] raw = Base64.getDecoder().decode(pair[1]);
                if (raw.length != 32) {
                    throw new IllegalStateException("Bank account encryption keys must be 32 bytes; contact Security/Platform Operations.");
                }
                parsed.put(pair[0], new SecretKeySpec(raw, "AES"));
            } catch (IllegalArgumentException ex) {
                throw new IllegalStateException("Bank account encryption key configuration is invalid; contact Security/Platform Operations.");
            }
        }
        return Map.copyOf(parsed);
    }

    public record EncryptedValue(byte[] ciphertext, String keyId) {
        public EncryptedValue {
            ciphertext = ciphertext.clone();
        }
        @Override
        public byte[] ciphertext() {
            return ciphertext.clone();
        }
    }
}
