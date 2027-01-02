package com.edu360.api.guardian;

import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.student.TeacherSectionAccess;
import com.edu360.api.tenant.TenantContext;

/**
 * Who may SEE a student's guardians (TPA-29): whoever may link them (GUARDIAN_LINK), the Principal of the institution,
 * and the class teacher of the student's own section. Adding and changing guardians still needs GUARDIAN_LINK.
 * D2 has no "view guardians" action, so the two view-only roles are checked here.
 */
@Component
public class GuardianViewAccess {
    private static final Set<String> PRINCIPALS = Set.of("SCHOOL_PRINCIPAL", "PRINCIPAL_COLLEGE");
    private final PermissionEvaluatorService permissions;
    private final TeacherSectionAccess teachers;

    public GuardianViewAccess(PermissionEvaluatorService permissions, TeacherSectionAccess teachers) {
        this.permissions = permissions;
        this.teachers = teachers;
    }

    /** Refuses (403) unless the caller may see this student's guardians. */
    public void authorize(UUID tenantId, UUID userId, RbacScope scope, UUID studentProfileId) {
        RbacPrincipal principal = new RbacPrincipal(tenantId, userId);
        String role = TenantContext.currentActiveRoleCode();
        // GUARDIAN_CHANGE_APPROVE ties the Principal to this institution: the evaluator checks the assignment's scope.
        if (role != null && PRINCIPALS.contains(role)
                && permissions.can(principal, "GUARDIAN_CHANGE_APPROVE", scope, RbacTarget.NONE).allowed()) return;
        if ("CLASS_TEACHER".equals(role)
                && teachers.studentLevel(tenantId, userId, studentProfileId) == TeacherSectionAccess.Level.FULL) return;
        permissions.authorize(principal, "GUARDIAN_LINK", scope, RbacTarget.NONE);
    }
}
