package com.edu360.api.selfservice;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class StaffLeaveApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;

    public StaffLeaveApprovalOutcomeHandler(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private UnpaidLeaveService unpaidLeave;

    /** Tells HR that unpaid days wait for them (UD-52). Optional: the approval never depends on it. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setUnpaidLeaveService(UnpaidLeaveService unpaidLeave) { this.unpaidLeave = unpaidLeave; }

    @Override
    public boolean supports(ApprovalRequest request) {
        return request != null && "LEAVE_REQUEST".equalsIgnoreCase(request.getSubjectType())
                && java.util.Set.of("FACULTY_LEAVE_COLLEGE", "HOD_LEAVE", "VICE_PRINCIPAL_LEAVE",
                    "ADMIN_ACCOUNTANT_LEAVE_COLLEGE", "NON_TEACHING_LEAVE_COLLEGE",
                    "TEACHER_LEAVE_SCHOOL", "SCHOOL_STAFF_LEAVE", "UNIVERSITY_STAFF_LEAVE",
                    "REGISTRAR_LEAVE", "VC_LEAVE", "DPC_LEAVE", "PRINCIPAL_LEAVE")
                    .contains(request.getProcessCode());
    }

    @Override
    @Transactional
    public void apply(UUID tenantId, ApprovalRequest approval, boolean approved, UUID actorId) {
        Map<String, Object> leave;
        try {
            leave = jdbc.queryForMap("""
                    SELECT leave_request_id,institution_id,for_staff_profile_id,leave_type_id,requested_by_user_id,
                           start_date,end_date,days_counted,loss_of_pay_days,loss_of_pay_confirmed_at,
                           designated_delegate_staff_profile_id,status
                      FROM app.leave_request
                     WHERE tenant_id=? AND leave_request_id=? FOR UPDATE
                    """, tenantId, approval.getSubjectId());
        } catch (EmptyResultDataAccessException ex) {
            throw new BusinessRuleViolationException("LEAVE_REQUEST_MISSING", "The leave request linked to this approval no longer exists.");
        }
        if (!"PENDING".equals(leave.get("status"))) {
            throw new BusinessRuleViolationException("LEAVE_REQUEST_NOT_PENDING", "The linked leave request is not pending.");
        }
        if (!approved) {
            jdbc.update("UPDATE app.leave_request SET status='REJECTED',updated_by=? WHERE tenant_id=? AND leave_request_id=?",
                    actorId, tenantId, approval.getSubjectId());
            return;
        }

        BigDecimal days = (BigDecimal) leave.get("days_counted");
        BigDecimal existingLop = (BigDecimal) leave.get("loss_of_pay_days");
        boolean confirmed = leave.get("loss_of_pay_confirmed_at") != null;
        Map<String, Object> type = jdbc.queryForMap("""
                SELECT tracks_balance,is_loss_of_pay FROM app.leave_type
                 WHERE tenant_id=? AND leave_type_id=?
                """, tenantId, leave.get("leave_type_id"));
        BigDecimal confirmedLop = confirmed ? existingLop : null;
        if (Boolean.TRUE.equals(type.get("tracks_balance")) && !Boolean.TRUE.equals(type.get("is_loss_of_pay"))) {
            LocalDate startDate = ((java.sql.Date) leave.get("start_date")).toLocalDate();
            String staffCategory = jdbc.queryForObject("""
                    SELECT staff_category FROM app.staff_profile
                     WHERE tenant_id=? AND staff_profile_id=?
                    """, String.class, tenantId, leave.get("for_staff_profile_id"));
            staffCategory = StaffLeavePolicyService.requireStaffCategory(staffCategory);
            Map<String, Object> policy;
            try {
                policy = jdbc.queryForMap("""
                        SELECT can_go_negative,leave_year_start_month
                          FROM app.staff_leave_policy
                         WHERE tenant_id=? AND institution_id=? AND leave_type_id=?
                           AND staff_category=? AND is_active
                        """, tenantId, leave.get("institution_id"), leave.get("leave_type_id"), staffCategory);
            } catch (EmptyResultDataAccessException ex) {
                throw new BusinessRuleViolationException("LEAVE_POLICY_MISSING",
                        "The leave policy is no longer available for this staff category. Ask your Admin to review it, or contact EDU 360 support.");
            }
            int startMonth = ((Number) policy.get("leave_year_start_month")).intValue();
            int leaveYear = startDate.getMonthValue() >= startMonth ? startDate.getYear() : startDate.getYear() - 1;
            boolean canGoNegative = Boolean.TRUE.equals(policy.get("can_go_negative"));
            Boolean balanceReviewRequired = jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM app.leave_balance
                                    WHERE tenant_id=? AND staff_profile_id=? AND leave_type_id=?
                                      AND leave_year=? AND balance_state='REVIEW_REQUIRED')
                    """, Boolean.class, tenantId, leave.get("for_staff_profile_id"),
                    leave.get("leave_type_id"), leaveYear);
            if (Boolean.TRUE.equals(balanceReviewRequired)) {
                throw new BusinessRuleViolationException("LEAVE_BALANCE_REVIEW_REQUIRED",
                        "This leave balance has duplicate records that need Admin review before approval. Contact your institution Admin.");
            }
            Map<String, Object> balance = null;
            try {
                balance = jdbc.queryForMap("""
                        SELECT leave_balance_id,credited_days,used_days FROM app.leave_balance
                         WHERE tenant_id=? AND staff_profile_id=? AND leave_type_id=? AND leave_year=? AND balance_state='ACTIVE'
                         FOR UPDATE
                        """, tenantId, leave.get("for_staff_profile_id"), leave.get("leave_type_id"), leaveYear);
            } catch (EmptyResultDataAccessException ignored) {
                // A missing balance starts at zero; a policy that permits negative balance may still approve it.
            }
            if (balance == null && canGoNegative) {
                UUID balanceId = UUID.randomUUID();
                jdbc.update("""
                        INSERT INTO app.leave_balance
                          (tenant_id,leave_balance_id,institution_id,staff_profile_id,leave_type_id,leave_year,
                           credited_days,used_days,credited_by,created_by,updated_by)
                        VALUES (?,?,?,?,?,?,0,0,?,?,?)
                        ON CONFLICT (tenant_id,staff_profile_id,leave_type_id,leave_year) WHERE balance_state='ACTIVE' DO NOTHING
                        """, tenantId, balanceId, leave.get("institution_id"), leave.get("for_staff_profile_id"),
                        leave.get("leave_type_id"), leaveYear, actorId, actorId, actorId);
                balance = jdbc.queryForMap("""
                        SELECT leave_balance_id,credited_days,used_days FROM app.leave_balance
                         WHERE tenant_id=? AND staff_profile_id=? AND leave_type_id=? AND leave_year=? AND balance_state='ACTIVE' FOR UPDATE
                        """, tenantId, leave.get("for_staff_profile_id"), leave.get("leave_type_id"), leaveYear);
            }
            BigDecimal available = balance == null ? BigDecimal.ZERO
                    : ((BigDecimal) balance.get("credited_days")).subtract((BigDecimal) balance.get("used_days"));
            BigDecimal debit = canGoNegative ? days : days.min(available.max(BigDecimal.ZERO));
            BigDecimal shortage = canGoNegative ? BigDecimal.ZERO : days.subtract(debit).max(BigDecimal.ZERO);
            if (debit.signum() > 0 && balance != null) {
                jdbc.update("""
                        UPDATE app.leave_balance SET used_days=used_days+?,updated_by=?
                         WHERE tenant_id=? AND leave_balance_id=?
                        """, debit, actorId, tenantId, balance.get("leave_balance_id"));
            }
            existingLop = shortage;
        }
        // UD-52: approving never confirms unpaid days and never waits for HR. HR confirms them afterwards, and the
        // payroll of that month waits (UnpaidLeaveGate). A confirmation given while the leave was still waiting (possible
        // before migration 174) stays valid only for the same number of days.
        boolean waitsForHr = existingLop.signum() > 0
                && (confirmedLop == null || confirmedLop.compareTo(existingLop) != 0);
        jdbc.update("""
                UPDATE app.leave_request SET status='APPROVED',loss_of_pay_days=?,updated_by=?,
                       loss_of_pay_confirm_required=?,
                       loss_of_pay_confirmed_by=CASE WHEN ? THEN NULL ELSE loss_of_pay_confirmed_by END,
                       loss_of_pay_confirmed_at=CASE WHEN ? THEN NULL ELSE loss_of_pay_confirmed_at END
                 WHERE tenant_id=? AND leave_request_id=?
                """, existingLop, actorId, waitsForHr, waitsForHr, waitsForHr, tenantId, approval.getSubjectId());

        Object delegate = leave.get("designated_delegate_staff_profile_id");
        if (delegate != null) {
            Boolean assigned = jdbc.queryForObject("""
                    SELECT EXISTS (
                        SELECT 1 FROM app.staff_assignment
                         WHERE tenant_id=? AND staff_profile_id=? AND institution_id=? AND status='ACTIVE'
                           AND effective_from<=? AND (effective_to IS NULL OR effective_to>=?)
                    )
                    """, Boolean.class, tenantId, delegate, leave.get("institution_id"),
                    leave.get("start_date"), leave.get("end_date"));
            Integer conflictingLeave = jdbc.queryForObject("""
                    SELECT count(*) FROM app.leave_request
                     WHERE tenant_id=? AND for_staff_profile_id=? AND status IN ('PENDING','APPROVED')
                       AND start_date<=? AND end_date>=?
                    """, Integer.class, tenantId, delegate, leave.get("end_date"), leave.get("start_date"));
            if (!Boolean.TRUE.equals(assigned) || (conflictingLeave != null && conflictingLeave > 0)) {
                throw new BusinessRuleViolationException("LEAVE_COVER_UNAVAILABLE",
                        "The designated leave cover is no longer assigned or has overlapping leave.");
            }
            jdbc.update("""
                    INSERT INTO app.leave_delegation
                      (tenant_id,leave_delegation_id,institution_id,leave_request_id,
                       delegator_staff_profile_id,delegate_staff_profile_id,start_date,end_date,
                       reason,status,created_by,updated_by)
                    VALUES (?,?,?,?,?,?,?,?,?,'ACTIVE',?,?)
                    """, tenantId, UUID.randomUUID(), leave.get("institution_id"), approval.getSubjectId(),
                    leave.get("for_staff_profile_id"), delegate, leave.get("start_date"), leave.get("end_date"),
                    "Approved leave cover", actorId, actorId);
        }
        if (waitsForHr && unpaidLeave != null) {
            unpaidLeave.notifyConfirmers(tenantId, (UUID) leave.get("institution_id"), approval.getSubjectId(),
                    (UUID) leave.get("requested_by_user_id"), actorId);
        }
    }
}
