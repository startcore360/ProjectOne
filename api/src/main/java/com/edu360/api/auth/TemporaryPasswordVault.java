package com.edu360.api.auth;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * WHAT: keeps a temporary password, encrypted, until the person sets their own (TPA-16).
 * HOW: AES-256-GCM, the key comes from the environment and never sits in the database; the row lives in
 * app.temp_credential under tenant row-level security and is removed at the first password change or after 7 days.
 * WHY: an admin who loses the printed or shown password can read it again instead of resetting. Passwords the
 * person chooses are never stored. With no key configured the vault stays off and everything works as before.
 */
@Component
public class TemporaryPasswordVault {

    public static final Duration KEEP_FOR = Duration.ofDays(7);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final NamedParameterJdbcTemplate jdbc;
    private final SecretKeySpec key;

    public TemporaryPasswordVault(NamedParameterJdbcTemplate jdbc,
                                  @Value("${edu360.security.temp-password.key:}") String base64Key) {
        this.jdbc = jdbc;
        SecretKeySpec parsed = null;
        if (base64Key != null && !base64Key.isBlank()) {
            byte[] raw = Base64.getDecoder().decode(base64Key.trim());
            if (raw.length != 32) {
                throw new IllegalStateException("The temporary password key must be 32 bytes (base64).");
            }
            parsed = new SecretKeySpec(raw, "AES");
        }
        this.key = parsed;
    }

    public boolean enabled() {
        return key != null;
    }

    /** Remembers the password just given to this account. Does nothing when the vault is off. */
    public void store(UUID tenantId, UUID userAccountId, UUID actorId, String password) {
        if (key == null || password == null) {
            return;
        }
        byte[] nonce = new byte[12];
        RANDOM.nextBytes(nonce);
        jdbc.update("""
                INSERT INTO app.temp_credential (tenant_id, user_account_id, ciphertext, nonce, created_by, created_at, expires_at)
                VALUES (:t, :u, :c, :n, :a, now(), :e)
                ON CONFLICT (tenant_id, user_account_id)
                DO UPDATE SET ciphertext = EXCLUDED.ciphertext, nonce = EXCLUDED.nonce, created_by = EXCLUDED.created_by,
                              created_at = now(), expires_at = EXCLUDED.expires_at
                """, Map.of("t", tenantId, "u", userAccountId, "c", crypt(Cipher.ENCRYPT_MODE, password.getBytes(StandardCharsets.UTF_8), nonce),
                        "n", nonce, "a", actorId == null ? new UUID(0, 0) : actorId, "e", java.sql.Timestamp.from(Instant.now().plus(KEEP_FOR))));
    }

    /** The password, only while it has not expired and the person has not set their own. */
    public Optional<String> reveal(UUID tenantId, UUID userAccountId) {
        if (key == null) {
            return Optional.empty();
        }
        var rows = jdbc.queryForList("""
                SELECT ciphertext, nonce FROM app.temp_credential
                 WHERE tenant_id = :t AND user_account_id = :u AND expires_at > now()
                """, Map.of("t", tenantId, "u", userAccountId));
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        byte[] plain = crypt(Cipher.DECRYPT_MODE, (byte[]) rows.get(0).get("ciphertext"), (byte[]) rows.get(0).get("nonce"));
        return Optional.of(new String(plain, StandardCharsets.UTF_8));
    }

    /** True when a usable temporary password is kept for this account. */
    public boolean exists(UUID tenantId, UUID userAccountId) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM app.temp_credential WHERE tenant_id = :t AND user_account_id = :u AND expires_at > now()
                """, Map.of("t", tenantId, "u", userAccountId), Integer.class);
        return count != null && count > 0;
    }

    /** Called when the person sets their own password, and when the account is closed. */
    public void clear(UUID tenantId, UUID userAccountId) {
        jdbc.update("DELETE FROM app.temp_credential WHERE tenant_id = :t AND user_account_id = :u",
                Map.of("t", tenantId, "u", userAccountId));
    }

    private byte[] crypt(int mode, byte[] data, byte[] nonce) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, key, new GCMParameterSpec(128, nonce));
            return cipher.doFinal(data);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("The temporary password could not be processed.", ex);
        }
    }
}
