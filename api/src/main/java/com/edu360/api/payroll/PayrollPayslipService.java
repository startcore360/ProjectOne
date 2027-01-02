package com.edu360.api.payroll;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.files.FileService;
import com.edu360.api.files.FileUploadResponse;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;

@Service
public class PayrollPayslipService {
    private final JdbcTemplate jdbc;
    private final PayrollOwnerAccessGuard access;
    private final PayslipPdfRenderer renderer;
    private final FileService files;

    public PayrollPayslipService(JdbcTemplate jdbc, PayrollOwnerAccessGuard access,
            PayslipPdfRenderer renderer, FileService files) {
        this.jdbc=jdbc; this.access=access; this.renderer=renderer; this.files=files;
    }

    @Transactional
    public PayslipGenerationResult generate(UUID tenantId, TenantPrincipal principal,
            UUID institutionId, UUID runId) {
        RbacPrincipal caller=new RbacPrincipal(tenantId,principal.userAccountId());
        access.authorize(caller,institutionId,"STAFF_RECORD_MANAGE","PAYROLL_GENERATE",RbacTarget.NONE);
        Run run=jdbc.query("""
                SELECT r.status,r.payroll_month,i.institution_name,i.institution_type
                  FROM app.payroll_run r JOIN app.institution i
                    ON i.tenant_id=r.tenant_id AND i.institution_id=r.institution_id
                 WHERE r.tenant_id=? AND r.institution_id=? AND r.payroll_run_id=? FOR UPDATE
                """,rs->rs.next()?new Run(rs.getString("status"),
                    java.time.YearMonth.from(rs.getDate("payroll_month").toLocalDate()),
                    rs.getString("institution_name"),rs.getString("institution_type")):null,
                tenantId,institutionId,runId);
        if(run==null) throw new BusinessRuleViolationException("PAYROLL_RUN_NOT_FOUND",
                "This payroll month could not be found in the selected institution.");
        if(!"LOCKED".equals(run.status()) && !"PAID".equals(run.status())) {
            throw new BusinessRuleViolationException("PAYSLIP_MONTH_NOT_LOCKED",
                    "Payslips are available after the payroll month is locked. Approve and lock the run first.");
        }
        List<Line> lines=jdbc.query("""
                SELECT l.payroll_line_id,l.staff_profile_id,sp.full_name,sp.staff_code,
                       l.present_days,l.half_days,l.paid_leave_days,l.loss_of_pay_days,
                       l.basic_amount,l.earnings,l.deductions,l.loss_of_pay_amount,l.gross_amount,l.net_amount,l.unpaid_off_days
                  FROM app.payroll_line l JOIN app.staff_profile sp
                    ON sp.tenant_id=l.tenant_id AND sp.staff_profile_id=l.staff_profile_id
                 WHERE l.tenant_id=? AND l.payroll_run_id=?
                 ORDER BY sp.staff_code
                """,(rs,row)->new Line(rs.getObject("payroll_line_id",UUID.class),
                    rs.getObject("staff_profile_id",UUID.class),rs.getString("full_name"),rs.getString("staff_code"),
                    rs.getBigDecimal("present_days"),rs.getBigDecimal("half_days"),rs.getBigDecimal("paid_leave_days"),
                    rs.getBigDecimal("loss_of_pay_days"),rs.getBigDecimal("basic_amount"),rs.getBigDecimal("earnings"),
                    rs.getBigDecimal("deductions"),rs.getBigDecimal("loss_of_pay_amount"),
                    rs.getBigDecimal("gross_amount"),rs.getBigDecimal("net_amount"),
                    rs.getBigDecimal("unpaid_off_days")),tenantId,runId);
        int generated=0, alreadyPresent=0;
        for(Line line:lines) {
            Integer existing=jdbc.queryForObject("""
                    SELECT count(*) FROM app.payroll_payslip
                     WHERE tenant_id=? AND payroll_run_id=? AND staff_profile_id=? AND file_object_id IS NOT NULL
                    """,Integer.class,tenantId,runId,line.staffId());
            if(existing!=null && existing>0){alreadyPresent++;continue;}
            UUID payslipId=UUID.randomUUID();
            List<PayslipPdfRenderer.Adjustment> adjustments=jdbc.query("""
                    SELECT adjustment_kind,reason,amount FROM app.payroll_adjustment
                     WHERE tenant_id=? AND payroll_line_id=? ORDER BY created_at
                    """,(rs,row)->new PayslipPdfRenderer.Adjustment(
                        rs.getString("adjustment_kind"),rs.getString("reason"),rs.getBigDecimal("amount")),
                    tenantId,line.lineId());
            PayslipPdfRenderer.PayslipData data=new PayslipPdfRenderer.PayslipData(
                    run.institutionName(),line.staffName(),line.staffCode(),run.month().toString(),
                    "SCHOOL".equalsIgnoreCase(run.institutionType())?"School":"College",
                    line.present(),line.half(),line.paidLeave(),line.lossOfPay(),line.basic(),line.earnings(),
                    line.deductions(),line.lossOfPayAmount(),line.gross(),line.net(),adjustments,line.unpaidOffDays());
            byte[] pdf=renderer.render(data);
            FileUploadResponse stored=files.upload(principal,
                    new GeneratedPdfMultipartFile("payslip-"+run.month()+".pdf",pdf),
                    "PAYSLIP",institutionId,"PAYSLIP",payslipId);
            jdbc.update("""
                    INSERT INTO app.payroll_payslip
                      (tenant_id,payroll_payslip_id,payroll_run_id,payroll_line_id,institution_id,
                       staff_profile_id,file_object_id,generated_by)
                    VALUES (?,?,?,?,?,?,?,?)
                    ON CONFLICT (tenant_id,payroll_run_id,staff_profile_id) DO UPDATE
                       SET file_object_id=EXCLUDED.file_object_id,generated_at=now(),generated_by=EXCLUDED.generated_by
                    """,tenantId,payslipId,runId,line.lineId(),institutionId,line.staffId(),
                    stored.fileId(),principal.userAccountId());
            generated++;
        }
        return new PayslipGenerationResult(runId,generated,alreadyPresent,
                generated==0?"Payslips are already available for this locked month."
                        :"Payslip PDFs were generated and stored securely for the locked month.");
    }

    private record Run(String status,YearMonth month,String institutionName,String institutionType) {}
    private record Line(UUID lineId,UUID staffId,String staffName,String staffCode,
            BigDecimal present,BigDecimal half,BigDecimal paidLeave,BigDecimal lossOfPay,
            BigDecimal basic,BigDecimal earnings,BigDecimal deductions,BigDecimal lossOfPayAmount,
            BigDecimal gross,BigDecimal net,BigDecimal unpaidOffDays) {}
    public record PayslipGenerationResult(UUID payrollRunId,int generated,int alreadyPresent,String message) {}
}
