package com.edu360.api.selfservice;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.selfservice.dto.LeaveCarryForwardPreviewResponse;
import com.edu360.api.selfservice.dto.StaffLeavePolicyRequest;
import com.edu360.api.selfservice.dto.StaffLeavePolicyResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StaffLeavePolicyService {
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(1);
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;

    public StaffLeavePolicyService(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    @Transactional(readOnly = true)
    public List<StaffLeavePolicyResponse> listPolicies(UUID tenantId, UUID actorId, UUID institutionId) {
        authorizePolicyAdmin(tenantId, actorId, institutionId);
        return jdbc.query("""
                SELECT p.staff_leave_policy_id,p.leave_type_id,lt.leave_code,lt.leave_name,p.staff_category,
                       p.days_per_year,p.days_per_month,p.leave_year_start_month,p.carry_forward_limit,
                       p.encashment_allowed,p.can_go_negative,p.document_required_after_days,
                       p.half_day_allowed,p.count_weekends,p.count_holidays
                  FROM app.staff_leave_policy p
                  JOIN app.leave_type lt ON lt.tenant_id=p.tenant_id
                   AND lt.institution_id=p.institution_id AND lt.leave_type_id=p.leave_type_id
                 WHERE p.tenant_id=? AND p.institution_id=? AND p.is_active
                 ORDER BY lt.leave_name,p.staff_category
                """, (rs, row) -> response(
                    rs.getObject("staff_leave_policy_id", UUID.class),
                    rs.getObject("leave_type_id", UUID.class), rs.getString("leave_code"),
                    rs.getString("leave_name"), rs.getString("staff_category"),
                    rs.getBigDecimal("days_per_year"), rs.getBigDecimal("days_per_month"),
                    rs.getInt("leave_year_start_month"), rs.getBigDecimal("carry_forward_limit"),
                    rs.getBoolean("encashment_allowed"), rs.getBoolean("can_go_negative"),
                    rs.getBigDecimal("document_required_after_days"), rs.getBoolean("half_day_allowed"),
                    rs.getBoolean("count_weekends"), rs.getBoolean("count_holidays")), tenantId, institutionId);
    }

    @Transactional
    public StaffLeavePolicyResponse savePolicy(UUID tenantId, UUID actorId, UUID institutionId,
            StaffLeavePolicyRequest request) {
        authorizePolicyAdmin(tenantId, actorId, institutionId);
        if (request == null || request.leaveTypeId() == null
                || !("TEACHING".equals(request.staffCategory())
                    || "NON_TEACHING".equals(request.staffCategory())
                    || "CONTRACT".equals(request.staffCategory()))
                || ((request.daysPerYear() == null) == (request.daysPerMonth() == null))
                || (request.daysPerYear() != null && (request.daysPerYear().signum() < 0 || !halfDayIncrement(request.daysPerYear())))
                || (request.daysPerMonth() != null && (request.daysPerMonth().signum() < 0 || !halfDayIncrement(request.daysPerMonth())))
                || request.leaveYearStartMonth() == null
                || request.leaveYearStartMonth() < 1 || request.leaveYearStartMonth() > 12
                || request.carryForwardLimit() == null || request.carryForwardLimit().signum() < 0 || !halfDayIncrement(request.carryForwardLimit())
                || (request.documentRequiredAfterDays() != null
                    && (request.documentRequiredAfterDays().signum() < 0 || !halfDayIncrement(request.documentRequiredAfterDays())))) {
            throw new BusinessRuleViolationException("INVALID_LEAVE_POLICY",
                    "Choose one non-negative yearly or monthly entitlement, a valid leave-year month and non-negative policy limits.");
        }
        Map<String, Object> leaveType;
        try {
            leaveType = jdbc.queryForMap("""
                    SELECT tracks_balance,is_loss_of_pay FROM app.leave_type
                     WHERE tenant_id=? AND institution_id=? AND leave_type_id=?
                       AND audience='STAFF' AND status='ACTIVE'
                    """, tenantId, institutionId, request.leaveTypeId());
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("The selected staff leave type is not active in this institution.");
        }
        BigDecimal entitlement = request.daysPerYear() != null ? request.daysPerYear() : request.daysPerMonth();
        if (Boolean.TRUE.equals(request.canGoNegative()) && !Boolean.TRUE.equals(leaveType.get("tracks_balance"))) {
            throw new BusinessRuleViolationException("NEGATIVE_BALANCE_NOT_SUPPORTED",
                    "Negative balances apply only to balance-tracked leave types. Change this policy or contact your Admin.");
        }
        if (Boolean.TRUE.equals(leaveType.get("is_loss_of_pay"))
                && (entitlement.signum() > 0 || request.canGoNegative() || request.encashmentAllowed())) {
            throw new BusinessRuleViolationException("LOSS_OF_PAY_POLICY_INVALID",
                    "Loss-of-pay leave cannot accrue, go negative or be encashed. Correct the policy or contact your Admin.");
        }
        if (!Boolean.TRUE.equals(leaveType.get("tracks_balance")) && entitlement.signum() > 0) {
            throw new BusinessRuleViolationException("NON_BALANCE_LEAVE_CANNOT_ACCRUE",
                    "This leave type does not track a balance and cannot receive automatic credits. Contact your Admin to review the leave type.");
        }
        jdbc.update("""
                INSERT INTO app.staff_leave_policy
                  (tenant_id,staff_leave_policy_id,institution_id,staff_category,leave_type_id,
                   days_per_year,days_per_month,leave_year_start_month,carry_forward_limit,
                   encashment_allowed,can_go_negative,document_required_after_days,half_day_allowed,
                   count_weekends,count_holidays,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                ON CONFLICT (tenant_id,institution_id,staff_category,leave_type_id)
                DO UPDATE SET days_per_year=EXCLUDED.days_per_year,
                    days_per_month=EXCLUDED.days_per_month,
                    leave_year_start_month=EXCLUDED.leave_year_start_month,
                    carry_forward_limit=EXCLUDED.carry_forward_limit,
                    encashment_allowed=EXCLUDED.encashment_allowed,
                    can_go_negative=EXCLUDED.can_go_negative,
                    document_required_after_days=EXCLUDED.document_required_after_days,
                    half_day_allowed=EXCLUDED.half_day_allowed,
                    count_weekends=EXCLUDED.count_weekends,
                    count_holidays=EXCLUDED.count_holidays,
                    is_active=true,updated_by=EXCLUDED.updated_by
                """, tenantId, UUID.randomUUID(), institutionId, request.staffCategory(),
                request.leaveTypeId(), request.daysPerYear(), request.daysPerMonth(),
                request.leaveYearStartMonth(), request.carryForwardLimit(), request.encashmentAllowed(),
                request.canGoNegative(), request.documentRequiredAfterDays(), request.halfDayAllowed(),
                request.countWeekends(), request.countHolidays(), actorId, actorId);
        return listPolicies(tenantId, actorId, institutionId).stream()
                .filter(p -> p.leaveTypeId().equals(request.leaveTypeId())
                        && p.staffCategory().equals(request.staffCategory()))
                .findFirst().orElseThrow(() -> new ResourceNotFoundException("The leave policy could not be reloaded."));
    }

    @Transactional
    public LeaveCarryForwardPreviewResponse previewCarryForward(UUID tenantId, UUID actorId,
            UUID institutionId, int leaveYear) {
        authorizePolicyAdmin(tenantId, actorId, institutionId);
        if (leaveYear < 2000 || leaveYear >= 2200) {
            throw new BusinessRuleViolationException("INVALID_LEAVE_YEAR", "Choose a valid source leave year.");
        }
        List<Map<String, Object>> policyPeriods = jdbc.queryForList("""
                SELECT DISTINCT leave_type_id,leave_year_start_month
                  FROM app.staff_leave_policy
                 WHERE tenant_id=? AND institution_id=? AND is_active
                """, tenantId, institutionId);
        if (policyPeriods.isEmpty()) {
            return new LeaveCarryForwardPreviewResponse(0, BigDecimal.ZERO, BigDecimal.ZERO,
                    leaveYear, leaveYear + 1,
                    "No active leave policies were found. No balances changed. Configure policies first or contact your Admin.");
        }
        for (Map<String, Object> policyPeriod : policyPeriods) {
            UUID leaveTypeId = (UUID) policyPeriod.get("leave_type_id");
            int startMonth = ((Number) policyPeriod.get("leave_year_start_month")).intValue();
            LocalDate yearEnd = LocalDate.of(leaveYear, startMonth, 1).plusYears(1).minusDays(1);
            ensureRun(tenantId, institutionId, leaveTypeId, yearEnd, yearEnd, "CARRY_FORWARD", actorId);
        }
        return carryForwardPreview(tenantId, institutionId, leaveYear);
    }

    @Transactional
    public LeaveCarryForwardPreviewResponse applyCarryForward(UUID tenantId, UUID actorId,
            UUID institutionId, int leaveYear) {
        authorizePolicyAdmin(tenantId, actorId, institutionId);
        if (leaveYear < 2000 || leaveYear >= 2200) {
            throw new BusinessRuleViolationException("INVALID_LEAVE_YEAR", "Choose a valid source leave year.");
        }
        LeaveCarryForwardPreviewResponse preview = carryForwardPreview(tenantId, institutionId, leaveYear);
        List<Map<String, Object>> policyPeriods = jdbc.queryForList("""
                SELECT DISTINCT leave_type_id,leave_year_start_month
                  FROM app.staff_leave_policy
                 WHERE tenant_id=? AND institution_id=? AND is_active
                """, tenantId, institutionId);
        if (policyPeriods.isEmpty()) {
            return new LeaveCarryForwardPreviewResponse(0, BigDecimal.ZERO, BigDecimal.ZERO,
                    leaveYear, leaveYear + 1,
                    "No active leave policies were found. No balances changed. Configure policies first or contact your Admin.");
        }
        for (Map<String, Object> policyPeriod : policyPeriods) {
            UUID leaveTypeId = (UUID) policyPeriod.get("leave_type_id");
            int startMonth = ((Number) policyPeriod.get("leave_year_start_month")).intValue();
            LocalDate yearStart = LocalDate.of(leaveYear, startMonth, 1);
            LocalDate yearEnd = yearStart.plusYears(1).minusDays(1);
            UUID runId;
            String status;
            try {
                Map<String, Object> previewRun = jdbc.queryForMap("""
                        SELECT staff_leave_credit_run_id,status FROM app.staff_leave_credit_run
                         WHERE tenant_id=? AND institution_id=? AND leave_type_id=?
                           AND period_start=? AND period_end=? AND run_kind='CARRY_FORWARD'
                         FOR UPDATE
                        """, tenantId, institutionId, leaveTypeId, Date.valueOf(yearEnd), Date.valueOf(yearEnd));
                runId = (UUID) previewRun.get("staff_leave_credit_run_id");
                status = (String) previewRun.get("status");
            } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
                throw new BusinessRuleViolationException("CARRY_FORWARD_PREVIEW_REQUIRED",
                        "A carry-forward preview is required before applying credits. Preview the leave year first or contact your Admin.");
            }
            if ("APPLIED".equals(status)) continue;
            if (!"PREVIEW".equals(status)) {
                throw new BusinessRuleViolationException("CARRY_FORWARD_NOT_PREVIEWED",
                        "This carry-forward run is not ready to apply. Generate a fresh preview or contact your Admin.");
            }

            List<Map<String, Object>> balances = jdbc.queryForList("""
                    SELECT lb.staff_profile_id,lb.leave_type_id,lb.credited_days-lb.used_days AS available_days,
                           p.carry_forward_limit
                      FROM app.leave_balance lb
                      JOIN app.staff_profile sp ON sp.tenant_id=lb.tenant_id AND sp.staff_profile_id=lb.staff_profile_id
                      JOIN app.staff_leave_policy p ON p.tenant_id=lb.tenant_id
                       AND p.institution_id=lb.institution_id AND p.leave_type_id=lb.leave_type_id
                       AND p.leave_year_start_month=? AND p.is_active
                       AND p.staff_category=sp.staff_category
                     WHERE lb.tenant_id=? AND lb.institution_id=? AND lb.leave_year=?
                       AND lb.leave_type_id=? AND lb.balance_state='ACTIVE' AND sp.employment_status='ACTIVE'
                    """, startMonth, tenantId, institutionId, leaveYear, leaveTypeId);

            for (Map<String, Object> row : balances) {
                BigDecimal available = ((BigDecimal) row.get("available_days")).max(BigDecimal.ZERO);
                BigDecimal carry = carryForwardAmount(available, (BigDecimal) row.get("carry_forward_limit"));
                if (carry.signum() <= 0) continue;
                UUID staffId = (UUID) row.get("staff_profile_id");
                ensureBalanceResolved(tenantId, staffId, leaveTypeId, leaveYear + 1);
                UUID balanceId = jdbc.queryForObject("""
                        INSERT INTO app.leave_balance
                          (tenant_id,leave_balance_id,institution_id,staff_profile_id,leave_type_id,leave_year,
                           credited_days,used_days,credited_by,created_by,updated_by)
                        VALUES (?,?,?,?,?,?,?,0,?,?,?)
                        ON CONFLICT (tenant_id,staff_profile_id,leave_type_id,leave_year) WHERE balance_state='ACTIVE'
                        DO UPDATE SET credited_days=app.leave_balance.credited_days+EXCLUDED.credited_days,
                                      credited_by=EXCLUDED.credited_by,updated_by=EXCLUDED.updated_by
                        RETURNING leave_balance_id
                        """, UUID.class, tenantId, UUID.randomUUID(), institutionId, staffId, leaveTypeId,
                        leaveYear + 1, carry, actorId, actorId, actorId);
                jdbc.update("""
                        INSERT INTO app.staff_leave_credit_audit
                          (tenant_id,staff_leave_credit_audit_id,staff_leave_credit_run_id,institution_id,
                           staff_profile_id,leave_balance_id,credit_days,credit_reason,created_by)
                        VALUES (?,?,?,?,?,?,?,'CARRY_FORWARD',?)
                        ON CONFLICT (tenant_id,staff_leave_credit_run_id,staff_profile_id) DO NOTHING
                        """, tenantId, UUID.randomUUID(), runId, institutionId, staffId, balanceId, carry, actorId);
            }
            jdbc.update("""
                    UPDATE app.staff_leave_credit_run SET status='APPLIED',applied_at=now(),updated_by=?
                     WHERE tenant_id=? AND staff_leave_credit_run_id=?
                    """, actorId, tenantId, runId);
        }
        return new LeaveCarryForwardPreviewResponse(preview.staffCount(), preview.carryForwardDays(),
                preview.daysForfeited(), leaveYear, leaveYear + 1,
                "Carry-forward was applied. Staff balances now include eligible unused days.");
    }

    @Transactional
    public void runAccrualPeriod(UUID tenantId, UUID institutionId, UUID leaveTypeId,
            String runKind, LocalDate periodStart, LocalDate periodEnd, UUID actorId) {
        if (!List.of("MONTHLY_ACCRUAL", "YEARLY_ENTITLEMENT").contains(runKind)
                || periodEnd.isBefore(periodStart)) {
            throw new BusinessRuleViolationException("INVALID_LEAVE_CREDIT_PERIOD", "The leave credit period is invalid.");
        }
        Boolean creditable = jdbc.queryForObject("""
                SELECT tracks_balance AND NOT is_loss_of_pay FROM app.leave_type
                 WHERE tenant_id=? AND institution_id=? AND leave_type_id=? AND audience='STAFF' AND status='ACTIVE'
                """, Boolean.class, tenantId, institutionId, leaveTypeId);
        if (!Boolean.TRUE.equals(creditable)) {
            throw new BusinessRuleViolationException("LEAVE_TYPE_NOT_CREDITABLE",
                    "Only active balance-tracked staff leave types can receive automated credits.");
        }
        UUID runId = ensureRun(tenantId, institutionId, leaveTypeId, periodStart, periodEnd, runKind, actorId);
        String status = jdbc.queryForObject("""
                SELECT status FROM app.staff_leave_credit_run
                 WHERE tenant_id=? AND staff_leave_credit_run_id=? FOR UPDATE
                """, String.class, tenantId, runId);
        if ("APPLIED".equals(status)) return;

        String entitlementColumn = "MONTHLY_ACCRUAL".equals(runKind) ? "days_per_month" : "days_per_year";
        Integer uncategorized = jdbc.queryForObject("""
                SELECT count(*)
                  FROM app.staff_profile sp
                  JOIN app.staff_assignment a ON a.tenant_id=sp.tenant_id
                   AND a.staff_profile_id=sp.staff_profile_id AND a.institution_id=?
                 WHERE sp.tenant_id=? AND sp.employment_status='ACTIVE' AND sp.staff_category IS NULL
                   AND a.status='ACTIVE' AND a.effective_from<=?
                   AND (a.effective_to IS NULL OR a.effective_to>=?)
                """, Integer.class, institutionId, tenantId, Date.valueOf(periodEnd), Date.valueOf(periodStart));
        if (uncategorized != null && uncategorized > 0) {
            throw new BusinessRuleViolationException("STAFF_CATEGORY_REQUIRED",
                    "Set the staff category first for every active staff member before running accrual. Ask your institution Admin to update the staff profiles.");
        }
        String query = """
                SELECT sp.staff_profile_id,sp.joined_on,p.staff_category,p.days_per_year,p.days_per_month,
                       p.leave_year_start_month,sa.effective_from AS assignment_start
                  FROM app.staff_leave_policy p
                  JOIN app.staff_profile sp ON sp.tenant_id=p.tenant_id
                  JOIN LATERAL (
                      SELECT a.effective_from FROM app.staff_assignment a
                       WHERE a.tenant_id=sp.tenant_id AND a.staff_profile_id=sp.staff_profile_id
                         AND a.institution_id=p.institution_id AND a.status='ACTIVE'
                         AND a.effective_from<=? AND (a.effective_to IS NULL OR a.effective_to>=?)
                       ORDER BY a.effective_from DESC LIMIT 1
                  ) sa ON true
                 WHERE p.tenant_id=? AND p.institution_id=? AND p.leave_type_id=? AND p.is_active
                   AND p.%s IS NOT NULL
                   AND (?='MONTHLY_ACCRUAL' OR p.leave_year_start_month=?)
                   AND sp.employment_status='ACTIVE'
                   AND (sp.joined_on IS NULL OR sp.joined_on<=?)
                   AND p.staff_category=sp.staff_category
                """.formatted(entitlementColumn);
        List<Map<String, Object>> staff = jdbc.queryForList(query,
                Date.valueOf(periodEnd), Date.valueOf(periodEnd), tenantId, institutionId, leaveTypeId,
                runKind, periodStart.getMonthValue(), Date.valueOf(periodEnd));
        for (Map<String, Object> row : staff) {
            BigDecimal base = (BigDecimal) row.get(entitlementColumn);
            LocalDate joined = row.get("joined_on") == null ? null : ((Date) row.get("joined_on")).toLocalDate();
            LocalDate assignmentStart = ((Date) row.get("assignment_start")).toLocalDate();
            if (joined == null || assignmentStart.isAfter(joined)) joined = assignmentStart;
            BigDecimal credit = prorate(base, joined, periodStart, periodEnd);
            if (credit.signum() <= 0) continue;
            int leaveYearStartMonth = ((Number) row.get("leave_year_start_month")).intValue();
            int leaveYear = periodStart.getMonthValue() >= leaveYearStartMonth
                    ? periodStart.getYear() : periodStart.getYear() - 1;
            UUID staffId = (UUID) row.get("staff_profile_id");
            ensureBalanceResolved(tenantId, staffId, leaveTypeId, leaveYear);
            UUID balanceId = jdbc.queryForObject("""
                    INSERT INTO app.leave_balance
                      (tenant_id,leave_balance_id,institution_id,staff_profile_id,leave_type_id,leave_year,
                       credited_days,used_days,credited_by,created_by,updated_by)
                    VALUES (?,?,?,?,?,?,?,0,?,?,?)
                    ON CONFLICT (tenant_id,staff_profile_id,leave_type_id,leave_year) WHERE balance_state='ACTIVE'
                    DO UPDATE SET credited_days=app.leave_balance.credited_days+EXCLUDED.credited_days,
                                  credited_by=EXCLUDED.credited_by,updated_by=EXCLUDED.updated_by
                    RETURNING leave_balance_id
                    """, UUID.class, tenantId, UUID.randomUUID(), institutionId, staffId, leaveTypeId,
                    leaveYear, credit, actorId, actorId, actorId);
            String reason = joined != null && joined.isAfter(periodStart)
                    ? "PRO_RATA" : runKind;
            jdbc.update("""
                    INSERT INTO app.staff_leave_credit_audit
                      (tenant_id,staff_leave_credit_audit_id,staff_leave_credit_run_id,institution_id,
                       staff_profile_id,leave_balance_id,credit_days,credit_reason,created_by)
                    VALUES (?,?,?,?,?,?,?,?,?)
                    ON CONFLICT (tenant_id,staff_leave_credit_run_id,staff_profile_id) DO NOTHING
                    """, tenantId, UUID.randomUUID(), runId, institutionId, staffId, balanceId, credit, reason, actorId);
        }
        jdbc.update("""
                UPDATE app.staff_leave_credit_run SET status='APPLIED',applied_at=now(),updated_by=?
                 WHERE tenant_id=? AND staff_leave_credit_run_id=?
                """, actorId, tenantId, runId);
    }

    private static boolean halfDayIncrement(BigDecimal value) {
        return value.multiply(BigDecimal.valueOf(2)).stripTrailingZeros().scale() <= 0;
    }

    private void ensureBalanceResolved(UUID tenantId, UUID staffProfileId, UUID leaveTypeId, int leaveYear) {
        Boolean reviewRequired = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM app.leave_balance
                                WHERE tenant_id=? AND staff_profile_id=? AND leave_type_id=?
                                  AND leave_year=? AND balance_state='REVIEW_REQUIRED')
                """, Boolean.class, tenantId, staffProfileId, leaveTypeId, leaveYear);
        if (Boolean.TRUE.equals(reviewRequired)) {
            throw new BusinessRuleViolationException("LEAVE_BALANCE_REVIEW_REQUIRED",
                    "This leave balance has duplicate records that need Admin review before it can be credited. Contact your institution Admin.");
        }
    }

    static String requireStaffCategory(String staffCategory) {
        if (staffCategory == null || staffCategory.isBlank()) {
            throw new BusinessRuleViolationException("STAFF_CATEGORY_REQUIRED",
                    "Set the staff category first on the staff profile before using this leave policy. Ask your institution Admin to update it.");
        }
        String normalized = staffCategory.trim().toUpperCase();
        if (!List.of("TEACHING", "NON_TEACHING", "CONTRACT").contains(normalized)) {
            throw new BusinessRuleViolationException("INVALID_STAFF_CATEGORY",
                    "Set the staff category to Teaching, Non-teaching or Contract on the staff profile. Ask your institution Admin to update it.");
        }
        return normalized;
    }

    static boolean documentRequired(BigDecimal days, BigDecimal threshold) {
        return days != null && threshold != null && days.compareTo(threshold) > 0;
    }

    static void validateHalfDayPolicy(boolean policyAllowsHalfDay, boolean halfDayRequested) {
        if (halfDayRequested && !policyAllowsHalfDay) {
            throw new BusinessRuleViolationException("HALF_DAY_NOT_ALLOWED",
                    "Half-day leave is not allowed by this policy. Choose a full day or ask your Admin for guidance.");
        }
    }

    static BigDecimal lossOfPayDays(BigDecimal requestedDays, BigDecimal availableDays,
            boolean canGoNegative, boolean isLossOfPay) {
        if (isLossOfPay) return requestedDays;
        if (canGoNegative) return ZERO;
        BigDecimal available = availableDays == null ? BigDecimal.ZERO : availableDays.max(BigDecimal.ZERO);
        return requestedDays.subtract(available).max(BigDecimal.ZERO);
    }

    static BigDecimal carryForwardAmount(BigDecimal available, BigDecimal limit) {
        if (available == null || limit == null || available.signum() <= 0 || limit.signum() <= 0) return ZERO;
        return available.min(limit).setScale(1, RoundingMode.DOWN);
    }

    static BigDecimal prorate(BigDecimal entitlement, LocalDate joinedOn,
            LocalDate periodStart, LocalDate periodEnd) {
        if (entitlement == null || entitlement.signum() <= 0 || periodEnd.isBefore(periodStart)) return ZERO;
        LocalDate effectiveStart = joinedOn == null || joinedOn.isBefore(periodStart) ? periodStart : joinedOn;
        if (effectiveStart.isAfter(periodEnd)) return ZERO;
        long periodDays = java.time.temporal.ChronoUnit.DAYS.between(periodStart, periodEnd) + 1;
        long activeDays = java.time.temporal.ChronoUnit.DAYS.between(effectiveStart, periodEnd) + 1;
        BigDecimal prorated = entitlement.multiply(BigDecimal.valueOf(activeDays))
                .divide(BigDecimal.valueOf(periodDays), 4, RoundingMode.HALF_UP);
        return prorated.multiply(BigDecimal.valueOf(2)).setScale(0, RoundingMode.HALF_UP)
                .divide(BigDecimal.valueOf(2), 1, RoundingMode.UNNECESSARY);
    }

    private UUID ensureRun(UUID tenantId, UUID institutionId, UUID leaveTypeId,
            LocalDate start, LocalDate end, String runKind, UUID actorId) {
        UUID runId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.staff_leave_credit_run
                  (tenant_id,staff_leave_credit_run_id,institution_id,leave_type_id,staff_category,
                   period_start,period_end,run_kind,status,created_by,updated_by)
                VALUES (?,?,?,?, 'ALL',?,?,?,'PREVIEW',?,?)
                ON CONFLICT DO NOTHING
                """, tenantId, runId, institutionId, leaveTypeId, start, end, runKind, actorId, actorId);
        return jdbc.queryForObject("""
                SELECT staff_leave_credit_run_id FROM app.staff_leave_credit_run
                 WHERE tenant_id=? AND institution_id=? AND leave_type_id IS NOT DISTINCT FROM ?
                   AND period_start=? AND period_end=? FOR UPDATE
                """, UUID.class, tenantId, institutionId, leaveTypeId, start, end);
    }

    private LeaveCarryForwardPreviewResponse carryForwardPreview(UUID tenantId, UUID institutionId, int leaveYear) {
        Boolean reviewRequired = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM app.leave_balance
                                WHERE tenant_id=? AND institution_id=? AND leave_year=?
                                  AND balance_state='REVIEW_REQUIRED')
                """, Boolean.class, tenantId, institutionId, leaveYear);
        Integer uncategorized = jdbc.queryForObject("""
                SELECT count(*)
                  FROM app.leave_balance lb
                  JOIN app.staff_profile sp ON sp.tenant_id=lb.tenant_id
                   AND sp.staff_profile_id=lb.staff_profile_id
                 WHERE lb.tenant_id=? AND lb.institution_id=? AND lb.leave_year=?
                   AND lb.balance_state='ACTIVE' AND sp.employment_status='ACTIVE'
                   AND sp.staff_category IS NULL
                """, Integer.class, tenantId, institutionId, leaveYear);
        if (uncategorized != null && uncategorized > 0) {
            throw new BusinessRuleViolationException("STAFF_CATEGORY_REQUIRED",
                    "Set the staff category first for staff with balances in this leave year before previewing carry-forward. Ask your institution Admin to update the staff profiles.");
        }
        if (Boolean.TRUE.equals(reviewRequired)) {
            throw new BusinessRuleViolationException("LEAVE_BALANCE_REVIEW_REQUIRED",
                    "Some balances in this leave year need Admin review because duplicate records were found. No carry-forward was calculated; contact your institution Admin.");
        }
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT count(DISTINCT lb.staff_profile_id) AS staff_count,
                       COALESCE(sum(least(greatest(lb.credited_days-lb.used_days,0),p.carry_forward_limit)),0) AS carry_days,
                       COALESCE(sum(greatest(greatest(lb.credited_days-lb.used_days,0)-p.carry_forward_limit,0)),0) AS forfeited_days
                  FROM app.leave_balance lb
                  JOIN app.staff_profile sp ON sp.tenant_id=lb.tenant_id AND sp.staff_profile_id=lb.staff_profile_id
                  JOIN app.staff_leave_policy p ON p.tenant_id=lb.tenant_id
                   AND p.institution_id=lb.institution_id AND p.leave_type_id=lb.leave_type_id
                   AND p.staff_category=sp.staff_category
                 WHERE lb.tenant_id=? AND lb.institution_id=? AND lb.leave_year=? AND lb.balance_state='ACTIVE' AND p.is_active
                   AND sp.employment_status='ACTIVE'
                """, tenantId, institutionId, leaveYear);
        Map<String, Object> row = rows.get(0);
        int count = ((Number) row.get("staff_count")).intValue();
        BigDecimal carry = ((BigDecimal) row.get("carry_days")).setScale(1, RoundingMode.HALF_UP);
        BigDecimal forfeited = ((BigDecimal) row.get("forfeited_days")).setScale(1, RoundingMode.HALF_UP);
        return new LeaveCarryForwardPreviewResponse(count, carry, forfeited, leaveYear, leaveYear + 1,
                "Preview only. No balance changes have been made. Review the carry-forward totals before applying.");
    }

    private static StaffLeavePolicyResponse response(UUID policyId, UUID leaveTypeId, String code,
            String name, String category, BigDecimal perYear, BigDecimal perMonth, int startMonth,
            BigDecimal carry, boolean encash, boolean negative, BigDecimal documentAfter,
            boolean halfDay, boolean weekends, boolean holidays) {
        String person = switch (category) {
            case "TEACHING" -> "teacher or faculty member";
            case "CONTRACT" -> "contract staff member";
            default -> "non-teaching staff member";
        };
        String preview;
        if (perMonth != null) {
            String annual = perMonth.multiply(BigDecimal.valueOf(12)).stripTrailingZeros().toPlainString();
            String monthly = perMonth.stripTrailingZeros().toPlainString();
            preview = "A new " + person + " gets " + annual + " days of " + name.toLowerCase()
                    + " a year, " + monthly + " per month.";
        } else {
            preview = "A new " + person + " gets " + perYear.stripTrailingZeros().toPlainString()
                    + " days of " + name.toLowerCase() + " a year.";
        }
        return new StaffLeavePolicyResponse(policyId, leaveTypeId, code, name, category, perYear,
                perMonth, startMonth, carry, encash, negative, documentAfter, halfDay, weekends, holidays, preview);
    }

    private void authorizePolicyAdmin(UUID tenantId, UUID actorId, UUID institutionId) {
        permissions.authorize(new RbacPrincipal(tenantId, actorId), "LEAVE_TYPES_SET",
                RbacScope.institution(institutionId), RbacTarget.NONE);
    }
}
