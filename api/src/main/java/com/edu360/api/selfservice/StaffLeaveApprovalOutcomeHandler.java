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
                    SELECT leave_request_id,institution_id,for_staff_profile_id,leave_type_id,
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
        if (Boolean.TRUE.equals(type.get("is_loss_of_pay"))) {
            if (!confirmed) throw new BusinessRuleViolationException("LOSS_OF_PAY_CONFIRMATION_REQUIRED",
                    "HR must confirm the loss-of-pay leave before final approval.");
        } else if (Boolean.TRUE.equals(type.get("tracks_balance"))) {
            LocalDate startDate = ((java.sql.Date) leave.get("start_date")).toLocalDate();
            Map<String, Object> policy;
            try {
                policy = jdbc.queryForMap("""
                        SELECT p.can_go_negative,p.leave_year_start_month
                          FROM app.staff_leave_policy p
                          JOIN app.staff_profile sp ON sp.tenant_id=p.tenant_id
                           AND sp.staff_profile_id=?
                          JOIN LATERAL (
                              SELECT sa.designation FROM app.staff_assignment sa
                               WHERE sa.tenant_id=sp.tenant_id AND sa.staff_profile_id=sp.staff_profile_id
                                 AND sa.institution_id=p.institution_id AND sa.status='ACTIVE'
                               ORDER BY sa.effective_from DESC LIMIT 1
                          ) sa ON true
                         WHERE p.tenant_id=? AND p.institution_id=? AND p.leave_type_id=? AND p.is_active
                           AND p.staff_category=
                             CASE WHEN upper(COALESCE(sp.employment_type,''))='CONTRACT' THEN 'CONTRACT'
                                  WHEN upper(COALESCE(sa.designation,'')) ~ '(TEACHER|FACULTY|PROFESSOR|LECTURER|HOD|HEAD.?OF.?DEPARTMENT)' THEN 'TEACHING'
                                  ELSE 'NON_TEACHING' END
                        """, leave.get("for_staff_profile_id"), tenantId, leave.get("institution_id"),
                        leave.get("leave_type_id"));
            } catch (EmptyResultDataAccessException ex) {
                throw new BusinessRuleViolationException("LEAVE_POLICY_MISSING",
                        "The leave policy is no longer available. Ask your Admin to review it, or contact EDU 360 support.");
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
            if (shortage.signum() > 0 && !confirmed) {
                throw new BusinessRuleViolationException("INSUFFICIENT_LEAVE_BALANCE",
                        "Insufficient leave balance. HR must confirm the loss-of-pay portion before approval.");
            }
            if (debit.signum() > 0 && balance != null) {
                jdbc.update("""
                        UPDATE app.leave_balance SET used_days=used_days+?,updated_by=?
                         WHERE tenant_id=? AND leave_balance_id=?
                        """, debit, actorId, tenantId, balance.get("leave_balance_id"));
            }
            existingLop = shortage;
        }
        jdbc.update("""
                UPDATE app.leave_request SET status='APPROVED',loss_of_pay_days=?,updated_by=?
                 WHERE tenant_id=? AND leave_request_id=?
                """, existingLop, actorId, tenantId, approval.getSubjectId());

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
    }
}
