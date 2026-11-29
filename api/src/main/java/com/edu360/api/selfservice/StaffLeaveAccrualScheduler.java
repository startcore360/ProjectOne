package com.edu360.api.selfservice;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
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

    public StaffLeaveAccrualScheduler(StaffLeavePolicyService leavePolicies, JdbcTemplate jdbc) {
        this.leavePolicies = leavePolicies;
        this.jdbc = jdbc;
    }

    /** Credits the previous calendar month and annual entitlements beginning this month. */
    @Scheduled(cron = "0 15 1 1 * *", zone = "Asia/Kolkata")
    public void creditScheduledLeave() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        LocalDate monthStart = today.withDayOfMonth(1).minusMonths(1);
        LocalDate monthEnd = monthStart.plusMonths(1).minusDays(1);
        List<Map<String, Object>> policies = jdbc.queryForList("""
                SELECT DISTINCT tenant_id,institution_id,leave_type_id,created_by
                  FROM app.staff_leave_policy WHERE is_active
                """);
        for (Map<String, Object> policy : policies) {
            UUID tenantId = (UUID) policy.get("tenant_id");
            UUID institutionId = (UUID) policy.get("institution_id");
            UUID leaveTypeId = (UUID) policy.get("leave_type_id");
            UUID actorId = (UUID) policy.get("created_by");
            try {
                Boolean monthly = jdbc.queryForObject("""
                        SELECT EXISTS (SELECT 1 FROM app.staff_leave_policy
                         WHERE tenant_id=? AND institution_id=? AND leave_type_id=? AND is_active
                           AND days_per_month IS NOT NULL)
                        """, Boolean.class, tenantId, institutionId, leaveTypeId);
                if (Boolean.TRUE.equals(monthly)) {
                    leavePolicies.runAccrualPeriod(tenantId, institutionId, leaveTypeId,
                            "MONTHLY_ACCRUAL", monthStart, monthEnd, actorId);
                }
                Boolean annual = jdbc.queryForObject("""
                        SELECT EXISTS (SELECT 1 FROM app.staff_leave_policy
                         WHERE tenant_id=? AND institution_id=? AND leave_type_id=? AND is_active
                           AND days_per_year IS NOT NULL AND leave_year_start_month=?)
                        """, Boolean.class, tenantId, institutionId, leaveTypeId, today.getMonthValue());
                if (Boolean.TRUE.equals(annual)) {
                    LocalDate yearStart = today.withDayOfMonth(1);
                    leavePolicies.runAccrualPeriod(tenantId, institutionId, leaveTypeId,
                            "YEARLY_ENTITLEMENT", yearStart, yearStart.plusYears(1).minusDays(1), actorId);
                }
            } catch (RuntimeException ex) {
                // Do not log staff names, leave reasons, exception payloads or other personal data.
                log.error("A scheduled leave credit did not complete. An Admin should review the run and contact EDU 360 support.");
            }
        }
    }
}
