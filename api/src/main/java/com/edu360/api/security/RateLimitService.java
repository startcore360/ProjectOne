package com.edu360.api.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Component;

import com.edu360.api.exception.ApiException;

/**
 * Tenant-aware rate limiting backed by the shared counter function of SQL 97 (corrected in SQL 166).
 *
 * WHY these numbers: every sign-in counts, also a correct one, and a two-step sign-in counts twice. A whole
 * school often shares one public address, so the per-address limits are high and only stop floods. Wrong
 * passwords are stopped earlier by Keycloak, which pauses an account after 5 failures.
 */
@Component
public class RateLimitService {
    private static final String RATE_LIMIT_MESSAGE =
            "The request was paused because this account or network sent too many requests in a short time. "
            + "Wait before trying again. If the activity was not yours or the problem continues, contact your institution Admin.";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    @Autowired
    public RateLimitService(@Qualifier("sharedDataSource") DataSource sharedDataSource) {
        this.jdbc = new JdbcTemplate(sharedDataSource);
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(sharedDataSource));
    }

    /** Test seam; production always uses the shared platform datasource constructor above. */
    RateLimitService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.transaction = null;
    }

    public void checkLogin(String accountIdentifier, String host, String remoteAddress) {
        String tenantHost = safe(host);
        boolean accountAllowed = consume("LOGIN_ACCOUNT", null, tenantHost + "|" + safe(accountIdentifier), 900, 20);
        boolean addressAllowed = consume("LOGIN_ADDRESS", null, tenantHost + "|" + safe(remoteAddress), 900, 300);
        if (!accountAllowed) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                    "Sign-in is temporarily paused because this account has had too many attempts. Wait 15 minutes and try again. "
                    + "If you did not make these attempts or still cannot sign in, contact your institution Admin.");
        }
        if (!addressAllowed) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                    "Sign-in is temporarily paused because this network address has had too many attempts. Wait 15 minutes and try again. "
                    + "If the problem continues, contact your institution Admin.");
        }
    }

    public void checkPasswordReset(UUID tenantId, UUID accountId, String remoteAddress) {
        checkPair("PASSWORD_RESET_ACCOUNT", accountId.toString(), 3600, 5,
                "PASSWORD_RESET_ADDRESS", safe(remoteAddress), 3600, 200, tenantId);
    }

    public void checkFileUpload(UUID tenantId, UUID accountId, String remoteAddress) {
        checkPair("FILE_UPLOAD_ACCOUNT", accountId.toString(), 60, 30,
                "FILE_UPLOAD_ADDRESS", safe(remoteAddress), 60, 300, tenantId);
    }

    public void checkBulkImport(UUID tenantId, UUID accountId, String remoteAddress) {
        checkPair("BULK_IMPORT_ACCOUNT", accountId.toString(), 3600, 30,
                "BULK_IMPORT_ADDRESS", safe(remoteAddress), 3600, 100, tenantId);
    }

    public void checkMessageDispatch(UUID tenantId, UUID accountId, String remoteAddress) {
        checkPair("MESSAGE_DISPATCH_ACCOUNT", accountId.toString(), 60, 10,
                "MESSAGE_DISPATCH_ADDRESS", safe(remoteAddress), 60, 100, tenantId);
    }

    public void checkPublicCertificate(String host, String remoteAddress) {
        if (!consume("PUBLIC_CERTIFICATE", null, safe(host) + "|" + safe(remoteAddress), 60, 20)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                    "Certificate verification is temporarily paused because this network has made too many checks. "
                    + "Wait a minute and try again. If you still need help, contact the issuing institution.");
        }
    }

    public void checkPair(String firstScope, String firstSubject, int firstWindow, int firstLimit,
            String secondScope, String secondSubject, int secondWindow, int secondLimit, UUID tenantId) {
        boolean firstAllowed = consume(firstScope, tenantId, firstSubject, firstWindow, firstLimit);
        boolean secondAllowed = consume(secondScope, tenantId, secondSubject, secondWindow, secondLimit);
        if (!firstAllowed || !secondAllowed) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", RATE_LIMIT_MESSAGE);
        }
    }

    private boolean consume(String scope, UUID tenantId, String subject, int windowSeconds, int limit) {
        String subjectHash = sha256((tenantId == null ? "PUBLIC" : tenantId.toString())
                + "|" + scope + "|" + subject);
        try {
            Map<String, Object> result = executeOnSharedPlatformDatabase(tenantId, () -> jdbc.queryForMap(
                    "SELECT allowed, remaining, retry_after_seconds FROM platform.fn_rate_limit_allow(?,?,?,?,?)",
                    tenantId, scope, subjectHash, windowSeconds, limit));
            return Boolean.TRUE.equals(result.get("allowed"));
        } catch (DataAccessException | TransactionException ex) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "RATE_LIMIT_UNAVAILABLE",
                    "The request could not be processed because the security request limit is unavailable. "
                    + "Try again shortly. If the problem continues, contact Platform Operations.");
        }
    }

    public long cleanupExpiredBuckets() {
        try {
            Long removed = executeOnSharedPlatformDatabase(null,
                    () -> jdbc.queryForObject("SELECT platform.fn_rate_limit_cleanup()", Long.class));
            return removed == null ? 0 : removed;
        } catch (DataAccessException | TransactionException ex) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "RATE_LIMIT_CLEANUP_UNAVAILABLE",
                    "Expired security counters could not be cleaned. Contact Platform Operations.");
        }
    }

    private <T> T executeOnSharedPlatformDatabase(UUID tenantId, java.util.function.Supplier<T> work) {
        if (transaction == null) return work.get();
        return transaction.execute(status -> {
            jdbc.queryForObject("SELECT set_config('app.tenant_id', ?, true)", String.class,
                    tenantId == null ? "" : tenantId.toString());
            return work.get();
        });
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is not available in this Java runtime.", impossible);
        }
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "UNKNOWN" : value.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
