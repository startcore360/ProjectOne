package com.edu360.api.selfservice;

import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.tenant.TenantState;
import java.time.LocalDate;
import java.time.DateTimeException;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class StaffLeaveAccrualScheduler {
    private final StaffLeavePolicyService leavePolicies;
    private final JdbcTemplate jdbc;
    private final TenantRepository tenants;

    public StaffLeaveAccrualScheduler(
            StaffLeavePolicyService leavePolicies, JdbcTemplate jdbc, TenantRepository tenants) {
        this.leavePolicies = leavePolicies;
        this.jdbc = jdbc;
        this.tenants = tenants;
    }

    /** Runs each active tenant under its own verified routing and RLS context. */
    @Scheduled(cron = "0 */15 * * * *", zone = "Asia/Kolkata")
    public void creditScheduledLeave() {
        // platform.tenant is read before a tenant context is set; no app.* tenant rows are read here.
        List<Tenant> activeTenants = tenants.findAllByOrderByTenantNameAsc().stream()
                .filter(tenant -> tenant.getState() == TenantState.ACTIVE || tenant.getState() == TenantState.TRIAL)
                .toList();
        long startedAt = System.nanoTime();
        int tenantsProcessed = 0, policiesProcessed = 0, failed = 0;
        for (Tenant tenant : activeTenants) {
            ZoneId tenantZone;
            try {
                tenantZone = ZoneId.of(tenant.getTimeZone());
            } catch (DateTimeException ex) {
                failed++;
                log.error("A tenant has an invalid time zone. Correct the institution time-zone setting and contact EDU 360 support.");
                continue;
            }
            LocalDate today = LocalDate.now(tenantZone);
            LocalTime localTime = LocalTime.now(tenantZone);
            if (today.getDayOfMonth() != 1 || localTime.getHour() != 1 || localTime.getMinute() != 15) continue;
            tenantsProcessed++;
            LocalDate monthStart = today.withDayOfMonth(1).minusMonths(1);
            LocalDate monthEnd = monthStart.plusMonths(1).minusDays(1);
            TenantContext.set(tenant.getTenantId(), tenant.getIsolationMode(), tenant.getDbConnectionRef(),
                    "ALL", Set.of(), null, null);
            try {
                List<Map<String, Object>> policies = jdbc.queryForList("""
                        SELECT DISTINCT institution_id,leave_type_id,created_by
                          FROM app.staff_leave_policy WHERE is_active
                        """);
                policiesProcessed += policies.size();
                for (Map<String, Object> policy : policies) {
                    UUID institutionId = (UUID) policy.get("institution_id");
                    UUID leaveTypeId = (UUID) policy.get("leave_type_id");
                    UUID actorId = (UUID) policy.get("created_by");
                    try {
                        Boolean monthly = jdbc.queryForObject("""
                                SELECT EXISTS (SELECT 1 FROM app.staff_leave_policy
                                 WHERE institution_id=? AND leave_type_id=? AND is_active
                                   AND days_per_month IS NOT NULL)
                                """, Boolean.class, institutionId, leaveTypeId);
                        if (Boolean.TRUE.equals(monthly)) {
                            leavePolicies.runAccrualPeriod(tenant.getTenantId(), institutionId, leaveTypeId,
                                    "MONTHLY_ACCRUAL", monthStart, monthEnd, actorId);
                        }
                        Boolean annual = jdbc.queryForObject("""
                                SELECT EXISTS (SELECT 1 FROM app.staff_leave_policy
                                 WHERE institution_id=? AND leave_type_id=? AND is_active
                                   AND days_per_year IS NOT NULL AND leave_year_start_month=?)
                                """, Boolean.class, institutionId, leaveTypeId, today.getMonthValue());
                        if (Boolean.TRUE.equals(annual)) {
                            LocalDate yearStart = today.withDayOfMonth(1);
                            leavePolicies.runAccrualPeriod(tenant.getTenantId(), institutionId, leaveTypeId,
                                    "YEARLY_ENTITLEMENT", yearStart, yearStart.plusYears(1).minusDays(1), actorId);
                        }
                    } catch (RuntimeException ex) {
                        failed++;
                        log.error("A scheduled leave credit did not complete. An Admin should review the run and contact EDU 360 support.");
                    }
                }
            } catch (RuntimeException ex) {
                failed++;
                log.error("Scheduled leave credits could not be loaded for an institution. Contact EDU 360 support.");
            } finally {
                TenantContext.clear();
            }
        }
        log.info("event=scheduled_job_run job=staff_leave_accrual tenants={} policies={} failed={} duration_ms={}",
                tenantsProcessed, policiesProcessed, failed, (System.nanoTime()-startedAt)/1_000_000);
    }
}
