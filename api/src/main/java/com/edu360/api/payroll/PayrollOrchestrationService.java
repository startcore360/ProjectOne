package com.edu360.api.payroll;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.attendance.PayrollAttendanceReadPort;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.selfservice.StaffLeaveReadPort.UnpaidLeaveDays;

/** Builds one institution/month DRAFT from approved salary revisions, C13 attendance and C5 leave. */
@Service
public class PayrollOrchestrationService {
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final int MONEY_SCALE = 2;

    private final JdbcTemplate jdbc;
    private final PayrollOwnerAccessGuard access;
    private final PayrollAttendanceReadPort attendance;
    private final PayrollLeaveReadPort leave;
    private final InstitutionWorkingDayReadPort workingCalendar;
    private final PayrollCalculationService calculator;
    private final PayrollSensitiveAccessAudit salaryAudit;

    public PayrollOrchestrationService(JdbcTemplate jdbc, PayrollOwnerAccessGuard access,
            PayrollAttendanceReadPort attendance, PayrollLeaveReadPort leave,
            InstitutionWorkingDayReadPort workingCalendar, PayrollCalculationService calculator,
            PayrollSensitiveAccessAudit salaryAudit) {
        this.jdbc = jdbc;
        this.access = access;
        this.attendance = attendance;
        this.leave = leave;
        this.workingCalendar = workingCalendar;
        this.calculator = calculator;
        this.salaryAudit = salaryAudit;
    }

    @Transactional
    public PayrollRunPreview createDraft(UUID tenantId, TenantPrincipal principal,
            UUID institutionId, YearMonth month) {
        RbacPrincipal caller = new RbacPrincipal(tenantId, principal.userAccountId());
        access.authorize(caller, institutionId, "STAFF_RECORD_MANAGE", "PAYROLL_GENERATE", RbacTarget.NONE);
        if (institutionId == null || month == null) {
            throw new IllegalArgumentException("Choose an institution and payroll month.");
        }
        // BLK-08: a payroll month can only be run once it has ended. Before then, the days still to come
        // have no attendance and would be counted as loss of pay, so the draft would badly underpay staff.
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        if (month.atEndOfMonth().isAfter(today)) {
            throw new BusinessRuleViolationException("PAYROLL_MONTH_NOT_ENDED",
                    "Payroll for " + month + " can only be run after the month has ended, when attendance for every day is known. "
                    + "Try again on or after " + month.atEndOfMonth().plusDays(1) + ".");
        }

        UUID runId = UUID.randomUUID();
        int created = jdbc.update("""
                INSERT INTO app.payroll_run
                  (tenant_id,payroll_run_id,institution_id,payroll_month,status,created_by)
                VALUES (?,?,?,?,'DRAFT',?)
                ON CONFLICT (tenant_id,institution_id,payroll_month) DO NOTHING
                """, tenantId, runId, institutionId, month.atDay(1), principal.userAccountId());
        UUID existingRunId = jdbc.queryForObject("""
                SELECT payroll_run_id FROM app.payroll_run
                 WHERE tenant_id=? AND institution_id=? AND payroll_month=?
                """, UUID.class, tenantId, institutionId, month.atDay(1));
        if (created == 1) {
            buildLines(tenantId, institutionId, month, existingRunId, principal.userAccountId());
        }
        return preview(tenantId, institutionId, month, existingRunId, principal.userAccountId());
    }

    @Transactional
    public PayrollRunPreview preview(UUID tenantId, TenantPrincipal principal, UUID institutionId, YearMonth month) {
        RbacPrincipal caller = new RbacPrincipal(tenantId, principal.userAccountId());
        access.authorize(caller, institutionId, "STAFF_RECORD_VIEW", "SALARY_INDIVIDUAL_VIEW", RbacTarget.NONE);
        UUID runId = jdbc.query("""
                SELECT payroll_run_id FROM app.payroll_run
                 WHERE tenant_id=? AND institution_id=? AND payroll_month=?
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null,
                tenantId, institutionId, month.atDay(1));
        if (runId == null) throw new BusinessRuleViolationException("PAYROLL_RUN_NOT_FOUND",
                "There is no payroll draft for this month yet. Create a draft first or contact your Admin.");
        return preview(tenantId, institutionId, month, runId, principal.userAccountId());
    }

    private void buildLines(UUID tenantId, UUID institutionId, YearMonth month, UUID runId, UUID actor) {
        List<StaffMember> staff = jdbc.query("""
                SELECT DISTINCT sp.staff_profile_id,sp.user_account_id,sp.staff_code,sp.full_name,
                       sp.joined_on,sp.left_on,sa.effective_from,sa.effective_to
                  FROM app.staff_assignment sa
                  JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id
                   AND sp.staff_profile_id=sa.staff_profile_id
                 WHERE sa.tenant_id=? AND sa.institution_id=? AND sa.status='ACTIVE'
                   AND sa.effective_from<=? AND (sa.effective_to IS NULL OR sa.effective_to>=?)
                   AND sp.user_account_id IS NOT NULL
                 ORDER BY sp.staff_code
                """, (rs, row) -> new StaffMember(rs.getObject("staff_profile_id", UUID.class),
                    rs.getObject("user_account_id", UUID.class), rs.getString("staff_code"),
                    rs.getString("full_name"),
                    rs.getDate("joined_on") == null ? null : rs.getDate("joined_on").toLocalDate(),
                    rs.getDate("left_on") == null ? null : rs.getDate("left_on").toLocalDate(),
                    rs.getDate("effective_from").toLocalDate(),
                    rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate()),
                tenantId, institutionId, Date.valueOf(month.atEndOfMonth()), Date.valueOf(month.atDay(1)));

        var leaveMonth = leave.forMonth(tenantId, institutionId, month);
        for (StaffMember member : staff) {
            var monthWorkingDays = workingCalendar.workingDays(tenantId, institutionId, member.userId(), month);
            int workingCount = monthWorkingDays.size();
            if (workingCount == 0) throw new BusinessRuleViolationException("NO_WORKING_DAYS",
                    "The institution calendar has no working days for one or more staff members in this month. Check the calendar before preparing payroll.");
            var eligibleDates = monthWorkingDays.stream()
                    .filter(member::employedOn)
                    .collect(java.util.stream.Collectors.toUnmodifiableSet());
            if (eligibleDates.isEmpty()) continue;

            List<SalaryRevision> revisions = approvedRevisions(tenantId, institutionId, member.id(), month);
            if (revisions.isEmpty() || eligibleDates.stream().anyMatch(day -> revisions.stream()
                    .noneMatch(revision -> !day.isBefore(revision.effectiveFrom())
                            && (revision.effectiveTo() == null || !day.isAfter(revision.effectiveTo()))))) {
                continue; // No approved salary for every eligible date: do not silently create a zero-pay line.
            }
            SalaryMix mix = salaryMix(tenantId, revisions, eligibleDates);
            PayrollAttendanceReadPort.MonthlyAttendanceDays days =
                    attendance.forMonth(tenantId, institutionId, member.userId(), month);
            long c5ApprovedLeaveDates = eligibleDates.stream().filter(day -> leaveMonth.approvedPeriods().stream()
                    .anyMatch(period -> member.id().equals(period.staffProfileId())
                            && !day.isBefore(period.startDate()) && !day.isAfter(period.endDate())))
                    .count();
            BigDecimal unpaidLeaveDays = ZERO;
            BigDecimal unpaidOffDays = ZERO;
            for (var period : leaveMonth.unpaidPeriods()) {
                if (!member.id().equals(period.staffProfileId())) continue;
                Set<LocalDate> leaveWorkingDates = leaveWorkingDates(period, member.userId(), tenantId, institutionId);
                unpaidLeaveDays = unpaidLeaveDays.add(proratedUnpaidDays(period, month, leaveWorkingDates));
                unpaidOffDays = unpaidOffDays.add(unpaidOffDays(period, month, leaveWorkingDates, member::employedOn));
            }
            BigDecimal approvedLeaveDays = BigDecimal.valueOf(Math.max(days.approvedLeaveDays(), c5ApprovedLeaveDates));
            BigDecimal paidLeaveDays = approvedLeaveDays.subtract(unpaidLeaveDays).max(ZERO);
            int present = Math.max(0, days.presentDays());
            int half = Math.max(0, days.halfDays());
            BigDecimal paidLeave = paidLeaveDays;
            int eligible = eligibleDates.size();
            BigDecimal paidDayTotal = BigDecimal.valueOf(present).add(BigDecimal.valueOf(half).multiply(new BigDecimal("0.5"))).add(paidLeave);
            if (paidDayTotal.compareTo(BigDecimal.valueOf(eligible)) > 0) {
                paidLeave = BigDecimal.valueOf(eligible).subtract(BigDecimal.valueOf(present))
                        .subtract(BigDecimal.valueOf(half).multiply(new BigDecimal("0.5"))).max(ZERO);
            }

            var result = calculator.calculate(new PayrollCalculationService.PayrollInput(
                    mix.basicMonthly(), mix.earnings(), mix.deductions(), workingCount, eligible,
                    present, half, paidLeave, unpaidOffDays, ZERO, ZERO));
            boolean offDaysCut = result.unpaidOffDays().signum() > 0;
            String note = "Basic pay for this month: " + RupeeFormat.format(result.basicAmount())
                    + "; other earnings: " + RupeeFormat.format(result.gross().subtract(result.basicAmount()))
                    + "; paid time: " + result.paidDays().stripTrailingZeros().toPlainString()
                    + " days (present days, half-days counted as half, and approved paid leave"
                    + (offDaysCut ? ", less " + offDays(result.unpaidOffDays()) + " between unpaid leave days" : "") + "). "
                    + "Component deductions: " + RupeeFormat.format(result.componentDeductions())
                    + "; loss of pay: " + result.lossOfPayDays().stripTrailingZeros().toPlainString()
                    + " days" + (offDaysCut ? " (" + offDays(result.unpaidOffDays()) + " included)" : "")
                    + " at " + RupeeFormat.format(result.roundedDailyLossRate())
                    + " per working day = " + RupeeFormat.format(result.lossOfPayAmount())
                    + "; take-home pay: " + RupeeFormat.format(result.net()) + ".";
            jdbc.update("""
                    INSERT INTO app.payroll_line
                      (tenant_id,payroll_line_id,payroll_run_id,institution_id,staff_profile_id,
                       present_days,half_days,paid_leave_days,loss_of_pay_days,working_days,
                       basic_amount,earnings,deductions,loss_of_pay_amount,gross_amount,net_amount,calculation_note,is_run_creator_payee,unpaid_off_days)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """, tenantId, UUID.randomUUID(), runId, institutionId, member.id(),
                    present, half, paidLeave, result.lossOfPayDays(), workingCount,
                    result.basicAmount(),
                    result.gross().subtract(result.basicAmount()),
                    result.componentDeductions(), result.lossOfPayAmount(), result.gross(), result.net(), note,
                    member.userId().equals(actor), result.unpaidOffDays());
        }
    }

    List<SalaryRevision> approvedRevisions(UUID tenantId, UUID institutionId, UUID staffId, YearMonth month) {
        return jdbc.query("""
                SELECT a.staff_salary_assignment_id,a.revision_no,a.effective_from,a.effective_to,a.basic_amount
                  FROM app.staff_salary_assignment a
                  JOIN app.staff_salary_assignment_decision d
                    ON d.tenant_id=a.tenant_id AND d.institution_id=a.institution_id
                   AND d.staff_salary_assignment_id=a.staff_salary_assignment_id
                   AND d.approval_request_id=a.approval_request_id AND d.decision='APPROVED'
                 WHERE a.tenant_id=? AND a.institution_id=? AND a.staff_profile_id=?
                   AND a.effective_from<=? AND (a.effective_to IS NULL OR a.effective_to>=?)
                 ORDER BY a.effective_from,a.revision_no
                """, (rs, row) -> new SalaryRevision(
                    rs.getObject("staff_salary_assignment_id", UUID.class),rs.getInt("revision_no"),
                    rs.getDate("effective_from").toLocalDate(),
                    rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate(),
                    rs.getBigDecimal("basic_amount")),
                tenantId, institutionId, staffId, Date.valueOf(month.atEndOfMonth()), Date.valueOf(month.atDay(1)));
    }

    private SalaryMix salaryMix(UUID tenantId, List<SalaryRevision> revisions, java.util.Set<LocalDate> eligibleDates) {
        BigDecimal basicTotal = ZERO, earningTotal = ZERO, deductionTotal = ZERO;
        for (SalaryRevision revision : revisions) {
            long segmentDays = eligibleDates.stream().filter(day -> !day.isBefore(revision.effectiveFrom())
                    && (revision.effectiveTo() == null || !day.isAfter(revision.effectiveTo())))
                    .filter(day -> revisions.stream().noneMatch(later -> (later.effectiveFrom().isAfter(revision.effectiveFrom())
                            || (later.effectiveFrom().isEqual(revision.effectiveFrom()) && later.revisionNo()>revision.revisionNo()))
                            && !day.isBefore(later.effectiveFrom())
                            && (later.effectiveTo() == null || !day.isAfter(later.effectiveTo()))))
                    .count();
            if (segmentDays == 0) continue;
            basicTotal = basicTotal.add(revision.basicAmount().multiply(BigDecimal.valueOf(segmentDays)));
            List<ComponentRule> components = jdbc.query("""
                    SELECT c.component_kind,ac.amount,ac.percentage
                      FROM app.staff_salary_assignment_component ac
                      JOIN app.salary_component c ON c.tenant_id=ac.tenant_id
                       AND c.institution_id=ac.institution_id AND c.salary_component_id=ac.salary_component_id
                     WHERE ac.tenant_id=? AND ac.staff_salary_assignment_id=?
                    """, (rs, row) -> new ComponentRule(rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3)),
                    tenantId, revision.id());
            for (ComponentRule component : components) {
                BigDecimal amount = component.amount() != null ? component.amount()
                        : revision.basicAmount().multiply(component.percentage())
                            .divide(new BigDecimal("100"), 8, RoundingMode.HALF_UP);
                if ("EARNING".equalsIgnoreCase(component.kind())) {
                    earningTotal = earningTotal.add(amount.multiply(BigDecimal.valueOf(segmentDays)));
                } else {
                    deductionTotal = deductionTotal.add(amount.multiply(BigDecimal.valueOf(segmentDays)));
                }
            }
        }
        BigDecimal divisor = BigDecimal.valueOf(eligibleDates.size());
        BigDecimal basic = basicTotal.divide(divisor, MONEY_SCALE, RoundingMode.HALF_UP);
        BigDecimal earnings = earningTotal.divide(divisor, MONEY_SCALE, RoundingMode.HALF_UP);
        BigDecimal deductions = deductionTotal.divide(divisor, MONEY_SCALE, RoundingMode.HALF_UP);
        return new SalaryMix(basic, earnings.signum()==0 ? List.of() : List.of(new PayrollCalculationService.SalaryComponent(earnings,false)),
                deductions.signum()==0 ? List.of() : List.of(new PayrollCalculationService.SalaryComponent(deductions,false)));
    }

    /** Every working day of the leave in payroll's own calendar, also those in other months. */
    private Set<LocalDate> leaveWorkingDates(UnpaidLeaveDays period, UUID staffUserId, UUID tenantId, UUID institutionId) {
        Set<LocalDate> dates = new HashSet<>();
        YearMonth last = YearMonth.from(period.endDate());
        for (YearMonth cursor = YearMonth.from(period.startDate()); !cursor.isAfter(last); cursor = cursor.plusMonths(1)) {
            dates.addAll(workingCalendar.workingDays(tenantId, institutionId, staffUserId, cursor));
        }
        dates.removeIf(day -> day.isBefore(period.startDate()) || day.isAfter(period.endDate()));
        return dates;
    }

    /** The unpaid working days of the leave that fall in this month. Off days are worked out in unpaidOffDays. */
    static BigDecimal proratedUnpaidDays(UnpaidLeaveDays period, YearMonth month, Set<LocalDate> leaveWorkingDates) {
        long total = leaveWorkingDates.size();
        long inMonth = leaveWorkingDates.stream().filter(day -> YearMonth.from(day).equals(month)).count();
        if (total == 0 || inMonth == 0) return ZERO;
        // At most the leave's own working days. Leave can count more than that (weekends, holidays); without the limit
        // the extra days would eat other, paid leave of the month.
        return period.days().min(BigDecimal.valueOf(total)).multiply(BigDecimal.valueOf(inMonth))
                .divide(BigDecimal.valueOf(total), 4, RoundingMode.HALF_UP);
    }

    /**
     * UD-59: the off days of this month that lose pay because the institution's rule counted them in an unpaid leave.
     *
     * Unpaid days are taken from the working days first (proratedUnpaidDays). Only what is left goes to the off days
     * stored on the request, the latest first, because a leave balance pays the first days. So a leave never costs more
     * days than its unpaid days, and each off day belongs to the month of its own date.
     *
     * The leave and payroll calendars can differ. A stored off day that is a working day for payroll is already part of
     * the working days, so it is skipped here. An off day is cut only while it lies between two days of the leave on
     * which the person was due to work, so not after they left, and not when the last leave day later became a holiday.
     */
    static BigDecimal unpaidOffDays(UnpaidLeaveDays period, YearMonth month, Set<LocalDate> leaveWorkingDates,
            Predicate<LocalDate> employedOn) {
        List<LocalDate> workDays = leaveWorkingDates.stream().filter(employedOn).sorted().toList();
        if (workDays.isEmpty()) return ZERO;
        LocalDate first = workDays.get(0);
        LocalDate last = workDays.get(workDays.size() - 1);
        BigDecimal left = period.days().subtract(BigDecimal.valueOf(leaveWorkingDates.size()));
        BigDecimal cut = ZERO;
        for (LocalDate day : period.offDaysBetween().stream().sorted(Comparator.reverseOrder()).toList()) {
            if (left.signum() <= 0) break;
            if (leaveWorkingDates.contains(day)) continue;
            BigDecimal part = left.min(BigDecimal.ONE);
            left = left.subtract(part);
            if (YearMonth.from(day).equals(month) && day.isAfter(first) && day.isBefore(last)) cut = cut.add(part);
        }
        return cut;
    }

    static String offDays(BigDecimal days) {
        return days.stripTrailingZeros().toPlainString() + (days.compareTo(BigDecimal.ONE) == 0 ? " off day" : " off days");
    }

    private PayrollRunPreview preview(UUID tenantId, UUID institutionId, YearMonth month, UUID runId, UUID viewerId) {
        String status = jdbc.queryForObject("""
                SELECT status FROM app.payroll_run
                 WHERE tenant_id=? AND payroll_run_id=?
                """, String.class, tenantId, runId);
        List<PayrollStaffLine> lines = jdbc.query("""
                SELECT l.payroll_line_id,sp.staff_profile_id,sp.full_name,sp.staff_code,l.present_days,l.half_days,
                       l.paid_leave_days,l.loss_of_pay_days,l.working_days,l.basic_amount,l.earnings,
                       l.deductions,l.loss_of_pay_amount,l.gross_amount,l.net_amount,l.calculation_note,l.is_run_creator_payee,l.unpaid_off_days,
                       CASE WHEN sp.user_account_id=? THEN true ELSE false END AS is_current_viewer_payee
                  FROM app.payroll_line l
                  JOIN app.staff_profile sp ON sp.tenant_id=l.tenant_id AND sp.staff_profile_id=l.staff_profile_id
                 WHERE l.tenant_id=? AND l.payroll_run_id=?
                 ORDER BY sp.staff_code
                """, (rs, row) -> new PayrollStaffLine(rs.getObject("payroll_line_id", UUID.class),rs.getObject("staff_profile_id", UUID.class),
                    rs.getString("staff_code"), rs.getString("full_name"),
                    rs.getBigDecimal("present_days"), rs.getBigDecimal("half_days"),
                    rs.getBigDecimal("paid_leave_days"), rs.getBigDecimal("loss_of_pay_days"),
                    rs.getBigDecimal("working_days"), rs.getBigDecimal("basic_amount"),
                    rs.getBigDecimal("earnings"), rs.getBigDecimal("deductions"),
                    rs.getBigDecimal("loss_of_pay_amount"), rs.getBigDecimal("gross_amount"),
                    rs.getBigDecimal("net_amount"), rs.getString("calculation_note"), rs.getBoolean("is_run_creator_payee"),
                    rs.getBoolean("is_current_viewer_payee"), List.of(), rs.getBigDecimal("unpaid_off_days")),
                viewerId, tenantId, runId).stream().map(line -> {
                    List<PayrollAdjustmentView> adjustments = jdbc.query("""
                            SELECT adjustment_kind,amount,reason FROM app.payroll_adjustment
                             WHERE tenant_id=? AND payroll_line_id=? ORDER BY created_at
                            """, (rs,row) -> new PayrollAdjustmentView(rs.getString("adjustment_kind"),
                                rs.getBigDecimal("amount"),rs.getString("reason")),
                            tenantId,line.payrollLineId());
                    return new PayrollStaffLine(line.payrollLineId(),line.staffProfileId(),line.staffCode(),line.staffName(),
                            line.presentDays(),line.halfDays(),line.paidLeaveDays(),line.lossOfPayDays(),
                            line.workingDays(),line.basic(),line.earnings(),line.deductions(),line.lossOfPay(),
                            line.gross(),line.net(),line.plainBreakdown(),line.runCreatorPayee(),line.currentViewerPayee(),adjustments,line.unpaidOffDays());
                }).toList();
        for (PayrollStaffLine line : lines) {
            salaryAudit.record(tenantId, institutionId, line.staffProfileId(), viewerId, "PAYROLL_LINE");
        }
        BigDecimal gross = lines.stream().map(PayrollStaffLine::gross).reduce(ZERO, BigDecimal::add);
        BigDecimal net = lines.stream().map(PayrollStaffLine::net).reduce(ZERO, BigDecimal::add);
        return new PayrollRunPreview(runId, institutionId, month, status, lines, gross, net,
                lines.isEmpty() ? "No staff have an approved salary revision for this month yet."
                        : "Review each staff member's attendance, earnings, deductions and take-home pay before submitting.");
    }

    private record StaffMember(UUID id, UUID userId, String staffCode, String fullName,
            LocalDate joinedOn, LocalDate leftOn, LocalDate assignmentFrom, LocalDate assignmentTo) {
        boolean employedOn(LocalDate day) {
            return (joinedOn == null || !day.isBefore(joinedOn)) && (leftOn == null || !day.isAfter(leftOn))
                    && !day.isBefore(assignmentFrom) && (assignmentTo == null || !day.isAfter(assignmentTo));
        }
    }
    record SalaryRevision(UUID id,int revisionNo,LocalDate effectiveFrom,LocalDate effectiveTo,BigDecimal basicAmount) {}
    private record ComponentRule(String kind, BigDecimal amount, BigDecimal percentage) {}
    private record SalaryMix(BigDecimal basicMonthly, List<PayrollCalculationService.SalaryComponent> earnings,
            List<PayrollCalculationService.SalaryComponent> deductions) {}

    public record PayrollStaffLine(UUID payrollLineId,UUID staffProfileId, String staffCode, String staffName,
            BigDecimal presentDays, BigDecimal halfDays, BigDecimal paidLeaveDays, BigDecimal lossOfPayDays,
            BigDecimal workingDays, BigDecimal basic, BigDecimal earnings, BigDecimal deductions,
            BigDecimal lossOfPay, BigDecimal gross, BigDecimal net, String plainBreakdown, boolean runCreatorPayee,boolean currentViewerPayee,
            List<PayrollAdjustmentView> adjustments, BigDecimal unpaidOffDays) { public PayrollStaffLine { adjustments=List.copyOf(adjustments); } }
    public record PayrollAdjustmentView(String kind,BigDecimal amount,String reason) {}
    public record PayrollRunPreview(UUID payrollRunId, UUID institutionId, YearMonth month, String status,
            List<PayrollStaffLine> lines, BigDecimal grossTotal, BigDecimal netTotal, String message) {
        public PayrollRunPreview { lines = List.copyOf(lines); }
    }
}
