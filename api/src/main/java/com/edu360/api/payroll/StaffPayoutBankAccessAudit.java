package com.edu360.api.payroll;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Writes full payout-account disclosure evidence without storing bank details or amounts. */
@Component
public class StaffPayoutBankAccessAudit {
    private final JdbcTemplate jdbc;
    public StaffPayoutBankAccessAudit(JdbcTemplate jdbc) { this.jdbc=jdbc; }

    @Transactional
    public void record(UUID tenantId,UUID institutionId,UUID staffProfileId,UUID viewerId,String kind) {
        if (!java.util.Set.of("STAFF_SELF_VIEW","BANK_EXPORT").contains(kind))
            throw new IllegalArgumentException("Unsupported payout-account access audit kind.");
        jdbc.update("""
                INSERT INTO app.staff_payout_bank_access_audit
                  (tenant_id,staff_payout_bank_access_audit_id,institution_id,staff_profile_id,viewer_user_id,access_kind)
                VALUES (?,?,?,?,?,?)
                """,tenantId,UUID.randomUUID(),institutionId,staffProfileId,viewerId,kind);
    }
}
