package com.edu360.api.governance.service;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.tenant.TenantState;

/**
 * Tenant-local grievance escalation worker. The existing PO-T05 case read guard and
 * confidentiality policies are intentionally untouched; this worker only appends a
 * system-attributed escalation action for due, unresolved cases.
 */
@Component
public class GrievanceEscalationJob {
    private static final Logger log = LoggerFactory.getLogger(GrievanceEscalationJob.class);
    private final TenantRepository tenants;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    @Autowired
    public GrievanceEscalationJob(TenantRepository tenants, JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager) {
        this.tenants = tenants;
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    GrievanceEscalationJob(JdbcTemplate jdbc) {
        this.tenants = null;
        this.jdbc = jdbc;
        this.transactions = null;
    }

    @Scheduled(cron = "0 */15 * * * *", zone = "UTC")
    public void escalateTenantGrievances() {
        long startedAt = System.nanoTime();
        int tenantsProcessed = 0, institutionsProcessed = 0, escalated = 0, failed = 0;
        for (Tenant tenant : tenants.findAllByOrderByTenantNameAsc()) {
            if (tenant.getState() != TenantState.ACTIVE && tenant.getState() != TenantState.TRIAL) continue;
            SecurityContext previous = SecurityContextHolder.getContext();
            try {
                TenantContext.set(tenant.getTenantId(), tenant.getIsolationMode(), tenant.getDbConnectionRef(),
                        "ALL", java.util.Set.of(), "SYSTEM", ScopeType.TENANT);
                UUID systemActor = jdbc.query("""
                    SELECT user_account_id FROM app.user_account
                     WHERE tenant_id=? AND user_type='SYSTEM' AND status='ACTIVE'
                     ORDER BY created_at LIMIT 1
                    """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenant.getTenantId());
                if (systemActor == null) {
                    failed++;
                    log.warn("C16 grievance escalation skipped tenant: missing SYSTEM actor; skipped=1.");
                    continue;
                }
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(new UsernamePasswordAuthenticationToken(
                        new TenantPrincipal(tenant.getTenantId(), systemActor, UserType.SYSTEM,
                                "Grievance escalation job", false), null, List.of()));
                SecurityContextHolder.setContext(context);
                tenantsProcessed++;
                List<UUID> institutions = jdbc.query("""
                    SELECT DISTINCT institution_id FROM app.grievance_case
                     WHERE tenant_id=? AND escalated_at IS NULL
                       AND escalation_due_at<=now() AND status NOT IN ('RESOLVED','DISMISSED')
                     ORDER BY institution_id
                    """, (rs, row) -> rs.getObject(1, UUID.class), tenant.getTenantId());
                for (UUID institutionId : institutions) {
                    try {
                        Integer count = transactions.execute(status ->
                                escalateInstitution(tenant.getTenantId(), institutionId, systemActor));
                        escalated += count == null ? 0 : count;
                        institutionsProcessed++;
                    } catch (RuntimeException ex) {
                        failed++;
                        log.warn("C16 grievance escalation institution processing failed; failed=1.");
                    }
                }
            } catch (RuntimeException ex) {
                failed++;
                log.warn("C16 grievance escalation tenant processing failed; failed=1.");
            } finally {
                SecurityContextHolder.setContext(previous);
                TenantContext.clear();
            }
        }
        log.info("event=scheduled_job_run job=grievance_escalation tenants={} institutions={} escalated={} failed={} duration_ms={}",
                tenantsProcessed, institutionsProcessed, escalated, failed, (System.nanoTime()-startedAt)/1_000_000);
    }

    int escalateInstitution(UUID tenantId, UUID institutionId, UUID systemActor) {
        List<UUID> due = jdbc.query("""
            SELECT grievance_case_id FROM app.grievance_case
             WHERE tenant_id=? AND institution_id=? AND escalation_due_at<=now()
               AND escalated_at IS NULL AND status NOT IN ('RESOLVED','DISMISSED')
             ORDER BY escalation_due_at,submitted_at
             FOR UPDATE
            """, (rs, row) -> rs.getObject(1, UUID.class), tenantId, institutionId);
        int count = 0;
        for (UUID caseId : due) {
            int changed = jdbc.update("""
                UPDATE app.grievance_case
                   SET escalated_at=now(),updated_at=now(),updated_by=?,row_version=row_version+1
                 WHERE tenant_id=? AND institution_id=? AND grievance_case_id=?
                   AND escalated_at IS NULL AND escalation_due_at<=now()
                   AND status NOT IN ('RESOLVED','DISMISSED')
                """, systemActor, tenantId, institutionId, caseId);
            if (changed != 1) continue;
            jdbc.update("""
                INSERT INTO app.grievance_action
                  (tenant_id,grievance_action_id,grievance_case_id,action_type,action_notes,
                   action_at,performed_by_user_id,created_by)
                VALUES (?,?,?,'ESCALATED',
                        'Case escalated automatically after the institution response period elapsed.',
                        now(),?,?)
                """, tenantId, UUID.randomUUID(), caseId, systemActor, systemActor);
            count++;
        }
        return count;
    }
}
