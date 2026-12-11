package com.edu360.api.payroll;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.edu360.api.platformops.TenantSystemActorProvisioner;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.tenant.TenantState;

/**
 * Explicit one-off backfill/rotation runner. Activate only in a maintenance window after
 * SQL 98 is applied and a verified pre-change backup exists. It is idempotent and resumable.
 */
@Component
@Profile("bank-encryption-migration")
public class StaffBankAccountEncryptionBackfill implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(StaffBankAccountEncryptionBackfill.class);

    private final TenantRepository tenants;
    private final JdbcTemplate jdbc;
    private final BankAccountFieldEncryption encryption;
    private final TenantSystemActorProvisioner systemActors;
    private final boolean approved;

    public StaffBankAccountEncryptionBackfill(TenantRepository tenants, JdbcTemplate jdbc,
            BankAccountFieldEncryption encryption, TenantSystemActorProvisioner systemActors,
            @Value("${edu360.security.bank-account.backfill-approved:false}") boolean approved) {
        this.tenants = tenants;
        this.jdbc = jdbc;
        this.encryption = encryption;
        this.systemActors = systemActors;
        this.approved = approved;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!approved) {
            throw new IllegalStateException(
                    "Bank encryption migration was not approved. Set EDU360_BANK_ENCRYPTION_BACKFILL_APPROVED=true after backup and change approval.");
        }
        int tenantsChecked = 0, rowsEncrypted = 0;
        for (Tenant tenant : tenants.findAllByOrderByTenantNameAsc()) {
            if (tenant.getState() != TenantState.ACTIVE && tenant.getState() != TenantState.TRIAL) continue;
            try {
                TenantContext.set(tenant.getTenantId(), tenant.getIsolationMode(), tenant.getDbConnectionRef(),
                        "ALL", Set.of(), "SYSTEM", ScopeType.TENANT);
                systemActors.ensureActive(tenant.getTenantId());
                List<BankRow> rows = jdbc.query("""
                        SELECT staff_payout_bank_revision_id, account_number,
                               account_number_ciphertext, account_number_key_id
                          FROM app.staff_payout_bank_revision
                         WHERE account_number IS NOT NULL
                            OR (account_number_ciphertext IS NOT NULL
                                AND account_number_key_id IS DISTINCT FROM ?)
                         ORDER BY staff_payout_bank_revision_id
                        """, (rs, row) -> new BankRow(
                                rs.getObject("staff_payout_bank_revision_id", UUID.class),
                                rs.getString("account_number"), rs.getBytes("account_number_ciphertext"),
                                rs.getString("account_number_key_id")), encryption.activeKeyId());
                for (BankRow row : rows) {
                    String plaintext = row.legacyPlaintext() != null
                            ? row.legacyPlaintext()
                            : encryption.decrypt(row.ciphertext(), row.keyId());
                    BankAccountFieldEncryption.EncryptedValue encrypted = encryption.encrypt(plaintext);
                    Boolean changed = jdbc.queryForObject("""
                            SELECT app.fn_staff_payout_bank_encrypt_backfill(?,?,?,?)
                            """, Boolean.class, row.revisionId(), encrypted.ciphertext(), encrypted.keyId(),
                            BankAccountFieldEncryption.lastFour(plaintext));
                    if (!Boolean.TRUE.equals(changed)) {
                        throw new IllegalStateException(
                                "A bank account revision changed during encryption backfill. Stop and contact Payroll Operations.");
                    }
                    rowsEncrypted++;
                }
                Long plaintextRows = jdbc.queryForObject("""
                        SELECT count(*) FROM app.staff_payout_bank_revision WHERE account_number IS NOT NULL
                        """, Long.class);
                if (plaintextRows != null && plaintextRows > 0) {
                    throw new IllegalStateException(
                            "Plaintext payout account rows remain after the backfill. Do not resume payroll; contact Security/Payroll Operations.");
                }
                tenantsChecked++;
            } catch (RuntimeException ex) {
                log.error("Bank account encryption backfill stopped for an eligible tenant. No account data was logged.");
                throw ex;
            } finally {
                TenantContext.clear();
            }
        }
        log.info("Bank account encryption backfill completed: tenants_checked={}, rows_encrypted={}",
                tenantsChecked, rowsEncrypted);
    }

    public static String activationProfile() {
        return "prod,bank-encryption-migration";
    }

    private record BankRow(UUID revisionId, String legacyPlaintext, byte[] ciphertext, String keyId) { }
}
