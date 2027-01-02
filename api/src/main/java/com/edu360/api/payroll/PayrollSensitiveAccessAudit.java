package com.edu360.api.payroll;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;

/** Required immutable salary-view audit writer. It stores identifiers and view kind only, never amounts or names. */
@Component
public class PayrollSensitiveAccessAudit {
    private final JdbcTemplate jdbc;

    public PayrollSensitiveAccessAudit(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional
    public void record(UUID tenantId, UUID institutionId, UUID staffProfileId, UUID viewerId, String viewKind) {
        boolean structureView = java.util.Set.of("SALARY_COMPONENTS","SALARY_TEMPLATES").contains(viewKind);
        boolean staffView = java.util.Set.of("SALARY_ASSIGNMENT","PAYROLL_LINE","PAYSLIP","BANK_EXPORT").contains(viewKind);
        if (tenantId == null || institutionId == null || viewerId == null
                || (staffView && staffProfileId == null)
                || (structureView && staffProfileId != null)
                || !(structureView || staffView)) {
            throw new IllegalArgumentException("A valid salary-view audit context is required.");
        }
        jdbc.update("""
                INSERT INTO app.payroll_salary_view_audit
                  (tenant_id,payroll_salary_view_audit_id,institution_id,staff_profile_id,viewer_user_id,view_kind)
                VALUES (?,?,?,?,?,?)
                """, tenantId, UUID.randomUUID(), institutionId, staffProfileId, viewerId, viewKind);
    }

    @Transactional
    public void recordStructureView(UUID tenantId,UUID institutionId,UUID viewerUserId,String viewKind) {
        if (!java.util.Set.of("SALARY_COMPONENTS","SALARY_TEMPLATES").contains(viewKind)) {
            throw new IllegalArgumentException("Unsupported salary structure audit view.");
        }
        if (tenantId == null || institutionId == null || viewerUserId == null) {
            throw new IllegalArgumentException("A valid salary-view audit context is required.");
        }
        // Structure views (component catalogue, templates) have no staff-line subject: staff_profile_id is
        // nullable and both kinds are allowed by app.payroll_salary_view_audit (sql/89, DB-C6-89-16).
        jdbc.update("""
                INSERT INTO app.payroll_salary_view_audit
                  (tenant_id,payroll_salary_view_audit_id,institution_id,staff_profile_id,viewer_user_id,view_kind)
                VALUES (?,?,?,?,?,?)
                """, tenantId, UUID.randomUUID(), institutionId, null, viewerUserId, viewKind);
    }

    public void recordPayslipView(TenantPrincipal viewer, UUID fileId) {
        PayslipOwner payslip = jdbc.query("""
                SELECT p.institution_id,p.staff_profile_id
                  FROM app.payroll_payslip p
                 WHERE p.tenant_id=? AND p.file_object_id=?
                """, rs -> rs.next() ? new PayslipOwner(
                    rs.getObject("institution_id", UUID.class),
                    rs.getObject("staff_profile_id", UUID.class)) : null,
                viewer.tenantId(), fileId);
        if (payslip == null) throw new ResourceNotFoundException("Payslip not found.");
        record(viewer.tenantId(), payslip.institutionId(), payslip.staffProfileId(),
                viewer.userAccountId(), "PAYSLIP");
    }

    private record PayslipOwner(UUID institutionId, UUID staffProfileId) {}
}
