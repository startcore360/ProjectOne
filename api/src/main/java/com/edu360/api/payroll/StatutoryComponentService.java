package com.edu360.api.payroll;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;

@Service
public class StatutoryComponentService {
    public static final String ACCOUNTANT_NOTICE =
            "The institution must confirm provident fund, professional tax and tax deducted at source rates with its accountant before finalising payroll.";
    private static final java.util.Map<String,String> STATUTORY_NAMES=java.util.Map.of(
            "PROVIDENT_FUND","Provident fund",
            "PROFESSIONAL_TAX","Professional tax",
            "TAX_DEDUCTED_AT_SOURCE","Tax deducted at source");

    private final JdbcTemplate jdbc;
    private final PayrollOwnerAccessGuard access;
    private final PayrollSensitiveAccessAudit audit;

    public StatutoryComponentService(JdbcTemplate jdbc,PayrollOwnerAccessGuard access,PayrollSensitiveAccessAudit audit) {
        this.jdbc=jdbc;this.access=access;this.audit=audit;
    }

    /**
     * NEW-08 (retest 22 Dec): retire a salary component (e.g. a "Basic Pay" line that repeats the basic). Refused
     * while an active template still uses it, so a template never points at a hidden component. Salaries already
     * set keep their copied amounts, and payroll does not read is_active, so nothing already approved changes.
     * Saving a component with the same code again makes it active again.
     */
    @Transactional
    public void retire(UUID tenantId,TenantPrincipal principal,UUID institutionId,UUID componentId) {
        access.authorize(new RbacPrincipal(tenantId,principal.userAccountId()),institutionId,
                "STAFF_RECORD_MANAGE","SALARY_STRUCTURE_EDIT",RbacTarget.NONE);
        Boolean inUse=jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM app.salary_template_component tc
                  JOIN app.salary_template t ON t.tenant_id=tc.tenant_id AND t.salary_template_id=tc.salary_template_id
                 WHERE tc.tenant_id=? AND tc.institution_id=? AND tc.salary_component_id=? AND t.is_active=true)
                """,Boolean.class,tenantId,institutionId,componentId);
        if(Boolean.TRUE.equals(inUse)) {
            throw new com.edu360.api.exception.BusinessRuleViolationException("SALARY_COMPONENT_IN_USE",
                    "A salary template still uses this component. Retire that template first, then retire the component.");
        }
        int changed=jdbc.update("""
                UPDATE app.salary_component SET is_active=false
                 WHERE tenant_id=? AND institution_id=? AND salary_component_id=? AND is_active=true
                """,tenantId,institutionId,componentId);
        if(changed!=1) {
            throw new com.edu360.api.exception.ResourceNotFoundException(
                    "This salary component was not found or is already retired. Refresh the page.");
        }
    }

    @Transactional
    public SalaryComponentView save(UUID tenantId,TenantPrincipal principal,UUID institutionId,ComponentCommand command) {
        RbacPrincipal caller=new RbacPrincipal(tenantId,principal.userAccountId());
        access.authorize(caller,institutionId,"STAFF_RECORD_MANAGE","SALARY_STRUCTURE_EDIT",RbacTarget.NONE);
        validate(command);
        String code=command.componentCode().trim().toUpperCase(java.util.Locale.ROOT);
        boolean statutory=command.statutory();
        if(statutory && (!STATUTORY_NAMES.containsKey(code) || !"DEDUCTION".equals(command.componentKind()))) {
            throw new IllegalArgumentException("Choose provident fund, professional tax or tax deducted at source as a deduction component.");
        }
        String name=statutory?STATUTORY_NAMES.get(code):command.componentName().trim();
        UUID componentId=jdbc.query("""
                SELECT salary_component_id FROM app.salary_component
                 WHERE tenant_id=? AND institution_id=? AND component_code=?
                """,rs->rs.next()?rs.getObject(1,UUID.class):null,tenantId,institutionId,code);
        if(componentId==null) {
            componentId=UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO app.salary_component
                      (tenant_id,salary_component_id,institution_id,component_code,component_name,
                       component_kind,calculation_basis,default_amount,default_percentage,is_statutory,created_by)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?)
                    """,tenantId,componentId,institutionId,code,name,command.componentKind(),
                    command.calculationBasis(),command.amount(),command.percentage(),statutory,principal.userAccountId());
        } else {
            jdbc.update("""
                    UPDATE app.salary_component
                       SET component_name=?,component_kind=?,calculation_basis=?,default_amount=?,
                           default_percentage=?,is_statutory=?,is_active=true
                     WHERE tenant_id=? AND institution_id=? AND salary_component_id=?
                    """,name,command.componentKind(),command.calculationBasis(),command.amount(),
                    command.percentage(),statutory,tenantId,institutionId,componentId);
        }
        return new SalaryComponentView(componentId,code,name,command.componentKind(),
                command.calculationBasis(),command.amount(),command.percentage(),statutory,
                statutory?ACCOUNTANT_NOTICE:null);
    }

    @Transactional
    public List<SalaryComponentView> list(UUID tenantId,TenantPrincipal principal,UUID institutionId) {
        RbacPrincipal caller=new RbacPrincipal(tenantId,principal.userAccountId());
        access.authorize(caller,institutionId,"STAFF_RECORD_VIEW","SALARY_STRUCTURE_EDIT",RbacTarget.NONE);
        audit.recordStructureView(tenantId,institutionId,principal.userAccountId(),"SALARY_COMPONENTS");
        return jdbc.query("""
                SELECT salary_component_id,component_code,component_name,component_kind,
                       calculation_basis,default_amount,default_percentage,is_statutory
                  FROM app.salary_component
                 WHERE tenant_id=? AND institution_id=? AND is_active=true
                 ORDER BY is_statutory DESC,component_name
                """,(rs,row)->new SalaryComponentView(rs.getObject("salary_component_id",UUID.class),
                    rs.getString("component_code"),rs.getString("component_name"),rs.getString("component_kind"),
                    rs.getString("calculation_basis"),rs.getBigDecimal("default_amount"),
                    rs.getBigDecimal("default_percentage"),rs.getBoolean("is_statutory"),
                    rs.getBoolean("is_statutory")?ACCOUNTANT_NOTICE:null),tenantId,institutionId);
    }

    private static void validate(ComponentCommand command) {
        if(command==null || command.componentCode()==null || command.componentCode().isBlank()
                || command.componentKind()==null || command.calculationBasis()==null
                || (!command.statutory() && (command.componentName()==null || command.componentName().isBlank()))) {
            throw new IllegalArgumentException("Enter a component code, kind and calculation rule.");
        }
        if(!List.of("EARNING","DEDUCTION").contains(command.componentKind())
                || !List.of("FIXED","PERCENTAGE_OF_BASIC").contains(command.calculationBasis())) {
            throw new IllegalArgumentException("Choose an earning or deduction and a fixed amount or percentage of basic.");
        }
        if(command.amount()!=null && command.amount().signum()<0
                || command.percentage()!=null && command.percentage().signum()<0
                || ((command.amount()==null)==(command.percentage()==null))) {
            throw new IllegalArgumentException("Enter exactly one non-negative amount or percentage.");
        }
        if("FIXED".equals(command.calculationBasis()) && command.amount()==null
                || "PERCENTAGE_OF_BASIC".equals(command.calculationBasis()) && command.percentage()==null) {
            throw new IllegalArgumentException("The amount or percentage must match the selected calculation rule.");
        }
    }

    public record ComponentCommand(String componentCode,String componentName,String componentKind,
            String calculationBasis,BigDecimal amount,BigDecimal percentage,boolean statutory) {}
    public record SalaryComponentView(UUID componentId,String componentCode,String componentName,
            String componentKind,String calculationBasis,BigDecimal amount,BigDecimal percentage,
            boolean statutory,String accountantNotice) {}
}
