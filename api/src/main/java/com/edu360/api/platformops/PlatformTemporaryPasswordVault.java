package com.edu360.api.platformops;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.edu360.api.auth.TemporaryPasswordVault;

/**
 * WHAT: the platform twin of {@link TemporaryPasswordVault} (TPA-16): keeps the temporary password of a platform
 * user, or of an institution's first admin, encrypted in platform.temp_credential until they set their own.
 * HOW: same AES-256-GCM key and 7 day limit; written through the edu_platform connection because edu_app has no
 * access to the platform schema. With no key set the vault is off and nothing is stored.
 */
@Component
public class PlatformTemporaryPasswordVault {

    public static final String PLATFORM_USER = "PLATFORM_USER";
    public static final String TENANT_ADMIN = "TENANT_ADMIN";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final SecretKeySpec key;

    public PlatformTemporaryPasswordVault(@Qualifier("platformDataSource") DataSource platformDataSource,
                                          @Value("${edu360.security.temp-password.key:}") String base64Key) {
        this.jdbc = new JdbcTemplate(platformDataSource);
        this.key = base64Key == null || base64Key.isBlank() ? null
                : new SecretKeySpec(Base64.getDecoder().decode(base64Key.trim()), "AES");
    }

    public boolean enabled() {
        return key != null;
    }

    public void store(String kind, UUID subjectId, UUID userAccountId, UUID actorId, String password) {
        if (key == null || password == null) {
            return;
        }
        byte[] nonce = new byte[12];
        RANDOM.nextBytes(nonce);
        jdbc.update("""
                INSERT INTO platform.temp_credential (kind, subject_id, user_account_id, ciphertext, nonce, created_by, created_at, expires_at)
                VALUES (?, ?, ?, ?, ?, ?, now(), ?)
                ON CONFLICT (kind, subject_id) DO UPDATE SET user_account_id = EXCLUDED.user_account_id,
                  ciphertext = EXCLUDED.ciphertext, nonce = EXCLUDED.nonce, created_by = EXCLUDED.created_by,
                  created_at = now(), expires_at = EXCLUDED.expires_at
                """, kind, subjectId, userAccountId, crypt(Cipher.ENCRYPT_MODE, password.getBytes(StandardCharsets.UTF_8), nonce),
                nonce, actorId, Timestamp.from(Instant.now().plus(TemporaryPasswordVault.KEEP_FOR)));
    }

    public Optional<String> reveal(String kind, UUID subjectId) {
        if (key == null) {
            return Optional.empty();
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT ciphertext, nonce FROM platform.temp_credential WHERE kind = ? AND subject_id = ? AND expires_at > now()",
                kind, subjectId);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new String(crypt(Cipher.DECRYPT_MODE, (byte[]) rows.get(0).get("ciphertext"),
                (byte[]) rows.get(0).get("nonce")), StandardCharsets.UTF_8));
    }

    public void clear(String kind, UUID subjectId) {
        jdbc.update("DELETE FROM platform.temp_credential WHERE kind = ? AND subject_id = ?", kind, subjectId);
    }

    /** A first admin set their own password in their institution. */
    public void clearForAccount(UUID userAccountId) {
        jdbc.update("DELETE FROM platform.temp_credential WHERE kind = ? AND user_account_id = ?", TENANT_ADMIN, userAccountId);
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
