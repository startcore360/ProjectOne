package com.edu360.api.payroll;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalCountPublisher;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;

/** Creates immutable pending salary revisions and their shared approval-inbox request. */
@Service
public class SalaryAssignmentService {
    private final JdbcTemplate jdbc;
    private final PayrollOwnerAccessGuard access;
    private ApprovalCountPublisher approvalCounts;
    private com.edu360.api.approval.StandaloneSchoolApprovals standaloneApprovals;
    private com.edu360.api.approval.StandaloneCollegeApprovals collegeApprovals;

    /** Standalone-college approval ladder (decision TPA-16). Optional so existing callers and tests are unchanged. */
    @Autowired(required = false)
    public void setStandaloneCollegeApprovals(com.edu360.api.approval.StandaloneCollegeApprovals approvals) {
        this.collegeApprovals = approvals;
    }

    /** Standalone-school approval chain (decision TPA-16). Optional so existing callers and tests are unchanged. */
    @Autowired(required = false)
    public void setStandaloneSchoolApprovals(com.edu360.api.approval.StandaloneSchoolApprovals approvals) {
        this.standaloneApprovals = approvals;
    }

    public SalaryAssignmentService(JdbcTemplate jdbc, PayrollOwnerAccessGuard access) {
        this.jdbc = jdbc;
        this.access = access;
    }

    @Autowired(required = false)
    public void setApprovalCountPublisher(ApprovalCountPublisher publisher) {
        this.approvalCounts = publisher;
    }

    @Transactional
    public SalaryRevisionSubmitted submit(UUID tenantId, TenantPrincipal principal,
            UUID institutionId, SalaryAssignmentCommand command) {
        if (command == null || institutionId == null || !institutionId.equals(command.institutionId())) {
            throw new IllegalArgumentException("The salary assignment institution must match the selected institution.");
        }
        return submit(tenantId, principal, command);
    }

    @Transactional
    public SalaryRevisionSubmitted submit(UUID tenantId, TenantPrincipal principal,
            SalaryAssignmentCommand command) {
        RbacPrincipal caller = new RbacPrincipal(tenantId, principal.userAccountId());
        String activeRole = TenantContext.currentActiveRoleCode();
        if (activeRole == null || activeRole.isBlank()) {
            throw new UnauthorizedException("Choose your active institution role before submitting a salary change.");
        }
        access.authorize(caller, command.institutionId(), "STAFF_RECORD_MANAGE",
                "SALARY_STRUCTURE_EDIT", RbacTarget.of(command.staffProfileId()));
        validate(command);

        String institutionType = jdbc.query("""
                SELECT institution_type FROM app.institution
                 WHERE tenant_id=? AND institution_id=?
                """, rs -> rs.next() ? rs.getString(1) : null, tenantId, command.institutionId());
        if (institutionType == null) {
            throw new BusinessRuleViolationException("INSTITUTION_NOT_FOUND",
                    "The institution could not be found. Refresh the page or contact your Admin.");
        }
        boolean school = "SCHOOL".equalsIgnoreCase(institutionType);
        if (!school && !"COLLEGE".equalsIgnoreCase(institutionType)
                && !"UNIVERSITY".equalsIgnoreCase(institutionType)) {
            throw new BusinessRuleViolationException("INSTITUTION_TYPE_UNSUPPORTED",
                    "Salary changes are not available for this institution type. Contact EDU 360 support.");
        }

        Integer assigned = jdbc.queryForObject("""
                SELECT count(*) FROM app.staff_assignment
                 WHERE tenant_id=? AND institution_id=? AND staff_profile_id=?
                   AND status='ACTIVE' AND effective_from<=?
                   AND (effective_to IS NULL OR effective_to>=?)
                """, Integer.class, tenantId, command.institutionId(), command.staffProfileId(),
                command.effectiveFrom(), command.effectiveFrom());
        if (assigned == null || assigned == 0) {
            throw new BusinessRuleViolationException("STAFF_NOT_ASSIGNED_TO_INSTITUTION",
                    "This staff member is not actively assigned to the selected institution on the salary effective date.");
        }

        List<ComponentAmount> componentSnapshots = command.components();
        if (command.salaryTemplateId() != null) {
            String templateCategory = jdbc.query("""
                    SELECT staff_category FROM app.salary_template
                     WHERE tenant_id=? AND institution_id=? AND salary_template_id=? AND is_active=true
                    """, rs -> rs.next() ? rs.getString(1) : null,
                    tenantId, command.institutionId(), command.salaryTemplateId());
            String staffCategory = jdbc.query("""
                    SELECT staff_category FROM app.staff_profile
                     WHERE tenant_id=? AND staff_profile_id=?
                    """, rs -> rs.next() ? rs.getString(1) : null, tenantId, command.staffProfileId());
            if (templateCategory == null || staffCategory == null || !templateCategory.equals(staffCategory)) {
                throw new BusinessRuleViolationException("SALARY_TEMPLATE_CATEGORY_MISMATCH",
                        "Choose a salary template that matches this staff member's category, or ask your Admin to set the category first.");
            }
            if (componentSnapshots.isEmpty()) {
                componentSnapshots = jdbc.query("""
                        SELECT salary_component_id,amount,percentage
                          FROM app.salary_template_component
                         WHERE tenant_id=? AND institution_id=? AND salary_template_id=?
                        """, (rs, row) -> new ComponentAmount(
                            rs.getObject("salary_component_id", UUID.class),
                            rs.getBigDecimal("amount"), rs.getBigDecimal("percentage")),
                        tenantId, command.institutionId(), command.salaryTemplateId());
            }
        }

        for (ComponentAmount component : componentSnapshots) {
            java.util.Map<String,Object> rule=jdbc.query("""
                    SELECT component_kind,calculation_basis,component_code,component_name FROM app.salary_component
                     WHERE tenant_id=? AND institution_id=? AND salary_component_id=? AND is_active=true
                    """,rs->rs.next()?java.util.Map.of("kind",rs.getString(1),"basis",rs.getString(2),
                            "code",java.util.Objects.toString(rs.getString(3),""),"name",java.util.Objects.toString(rs.getString(4),"")):null,
                    tenantId,command.institutionId(),component.componentId());
            String basis=rule==null?null:(String)rule.get("basis");
            if (basis==null || ("FIXED".equals(basis) && component.amount()==null)
                    || ("PERCENTAGE_OF_BASIC".equals(basis) && component.percentage()==null)) {
                throw new BusinessRuleViolationException("SALARY_COMPONENT_RULE_MISMATCH",
                        "A salary component no longer matches its configured calculation rule. Refresh the template and try again.");
            }
            // BLK-08: basic is the assignment's basic_amount, counted once. A fixed earning equal to the basic
            // would pay it twice, so it is refused here (the same guard the template setup applies).
            // FN-49 (decision 23 Dec 2026): a fixed earning called "basic" (any amount) is also a second basic.
            if ("EARNING".equals(rule.get("kind")) && "FIXED".equals(basis)
                    && command.basicAmount()!=null && command.basicAmount().signum()>0
                    && (SalaryTemplateService.isBasicLine((String) rule.get("code"), (String) rule.get("name"))
                        || (component.amount()!=null && command.basicAmount().compareTo(component.amount())==0))) {
                throw new BusinessRuleViolationException("SALARY_BASIC_DUPLICATED",
                        "This salary already pays a monthly basic of "+command.basicAmount()
                        +". \""+rule.get("name")+"\" would pay basic a second time. Leave that component out, or set the basic to 0.");
            }
        }

        Boolean duplicate = jdbc.queryForObject("""
                SELECT EXISTS (
                  SELECT 1 FROM app.staff_salary_assignment a
                    JOIN app.approval_request r
                      ON r.tenant_id=a.tenant_id AND r.approval_request_id=a.approval_request_id
                   WHERE a.tenant_id=? AND a.institution_id=? AND a.staff_profile_id=?
                     AND a.effective_from=? AND a.basic_amount=?
                     AND a.salary_template_id IS NOT DISTINCT FROM ?
                     AND r.status IN ('PENDING','APPROVED'))
                """, Boolean.class, tenantId, command.institutionId(), command.staffProfileId(),
                command.effectiveFrom(), command.basicAmount(), command.salaryTemplateId());
        if (Boolean.TRUE.equals(duplicate)) {
            throw new BusinessRuleViolationException("SALARY_DUPLICATE",
                    "A salary like this is already waiting or active.");
        }

        UUID revisionId = UUID.randomUUID();
        UUID approvalId = UUID.randomUUID();
        Integer revisionNo = jdbc.queryForObject("""
                SELECT COALESCE(max(revision_no),0)+1 FROM app.staff_salary_assignment
                 WHERE tenant_id=? AND institution_id=? AND staff_profile_id=?
                """, Integer.class, tenantId, command.institutionId(), command.staffProfileId());
        java.time.OffsetDateTime now = com.edu360.api.time.SqlTime.nowUtc();
        jdbc.update("""
                INSERT INTO app.staff_salary_assignment
                  (tenant_id,staff_salary_assignment_id,institution_id,staff_profile_id,revision_no,
                   effective_from,basic_amount,salary_template_id,approval_request_id,change_reason,created_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """, tenantId, revisionId, command.institutionId(), command.staffProfileId(),
                revisionNo, command.effectiveFrom(), command.basicAmount(), command.salaryTemplateId(),
                approvalId, command.reason().trim(), principal.userAccountId());

        for (ComponentAmount component : componentSnapshots) {
            jdbc.update("""
                    INSERT INTO app.staff_salary_assignment_component
                      (tenant_id,assignment_component_id,institution_id,staff_salary_assignment_id,
                       salary_component_id,amount,percentage)
                    VALUES (?,?,?,?,?,?,?)
                    """, tenantId, UUID.randomUUID(), command.institutionId(), revisionId,
                    component.componentId(), component.amount(), component.percentage());
        }

        String process = school ? "SALARY_CHANGE_SCHOOL" : "SALARY_CHANGE_COLLEGE";
        boolean university = "UNIVERSITY".equalsIgnoreCase(institutionType);
        java.util.List<String> standaloneRoles = standaloneApprovals == null ? null
                : standaloneApprovals.stepRoles(tenantId, command.institutionId(),
                        com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind.MONEY, activeRole);
        if (standaloneRoles == null && collegeApprovals != null) {
            // Standalone college (TPA-16): the HR Manager verifies first, then the MONEY chain.
            standaloneRoles = collegeApprovals.hrThenMoneyStepRoles(tenantId, command.institutionId(), activeRole);
        }
        String approverRole;
        if (standaloneRoles != null) {
            approverRole = standaloneRoles.get(0);
        } else {
        approverRole = school ? "SCHOOL_PRINCIPAL"
                : (university ? "FINANCE_DIRECTOR" : "PRINCIPAL_COLLEGE");
        if (approverRole.equalsIgnoreCase(activeRole)) {
            approverRole = university ? "MANAGEMENT" : "FINANCE_DIRECTOR";
        }
        if (approverRole.equalsIgnoreCase(activeRole)) {
            throw new BusinessRuleViolationException("SECOND_SALARY_APPROVER_REQUIRED",
                    "A different authorised institution approver must approve this salary change. Ask the Management or Finance Director post to review it.");
        }
        }
        jdbc.update("""
                INSERT INTO app.approval_request
                  (tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,
                   requested_by_user_id,requester_active_role,status,current_step_no,created_at,created_by,
                   updated_at,updated_by,row_version)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,1)
                """, tenantId, approvalId, command.institutionId(), process, "SALARY_CHANGE_REQUEST",
                revisionId, principal.userAccountId(), activeRole, "PENDING", 1, now,
                principal.userAccountId(), now, principal.userAccountId());
        if (standaloneRoles != null) {
            if (standaloneApprovals != null) {
                standaloneApprovals.insertSteps(tenantId, approvalId, standaloneRoles, principal.userAccountId(), now);
            } else {
                collegeApprovals.insertSteps(tenantId, approvalId, standaloneRoles, principal.userAccountId(), now);
            }
        } else {
        jdbc.update("""
                INSERT INTO app.approval_step
                  (tenant_id,approval_step_id,approval_request_id,step_no,approver_role_code,decision,
                   created_at,created_by,updated_at,updated_by,row_version)
                VALUES (?,?,?,?,?,?,?,?,?,?,1)
                """, tenantId, UUID.randomUUID(), approvalId, 1, approverRole, "PENDING",
                now, principal.userAccountId(), now, principal.userAccountId());
        }

        if (approvalCounts != null) {
            approvalCounts.publishForRole(tenantId, command.institutionId(), approverRole);
        }
        return new SalaryRevisionSubmitted(revisionId, approvalId, "PENDING",
                standaloneRoles != null
                        ? "The salary change was sent for approval to "
                                + com.edu360.api.approval.StandaloneSchoolApprovals.chainWords(standaloneRoles)
                                + ". It will take effect only after approval."
                        : "The salary change is waiting for an independent approval. It will take effect only after approval.");
    }

    private static void validate(SalaryAssignmentCommand command) {
        if (command == null || command.institutionId() == null || command.staffProfileId() == null
                || command.effectiveFrom() == null || command.basicAmount() == null
                || command.basicAmount().signum() < 0 || command.reason() == null
                || command.reason().trim().length() < 5 || command.reason().trim().length() > 500) {
            throw new IllegalArgumentException("Choose a staff member, effective date and non-negative basic pay, and give a reason of 5 to 500 characters.");
        }
        for (ComponentAmount component : command.components()) {
            if (component.componentId() == null
                    || ((component.amount() == null) == (component.percentage() == null))
                    || (component.amount() != null && component.amount().signum() < 0)
                    || (component.percentage() != null && component.percentage().signum() < 0)) {
                throw new IllegalArgumentException("Each salary component needs either a non-negative amount or a non-negative percentage.");
            }
        }
    }

    public record ComponentAmount(UUID componentId, BigDecimal amount, BigDecimal percentage) {}
    public record SalaryAssignmentCommand(UUID institutionId, UUID staffProfileId, LocalDate effectiveFrom,
            BigDecimal basicAmount, UUID salaryTemplateId, List<ComponentAmount> components, String reason) {
        public SalaryAssignmentCommand { components = components == null ? List.of() : List.copyOf(components); }
    }
    public record SalaryRevisionSubmitted(UUID revisionId, UUID approvalRequestId, String status, String message) {}
}
