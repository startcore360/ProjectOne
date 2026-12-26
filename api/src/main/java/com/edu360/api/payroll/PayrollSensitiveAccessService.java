package com.edu360.api.payroll;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

@Service
public class PayrollSensitiveAccessService {
    private final JdbcTemplate jdbc;
    private final PayrollOwnerAccessGuard access;
    private final PayrollSensitiveAccessAudit audit;
    private final PermissionEvaluatorService permissions;
    private PayrollBankDetailsReadPort bankDetails;

    public PayrollSensitiveAccessService(JdbcTemplate jdbc, PayrollOwnerAccessGuard access,
            PayrollSensitiveAccessAudit audit, PermissionEvaluatorService permissions) {
        this.jdbc=jdbc; this.access=access; this.audit=audit; this.permissions=permissions;
    }

    @Autowired(required=false)
    public void setBankDetailsReadPort(PayrollBankDetailsReadPort port) { this.bankDetails=port; }

    @Transactional
    public List<SalaryAssignmentView> salaryAssignments(UUID tenantId,TenantPrincipal principal,
            UUID institutionId,UUID staffProfileId) {
        RbacPrincipal caller=new RbacPrincipal(tenantId,principal.userAccountId());
        access.authorizeSalaryView(caller,institutionId,staffProfileId);
        List<SalaryAssignmentView> rows=jdbc.query("""
                SELECT a.staff_salary_assignment_id,a.effective_from,a.basic_amount,a.change_reason,
                       COALESCE(d.decision,'PENDING') AS decision
                  FROM app.staff_salary_assignment a
                  LEFT JOIN app.staff_salary_assignment_decision d
                    ON d.tenant_id=a.tenant_id AND d.institution_id=a.institution_id
                   AND d.staff_salary_assignment_id=a.staff_salary_assignment_id
                   AND d.approval_request_id=a.approval_request_id
                 WHERE a.tenant_id=? AND a.institution_id=? AND a.staff_profile_id=?
                 ORDER BY a.effective_from DESC,a.revision_no DESC
                """,(rs,row)->new SalaryAssignmentView(
                    rs.getObject("staff_salary_assignment_id",UUID.class),
                    rs.getDate("effective_from").toLocalDate(),rs.getBigDecimal("basic_amount"),
                    rs.getString("decision"),rs.getString("change_reason")),
                tenantId,institutionId,staffProfileId);
        audit.record(tenantId,institutionId,staffProfileId,principal.userAccountId(),"SALARY_ASSIGNMENT");
        return rows;
    }

    @Transactional
    public List<PayslipView> adminPayslips(UUID tenantId,TenantPrincipal principal,
            UUID institutionId,UUID runId) {
        List<PayslipView> rows=jdbc.query("""
                SELECT p.payroll_payslip_id,p.file_object_id,p.staff_profile_id,sp.staff_code,sp.full_name,
                       r.payroll_month
                  FROM app.payroll_payslip p
                  JOIN app.staff_profile sp ON sp.tenant_id=p.tenant_id AND sp.staff_profile_id=p.staff_profile_id
                  JOIN app.payroll_run r ON r.tenant_id=p.tenant_id AND r.payroll_run_id=p.payroll_run_id
                 WHERE p.tenant_id=? AND p.institution_id=? AND p.payroll_run_id=?
                 ORDER BY sp.staff_code
                """,(rs,row)->new PayslipView(rs.getObject("payroll_payslip_id",UUID.class),
                    rs.getObject("file_object_id",UUID.class),rs.getObject("staff_profile_id",UUID.class),
                    rs.getString("staff_code"),rs.getString("full_name"),
                    YearMonth.from(rs.getDate("payroll_month").toLocalDate()),institutionId),
                tenantId,institutionId,runId);
        for(PayslipView row:rows) {
            access.authorizeSalaryView(new RbacPrincipal(tenantId,principal.userAccountId()),
                    institutionId,row.staffProfileId());
            audit.record(tenantId,institutionId,row.staffProfileId(),principal.userAccountId(),"PAYSLIP");
        }
        return rows;
    }

    @Transactional
    public PayslipView ownPayslip(UUID tenantId,TenantPrincipal principal,UUID institutionId,UUID runId) {
        RbacPrincipal caller=new RbacPrincipal(tenantId,principal.userAccountId());
        permissions.authorize(caller,"SELF_SERVICE_VIEW",RbacScope.institution(institutionId),
                RbacTarget.of(principal.userAccountId()));
        UUID staffProfileId=jdbc.query("""
                SELECT DISTINCT sp.staff_profile_id FROM app.staff_profile sp
                  JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id
                   AND sa.staff_profile_id=sp.staff_profile_id AND sa.institution_id=? AND sa.status='ACTIVE'
                 WHERE sp.tenant_id=? AND sp.user_account_id=? AND sp.employment_status='ACTIVE'
                """,rs->rs.next()?rs.getObject(1,UUID.class):null,institutionId,tenantId,principal.userAccountId());
        if(staffProfileId==null) throw new ResourceNotFoundException(
                "No staff payslip is available for this account. Contact your institution Admin.");
        PayslipView row=jdbc.query("""
                SELECT p.payroll_payslip_id,p.file_object_id,p.staff_profile_id,sp.staff_code,sp.full_name,
                       r.payroll_month
                  FROM app.payroll_payslip p
                  JOIN app.staff_profile sp ON sp.tenant_id=p.tenant_id AND sp.staff_profile_id=p.staff_profile_id
                  JOIN app.payroll_run r ON r.tenant_id=p.tenant_id AND r.payroll_run_id=p.payroll_run_id
                 WHERE p.tenant_id=? AND p.institution_id=? AND p.payroll_run_id=? AND p.staff_profile_id=?
                """,rs->rs.next()?new PayslipView(rs.getObject("payroll_payslip_id",UUID.class),
                    rs.getObject("file_object_id",UUID.class),rs.getObject("staff_profile_id",UUID.class),
                    rs.getString("staff_code"),rs.getString("full_name"),
                    YearMonth.from(rs.getDate("payroll_month").toLocalDate()),institutionId):null,
                tenantId,institutionId,runId,staffProfileId);
        if(row==null) throw new ResourceNotFoundException(
                "Your payslip is not available for this month yet. Contact your institution Admin.");
        audit.record(tenantId,institutionId,staffProfileId,principal.userAccountId(),"PAYSLIP");
        return row;
    }

    @Transactional(readOnly=true)
    public UUID adminPayslipFileId(UUID tenantId,TenantPrincipal principal,UUID institutionId,
            UUID runId,UUID payslipId) {
        PayslipFile file=jdbc.query("""
                SELECT p.file_object_id,p.staff_profile_id
                  FROM app.payroll_payslip p
                 WHERE p.tenant_id=? AND p.institution_id=? AND p.payroll_run_id=?
                   AND p.payroll_payslip_id=?
                """,rs->rs.next()?new PayslipFile(rs.getObject("file_object_id",UUID.class),
                    institutionId,rs.getObject("staff_profile_id",UUID.class)):null,
                tenantId,institutionId,runId,payslipId);
        if(file==null || file.fileId()==null) throw new ResourceNotFoundException(
                "This payslip could not be found in the selected institution.");
        access.authorizeSalaryView(new RbacPrincipal(tenantId,principal.userAccountId()),
                institutionId,file.staffProfileId());
        return file.fileId();
    }

    @Transactional(readOnly=true)
    public UUID ownPayslipFileId(UUID tenantId,TenantPrincipal principal,UUID payslipId) {
        PayslipFile file=jdbc.query("""
                SELECT p.file_object_id,p.institution_id
                  FROM app.payroll_payslip p JOIN app.staff_profile sp
                    ON sp.tenant_id=p.tenant_id AND sp.staff_profile_id=p.staff_profile_id
                 WHERE p.tenant_id=? AND p.payroll_payslip_id=? AND sp.user_account_id=?
                """,rs->rs.next()?new PayslipFile(rs.getObject("file_object_id",UUID.class),
                    rs.getObject("institution_id",UUID.class),null):null,
                tenantId,payslipId,principal.userAccountId());
        if(file==null || file.fileId()==null) throw new ResourceNotFoundException(
                "This payslip is not available for your account. Contact your institution Admin.");
        permissions.authorize(new RbacPrincipal(tenantId,principal.userAccountId()),
                "SELF_SERVICE_VIEW",RbacScope.institution(file.institutionId()),
                RbacTarget.of(principal.userAccountId()));
        return file.fileId();
    }

    @Transactional
    public List<PayslipView> ownPayslips(UUID tenantId,TenantPrincipal principal) {
        List<PayslipView> rows=jdbc.query("""
                SELECT p.payroll_payslip_id,p.file_object_id,p.staff_profile_id,sp.staff_code,sp.full_name,
                       r.payroll_month,p.institution_id
                  FROM app.payroll_payslip p
                  JOIN app.staff_profile sp ON sp.tenant_id=p.tenant_id AND sp.staff_profile_id=p.staff_profile_id
                  JOIN app.payroll_run r ON r.tenant_id=p.tenant_id AND r.payroll_run_id=p.payroll_run_id
                 WHERE p.tenant_id=? AND sp.user_account_id=?
                 ORDER BY r.payroll_month DESC
                """,(rs,row)->new PayslipView(rs.getObject("payroll_payslip_id",UUID.class),
                    rs.getObject("file_object_id",UUID.class),rs.getObject("staff_profile_id",UUID.class),
                    rs.getString("staff_code"),rs.getString("full_name"),
                    YearMonth.from(rs.getDate("payroll_month").toLocalDate()),
                    rs.getObject("institution_id",UUID.class)),
                tenantId,principal.userAccountId());
        for(PayslipView row:rows) {
            permissions.authorize(new RbacPrincipal(tenantId,principal.userAccountId()),
                    "SELF_SERVICE_VIEW",RbacScope.institution(row.institutionId()),
                    RbacTarget.of(principal.userAccountId()));
            audit.record(tenantId,row.institutionId(),row.staffProfileId(),principal.userAccountId(),"PAYSLIP");
        }
        return rows;
    }

    /**
     * TPA-27: the signed-in person's own approved salary, one row per institution: the one that applies today, or the
     * next one when none has started. Waiting and rejected changes are never returned.
     */
    @Transactional
    public List<OwnSalaryView> ownSalary(UUID tenantId,TenantPrincipal principal) {
        RbacPrincipal caller=new RbacPrincipal(tenantId,principal.userAccountId());
        permissions.authorize(caller,"SELF_SERVICE_VIEW",permissions.ownScope(caller),RbacTarget.of(principal.userAccountId()));
        List<OwnSalaryView> rows=jdbc.query("""
                SELECT DISTINCT ON (a.institution_id) a.institution_id,a.staff_profile_id,i.institution_name,
                       a.effective_from,a.basic_amount,
                       a.basic_amount+COALESCE((SELECT sum(COALESCE(ac.amount,round(a.basic_amount*ac.percentage/100,2)))
                          FROM app.staff_salary_assignment_component ac
                          JOIN app.salary_component c ON c.tenant_id=ac.tenant_id AND c.institution_id=ac.institution_id
                           AND c.salary_component_id=ac.salary_component_id AND c.component_kind='EARNING'
                         WHERE ac.tenant_id=a.tenant_id
                           AND ac.staff_salary_assignment_id=a.staff_salary_assignment_id),0) AS monthly_earnings
                  FROM app.staff_salary_assignment a
                  JOIN app.staff_salary_assignment_decision d
                    ON d.tenant_id=a.tenant_id AND d.institution_id=a.institution_id
                   AND d.staff_salary_assignment_id=a.staff_salary_assignment_id
                   AND d.approval_request_id=a.approval_request_id AND d.decision='APPROVED'
                  JOIN app.staff_profile sp ON sp.tenant_id=a.tenant_id AND sp.staff_profile_id=a.staff_profile_id
                  JOIN app.institution i ON i.tenant_id=a.tenant_id AND i.institution_id=a.institution_id
                 WHERE a.tenant_id=? AND sp.user_account_id=? AND (a.effective_to IS NULL OR a.effective_to>=CURRENT_DATE)
                 ORDER BY a.institution_id,(a.effective_from<=CURRENT_DATE) DESC,
                          abs(a.effective_from-CURRENT_DATE),a.revision_no DESC
                """,(rs,row)->new OwnSalaryView(rs.getObject("institution_id",UUID.class),
                    rs.getObject("staff_profile_id",UUID.class),rs.getString("institution_name"),
                    rs.getDate("effective_from").toLocalDate(),rs.getBigDecimal("basic_amount"),
                    rs.getBigDecimal("monthly_earnings")),
                tenantId,principal.userAccountId());
        for(OwnSalaryView row:rows) audit.record(tenantId,row.institutionId(),row.staffProfileId(),
                principal.userAccountId(),"SALARY_ASSIGNMENT");
        return rows;
    }

    public record OwnSalaryView(UUID institutionId,UUID staffProfileId,String institutionName,
            java.time.LocalDate effectiveFrom,java.math.BigDecimal basicAmount,java.math.BigDecimal monthlyEarnings) {}

    @Transactional
    public BankExport bankCsv(UUID tenantId,TenantPrincipal principal,UUID institutionId,UUID runId) {
        if(bankDetails==null) throw new BusinessRuleViolationException("BANK_DETAILS_SOURCE_UNAVAILABLE",
                "Staff bank details are not connected yet. Ask your institution Admin to complete the bank-details setup.");
        String runStatus=jdbc.query("""
                SELECT status FROM app.payroll_run
                 WHERE tenant_id=? AND institution_id=? AND payroll_run_id=?
                """,rs->rs.next()?rs.getString(1):null,tenantId,institutionId,runId);
        if(!"LOCKED".equals(runStatus) && !"PAID".equals(runStatus)) {
            throw new BusinessRuleViolationException("BANK_EXPORT_MONTH_NOT_LOCKED",
                    "Bank export is available after the payroll month is locked.");
        }
        java.time.LocalDate payrollMonth=jdbc.query("""
                SELECT payroll_month FROM app.payroll_run
                 WHERE tenant_id=? AND institution_id=? AND payroll_run_id=?
                """,rs->rs.next()?rs.getDate(1).toLocalDate():null,tenantId,institutionId,runId);
        if(payrollMonth==null) throw new ResourceNotFoundException(
                "The selected payroll month could not be found in this institution.");
        java.time.LocalDate bankDetailsAsOf=payrollMonth.withDayOfMonth(payrollMonth.lengthOfMonth());
        List<BankLine> lines=jdbc.query("""
                SELECT l.staff_profile_id,sp.staff_code,sp.full_name,l.net_amount
                  FROM app.payroll_line l JOIN app.staff_profile sp
                    ON sp.tenant_id=l.tenant_id AND sp.staff_profile_id=l.staff_profile_id
                 WHERE l.tenant_id=? AND l.institution_id=? AND l.payroll_run_id=?
                 ORDER BY sp.staff_code
                """,(rs,row)->new BankLine(rs.getObject("staff_profile_id",UUID.class),
                    rs.getString("staff_code"),rs.getString("full_name"),rs.getBigDecimal("net_amount")),
                tenantId,institutionId,runId);
        StringBuilder csv=new StringBuilder("Staff code,Staff name,Account holder,Bank name,Account number,IFSC,Net pay (INR)\r\n");
        for(BankLine line:lines) {
            access.authorizeSalaryView(new RbacPrincipal(tenantId,principal.userAccountId()),
                    institutionId,line.staffProfileId());
            java.util.Optional<PayrollBankDetailsReadPort.BankDetails> available=bankDetails.findForStaff(
                    tenantId,institutionId,line.staffProfileId(),bankDetailsAsOf);
            // Staff without an approved effective payout account are listed separately in the
            // export screen and deliberately omitted from the bank file (never blank columns).
            if(available.isEmpty()) continue;
            PayrollBankDetailsReadPort.BankDetails bank=available.get();
            audit.record(tenantId,institutionId,line.staffProfileId(),principal.userAccountId(),"BANK_EXPORT");
            csv.append(csv(line.staffCode())).append(',')
                .append(csv(line.staffName())).append(',')
                .append(csv(bank.accountHolder())).append(',')
                .append(csv(bank.bankName())).append(',')
                .append(csv(bank.accountNumber())).append(',')
                .append(csv(bank.ifscCode())).append(',')
                .append(csv(RupeeFormat.formatForPdf(line.netAmount()))).append("\r\n");
        }
        return new BankExport("payroll-bank-"+runId+".csv",csv.toString());
    }

    private static String csv(String value) {
        String text = value == null ? "" : value;
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
    public record SalaryAssignmentView(UUID revisionId,java.time.LocalDate effectiveFrom,
            java.math.BigDecimal basicAmount,String approvalStatus,String changeReason) {}
    public record PayslipView(UUID payslipId,UUID fileId,UUID staffProfileId,String staffCode,
            String staffName,YearMonth month,UUID institutionId) {}
    public record BankExport(String filename,String csv) {}
    private record PayslipFile(UUID fileId,UUID institutionId,UUID staffProfileId) {}
    private record BankLine(UUID staffProfileId,String staffCode,String staffName,java.math.BigDecimal netAmount) {}
}
