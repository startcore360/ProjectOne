package com.edu360.api.payroll;

import com.edu360.api.exception.BusinessRuleViolationException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * UD-52: a payroll month is not sent for approval, and not approved, while approved leave of that month has unpaid
 * days that HR has not confirmed. Preparing a payroll and sending it back stay possible. Leave approved before
 * migration 174 never counts here (loss_of_pay_confirm_required is false).
 */
final class UnpaidLeaveGate {
    private record Unconfirmed(LocalDate month, long requests, BigDecimal days) {}

    private UnpaidLeaveGate() {}

    static void requireConfirmed(JdbcTemplate jdbc, UUID tenantId, UUID payrollRunId, String nextStep) {
        List<Unconfirmed> rows = jdbc.query("""
                SELECT r.payroll_month,count(*),sum(lr.loss_of_pay_days)
                  FROM app.payroll_run r
                  JOIN app.leave_request lr ON lr.tenant_id=r.tenant_id AND lr.for_staff_profile_id IS NOT NULL
                   AND lr.status='APPROVED' AND lr.loss_of_pay_confirm_required AND lr.loss_of_pay_confirmed_at IS NULL
                   AND lr.loss_of_pay_days>0
                   AND lr.start_date<(r.payroll_month+interval '1 month')::date AND lr.end_date>=r.payroll_month
                   AND (lr.institution_id=r.institution_id OR EXISTS (
                        SELECT 1 FROM app.payroll_line l WHERE l.tenant_id=r.tenant_id
                           AND l.payroll_run_id=r.payroll_run_id AND l.staff_profile_id=lr.for_staff_profile_id))
                 WHERE r.tenant_id=? AND r.payroll_run_id=?
                 GROUP BY r.payroll_month
                """, (rs, n) -> new Unconfirmed(rs.getDate(1).toLocalDate(), rs.getLong(2), rs.getBigDecimal(3)),
                tenantId, payrollRunId);
        if (rows == null || rows.isEmpty() || rows.get(0).requests() == 0) return;
        Unconfirmed found = rows.get(0);
        String month = found.month().format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH));
        throw new BusinessRuleViolationException("PAYROLL_UNPAID_LEAVE_NOT_CONFIRMED",
                found.requests() + (found.requests() == 1 ? " leave" : " leaves") + " in " + month + " with unpaid days ("
                        + found.days().stripTrailingZeros().toPlainString() + " in total) "
                        + (found.requests() == 1 ? "is" : "are") + " not confirmed yet. Ask the HR Manager or School Admin to open "
                        + "\"Unpaid leave to confirm\" and confirm, then " + nextStep + ".");
    }
}
