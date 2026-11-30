package com.edu360.api.payroll;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;

@Service
public class PayrollAdjustmentService {
    private final JdbcTemplate jdbc;
    private final PayrollOwnerAccessGuard access;

    public PayrollAdjustmentService(JdbcTemplate jdbc,PayrollOwnerAccessGuard access) {
        this.jdbc=jdbc;this.access=access;
    }

    @Transactional
    public AdjustmentResult add(UUID tenantId,TenantPrincipal principal,UUID institutionId,
            UUID runId,UUID lineId,AdjustmentCommand command) {
        RbacPrincipal caller=new RbacPrincipal(tenantId,principal.userAccountId());
        access.authorize(caller,institutionId,"STAFF_RECORD_MANAGE","PAYROLL_GENERATE",RbacTarget.NONE);
        if(command==null || command.kind()==null || command.amount()==null
                || command.amount().signum()<=0 || command.reason()==null
                || command.reason().trim().length()<5 || command.reason().trim().length()>500) {
            throw new IllegalArgumentException("Enter a positive adjustment amount and a reason of 5 to 500 characters.");
        }
        String kind=command.kind().trim().toUpperCase(java.util.Locale.ROOT);
        if(!java.util.Set.of("BONUS","ADVANCE_RECOVERY","ARREARS").contains(kind)) {
            throw new IllegalArgumentException("Choose a bonus, advance recovery or arrears adjustment.");
        }
        BigDecimal amount=command.amount().setScale(0,RoundingMode.HALF_UP);
        Line line=jdbc.query("""
                SELECT l.payroll_line_id,l.payroll_run_id,l.gross_amount,l.earnings,l.deductions,l.net_amount,r.status
                  FROM app.payroll_line l JOIN app.payroll_run r
                    ON r.tenant_id=l.tenant_id AND r.payroll_run_id=l.payroll_run_id
                 WHERE l.tenant_id=? AND l.institution_id=? AND l.payroll_run_id=?
                   AND l.payroll_line_id=? FOR UPDATE
                """,rs->rs.next()?new Line(rs.getObject("payroll_line_id",UUID.class),
                    rs.getObject("payroll_run_id",UUID.class),rs.getBigDecimal("gross_amount"),
                    rs.getBigDecimal("earnings"),rs.getBigDecimal("deductions"),
                    rs.getBigDecimal("net_amount"),rs.getString("status")):null,
                tenantId,institutionId,runId,lineId);
        if(line==null) throw new BusinessRuleViolationException("PAYROLL_LINE_NOT_FOUND",
                "The staff payroll line could not be found in this institution.");
        if(!"DRAFT".equals(line.status())) throw new BusinessRuleViolationException("PAYROLL_MONTH_LOCKED",
                "Adjustments can be changed only while payroll is a draft. Request an audited unlock after it is locked.");
        BigDecimal gross=line.gross(),earnings=line.earnings(),deductions=line.deductions(),net=line.net();
        switch(kind) {
            case "BONUS","ARREARS" -> { gross=gross.add(amount); earnings=earnings.add(amount); net=net.add(amount); }
            case "ADVANCE_RECOVERY" -> {
                if(amount.compareTo(net)>0) throw new BusinessRuleViolationException("ADJUSTMENT_EXCEEDS_NET_PAY",
                        "The advance recovery is greater than the staff member's remaining take-home pay. Review the amount.");
                deductions=deductions.add(amount); net=net.subtract(amount);
            }
            default -> throw new IllegalArgumentException("Unsupported payroll adjustment.");
        }
        jdbc.update("""
                INSERT INTO app.payroll_adjustment
                  (tenant_id,payroll_adjustment_id,payroll_line_id,institution_id,adjustment_kind,amount,reason,created_by)
                VALUES (?,?,?,?,?,?,?,?)
                """,tenantId,UUID.randomUUID(),lineId,institutionId,kind,amount,command.reason().trim(),principal.userAccountId());
        jdbc.update("""
                UPDATE app.payroll_line
                   SET gross_amount=?,earnings=?,deductions=?,net_amount=?
                 WHERE tenant_id=? AND payroll_line_id=?
                """,gross,earnings,deductions,net,tenantId,lineId);
        return new AdjustmentResult(lineId,kind,amount,
                "The adjustment has been added to this draft and will appear on the payslip.");
    }

    private record Line(UUID id,UUID runId,BigDecimal gross,BigDecimal earnings,
            BigDecimal deductions,BigDecimal net,String status) {}
    public record AdjustmentCommand(String kind,BigDecimal amount,String reason) {}
    public record AdjustmentResult(UUID payrollLineId,String kind,BigDecimal amount,String message) {}
}
