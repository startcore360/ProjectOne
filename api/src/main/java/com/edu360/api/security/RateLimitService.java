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
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Component;

import com.edu360.api.exception.ApiException;

/** Tenant-aware rate limiting backed by SQL 97's atomic shared sliding-window function. */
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
        check("LOGIN_ACCOUNT", null, tenantHost + "|" + safe(accountIdentifier), 900, 5,
                "Sign-in is temporarily paused because this account has had too many attempts. Wait 15 minutes and try again. "
                + "If you did not make these attempts or still cannot sign in, contact your institution Admin.");
        check("LOGIN_ADDRESS", null, tenantHost + "|" + safe(remoteAddress), 900, 30,
                "Sign-in is temporarily paused because this network address has had too many attempts. Wait 15 minutes and try again. "
                + "If the problem continues, contact your institution Admin.");
    }

    public void checkPasswordReset(UUID tenantId, UUID accountId, String remoteAddress) {
        check("PASSWORD_RESET_ACCOUNT", tenantId, accountId.toString(), 3600, 5, RATE_LIMIT_MESSAGE);
        check("PASSWORD_RESET_ADDRESS", tenantId, safe(remoteAddress), 3600, 20, RATE_LIMIT_MESSAGE);
    }

    public void checkFileUpload(UUID tenantId, UUID accountId, String remoteAddress) {
        check("FILE_UPLOAD_ACCOUNT", tenantId, accountId.toString(), 60, 30, RATE_LIMIT_MESSAGE);
        check("FILE_UPLOAD_ADDRESS", tenantId, safe(remoteAddress), 60, 60, RATE_LIMIT_MESSAGE);
    }

    public void checkBulkImport(UUID tenantId, UUID accountId, String remoteAddress) {
        check("BULK_IMPORT_ACCOUNT", tenantId, accountId.toString(), 3600, 5, RATE_LIMIT_MESSAGE);
        check("BULK_IMPORT_ADDRESS", tenantId, safe(remoteAddress), 3600, 15, RATE_LIMIT_MESSAGE);
    }

    public void checkMessageDispatch(UUID tenantId, UUID accountId, String remoteAddress) {
        check("MESSAGE_DISPATCH_ACCOUNT", tenantId, accountId.toString(), 60, 10, RATE_LIMIT_MESSAGE);
        check("MESSAGE_DISPATCH_ADDRESS", tenantId, safe(remoteAddress), 60, 30, RATE_LIMIT_MESSAGE);
    }

    public void checkPublicCertificate(String host, String remoteAddress) {
        check("PUBLIC_CERTIFICATE", null, safe(host) + "|" + safe(remoteAddress), 60, 20,
                "Certificate verification is temporarily paused because this network has made too many checks. "
                + "Wait a minute and try again. If you still need help, contact the issuing institution.");
    }

    private void check(String scope, UUID tenantId, String subject, int windowSeconds, int limit, String message) {
        String subjectHash = sha256((tenantId == null ? "PUBLIC" : tenantId.toString())
                + "|" + scope + "|" + subject);
        try {
            Map<String, Object> result = executeOnSharedPlatformDatabase(tenantId, () -> jdbc.queryForMap(
                    "SELECT allowed, remaining, retry_after_seconds FROM platform.fn_rate_limit_allow(?,?,?,?,?)",
                    tenantId, scope, subjectHash, windowSeconds, limit));
            if (!Boolean.TRUE.equals(result.get("allowed"))) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", message);
            }
        } catch (DataAccessException ex) {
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
        } catch (DataAccessException ex) {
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
