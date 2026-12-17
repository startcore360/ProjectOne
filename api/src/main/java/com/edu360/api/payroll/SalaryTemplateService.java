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
public class SalaryTemplateService {
    private final JdbcTemplate jdbc;
    private final PayrollOwnerAccessGuard access;
    private final PayrollSensitiveAccessAudit audit;

    public SalaryTemplateService(JdbcTemplate jdbc,PayrollOwnerAccessGuard access,PayrollSensitiveAccessAudit audit) {
        this.jdbc=jdbc;this.access=access;this.audit=audit;
    }

    @Transactional
    public SalaryTemplateView create(UUID tenantId,TenantPrincipal principal,UUID institutionId,TemplateCommand command) {
        access.authorize(new RbacPrincipal(tenantId,principal.userAccountId()),institutionId,
                "STAFF_RECORD_MANAGE","SALARY_STRUCTURE_EDIT",RbacTarget.NONE);
        validate(command);
        for(TemplateComponent component:command.components()) {
            java.util.Map<String,Object> rule=jdbc.query("""
                    SELECT component_kind,calculation_basis FROM app.salary_component
                     WHERE tenant_id=? AND institution_id=? AND salary_component_id=? AND is_active=true
                    """,rs->rs.next()?java.util.Map.of("kind",rs.getString(1),"basis",rs.getString(2)):null,
                    tenantId,institutionId,component.componentId());
            String basis=rule==null?null:(String)rule.get("basis");
            if(basis==null || ("FIXED".equals(basis) && component.amount()==null)
                    || ("PERCENTAGE_OF_BASIC".equals(basis) && component.percentage()==null)) {
                throw new IllegalArgumentException("A selected component no longer matches its configured calculation rule. Refresh the component list.");
            }
            // BLK-08: basic salary is the template's monthly basic, counted once. A fixed earning equal to the
            // monthly basic is a second copy of basic and would pay it twice, so it is refused here.
            if("EARNING".equals(rule.get("kind")) && "FIXED".equals(basis)
                    && command.basicAmount().signum()>0 && component.amount()!=null
                    && command.basicAmount().compareTo(component.amount())==0) {
                throw new IllegalArgumentException(
                        "This template already pays a monthly basic salary of "+command.basicAmount()
                        +". Remove the earning component that repeats the basic amount, or set the monthly basic to 0.");
            }
        }
        UUID templateId=UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.salary_template
                  (tenant_id,salary_template_id,institution_id,staff_category,template_name,basic_amount,created_by)
                VALUES (?,?,?,?,?,?,?)
                """,tenantId,templateId,institutionId,command.staffCategory(),command.templateName().trim(),
                command.basicAmount(),principal.userAccountId());
        for(TemplateComponent component:command.components()) {
            jdbc.update("""
                    INSERT INTO app.salary_template_component
                      (tenant_id,salary_template_component_id,institution_id,salary_template_id,
                       salary_component_id,amount,percentage)
                    VALUES (?,?,?,?,?,?,?)
                    """,tenantId,UUID.randomUUID(),institutionId,templateId,
                    component.componentId(),component.amount(),component.percentage());
        }
        return new SalaryTemplateView(templateId,command.staffCategory(),command.templateName().trim(),
                command.basicAmount(),command.components());
    }

    @Transactional
    public List<SalaryTemplateView> list(UUID tenantId,TenantPrincipal principal,UUID institutionId) {
        access.authorize(new RbacPrincipal(tenantId,principal.userAccountId()),institutionId,
                "STAFF_RECORD_VIEW","SALARY_STRUCTURE_EDIT",RbacTarget.NONE);
        audit.recordStructureView(tenantId,institutionId,principal.userAccountId(),"SALARY_TEMPLATES");
        List<TemplateHead> heads=jdbc.query("""
                SELECT salary_template_id,staff_category,template_name,basic_amount
                  FROM app.salary_template WHERE tenant_id=? AND institution_id=? AND is_active=true
                 ORDER BY staff_category,template_name
                """,(rs,row)->new TemplateHead(rs.getObject("salary_template_id",UUID.class),
                    rs.getString("staff_category"),rs.getString("template_name"),rs.getBigDecimal("basic_amount")),
                tenantId,institutionId);
        return heads.stream().map(head->new SalaryTemplateView(head.id(),head.category(),head.name(),
                head.basic(),jdbc.query("""
                    SELECT salary_component_id,amount,percentage
                      FROM app.salary_template_component
                     WHERE tenant_id=? AND institution_id=? AND salary_template_id=?
                    """,(rs,row)->new TemplateComponent(rs.getObject("salary_component_id",UUID.class),
                        rs.getBigDecimal("amount"),rs.getBigDecimal("percentage")),
                    tenantId,institutionId,head.id()))).toList();
    }

    private static void validate(TemplateCommand command) {
        if(command==null || command.staffCategory()==null
                || !List.of("TEACHING","NON_TEACHING","CONTRACT").contains(command.staffCategory())
                || command.templateName()==null || command.templateName().isBlank()
                || command.templateName().trim().length()>120 || command.basicAmount()==null
                || command.basicAmount().signum()<0) {
            throw new IllegalArgumentException("Enter a staff category, template name and non-negative basic salary.");
        }
        for(TemplateComponent component:command.components()) {
            if(component.componentId()==null || ((component.amount()==null)==(component.percentage()==null))
                    || component.amount()!=null && component.amount().signum()<0
                    || component.percentage()!=null && component.percentage().signum()<0) {
                throw new IllegalArgumentException("Each template component needs either a non-negative amount or a non-negative percentage.");
            }
        }
    }

    private record TemplateHead(UUID id,String category,String name,BigDecimal basic) {}
    public record TemplateComponent(UUID componentId,BigDecimal amount,BigDecimal percentage) {}
    public record TemplateCommand(String staffCategory,String templateName,BigDecimal basicAmount,
            List<TemplateComponent> components) {
        public TemplateCommand { components=components==null?List.of():List.copyOf(components); }
    }
    public record SalaryTemplateView(UUID templateId,String staffCategory,String templateName,
            BigDecimal basicAmount,List<TemplateComponent> components) {
        public SalaryTemplateView { components=List.copyOf(components); }
    }
}
