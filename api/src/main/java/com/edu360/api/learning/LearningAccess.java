package com.edu360.api.learning;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;

/**
 * Permission and scope helpers shared by the learning features (study material, syllabus, subject groups,
 * homework status). A department role (HOD, Department Coordinator) is checked at the department of the subject;
 * every other role at the institution, exactly as {@link PermissionEvaluatorService#targetScope} decides.
 */
@Component
public class LearningAccess {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;

    public LearningAccess(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    /** One class or semester subject of one academic year. departmentId is null for a school subject. */
    public record Offering(UUID courseOfferingId, UUID institutionId, UUID subjectId, UUID academicSessionId,
                           UUID classId, UUID semesterId, UUID departmentId, String sessionStatus) {}

    public static TenantPrincipal principal(Authentication auth, UUID tenantId) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) {
            throw new UnauthorizedException("Tenant authentication is required.");
        }
        if (!tenantId.equals(p.tenantId())) throw new ResourceNotFoundException("Record not found.");
        return p;
    }

    public void requireStaff(TenantPrincipal actor) {
        if (actor.userType() == UserType.STUDENT || actor.userType() == UserType.GUARDIAN) {
            throw new UnauthorizedException("This page is for staff. Open your own portal instead.");
        }
    }

    public Offering offering(UUID tenant, UUID institution, UUID offering) {
        List<Offering> rows = jdbc.query("""
                SELECT co.course_offering_id, co.institution_id, co.subject_id, co.academic_session_id, co.class_id,
                       co.semester_id, pr.department_id, ses.status
                  FROM app.course_offering co
                  JOIN app.academic_session ses ON ses.tenant_id=co.tenant_id AND ses.academic_session_id=co.academic_session_id
                  LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.semester_id=co.semester_id
                  LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
                  LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
                 WHERE co.tenant_id=? AND co.institution_id=? AND co.course_offering_id=?
                """, (rs, n) -> new Offering(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getObject(6, UUID.class),
                rs.getObject(7, UUID.class), rs.getString(8)), tenant, institution, offering);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Subject not found in this institution.");
        return rows.get(0);
    }

    /** Departments whose programs teach this subject. Empty for a school subject. */
    public List<UUID> departmentsOfSubject(UUID tenant, UUID institution, UUID subject) {
        return jdbc.query("""
                SELECT DISTINCT pr.department_id
                  FROM app.course_offering co
                  JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.semester_id=co.semester_id
                  JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
                  JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
                 WHERE co.tenant_id=? AND co.institution_id=? AND co.subject_id=? AND pr.department_id IS NOT NULL
                """, (rs, n) -> rs.getObject(1, UUID.class), tenant, institution, subject);
    }

    /** Refuses unless the caller may do this action on a record of this institution and (for a department role) department. */
    public void authorize(UUID tenant, TenantPrincipal actor, String action, UUID institution, UUID department) {
        RbacPrincipal caller = new RbacPrincipal(tenant, actor.userAccountId());
        permissions.authorize(caller, action, permissions.targetScope(caller, institution, department), RbacTarget.NONE);
    }

    /** As {@link #authorize}, for a subject that several departments may teach: one of them is enough. */
    public void authorizeAnyDepartment(UUID tenant, TenantPrincipal actor, String action, UUID institution, List<UUID> departments) {
        RbacPrincipal caller = new RbacPrincipal(tenant, actor.userAccountId());
        for (UUID department : departments) {
            if (permissions.can(caller, action, permissions.targetScope(caller, institution, department), RbacTarget.NONE).allowed()) return;
        }
        authorize(tenant, actor, action, institution, departments.isEmpty() ? null : departments.get(0));
    }

    /**
     * Permission to open a list page of one institution. Returns the department the list must be limited to for a
     * department role, or null when the whole institution may be listed.
     */
    public UUID authorizeList(UUID tenant, TenantPrincipal actor, UUID institution, String... actions) {
        requireStaff(actor);
        RbacPrincipal caller = new RbacPrincipal(tenant, actor.userAccountId());
        RbacScope own = permissions.ownScope(caller);
        boolean department = own.scopeType() == ScopeType.DEPARTMENT && institution.equals(own.institutionId());
        RbacScope scope = department ? own : permissions.targetScope(caller, institution, null);
        for (String action : actions) {
            if (permissions.can(caller, action, scope, RbacTarget.NONE).allowed()) return department ? own.departmentId() : null;
        }
        permissions.authorize(caller, actions[0], scope, RbacTarget.NONE);
        return department ? own.departmentId() : null;
    }

    /** True when the caller holds the action at their own scope in this institution. For showing or hiding buttons only. */
    public boolean holds(UUID tenant, TenantPrincipal actor, String action, UUID institution) {
        RbacPrincipal caller = new RbacPrincipal(tenant, actor.userAccountId());
        RbacScope own = permissions.ownScope(caller);
        RbacScope scope = own.scopeType() == ScopeType.DEPARTMENT && institution.equals(own.institutionId())
                ? own : permissions.targetScope(caller, institution, null);
        return permissions.can(caller, action, scope, RbacTarget.NONE).allowed();
    }

    /**
     * The file behind a new record: the caller's own upload for this purpose and institution, usable, and not already
     * on another record. A file still waiting for the virus scan is accepted; nobody else can open it until it is clean.
     */
    public void requireOwnUpload(UUID tenant, TenantPrincipal actor, UUID institution, UUID fileId, String purpose) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT f.scan_status, f.status,
                       (EXISTS (SELECT 1 FROM app.study_material m WHERE m.tenant_id=f.tenant_id AND m.file_id=f.file_id)
                        OR EXISTS (SELECT 1 FROM app.syllabus s WHERE s.tenant_id=f.tenant_id AND s.file_id=f.file_id)) AS used
                  FROM app.file_object f
                 WHERE f.tenant_id=? AND f.file_id=? AND f.institution_id=? AND f.purpose=? AND f.uploaded_by=?
                """, tenant, fileId, institution, purpose, actor.userAccountId());
        if (rows.isEmpty()) throw new BusinessRuleViolationException("REFERENCE_NOT_FOUND", "The uploaded file was not found. Choose the file again.", "fileId");
        Map<String, Object> file = rows.get(0);
        if (!"ACTIVE".equals(file.get("status")) || !List.of("CLEAN", "PENDING").contains(String.valueOf(file.get("scan_status")))) {
            throw new BusinessRuleViolationException("FILE_NOT_AVAILABLE", "This file did not pass the security check. Choose another file.", "fileId");
        }
        if (Boolean.TRUE.equals(file.get("used"))) {
            throw new BusinessRuleViolationException("FILE_ALREADY_USED", "This file is already used by another record. Choose the file again.", "fileId");
        }
    }

    public static int requireVersion(String ifMatch) {
        String value = ifMatch == null ? "" : ifMatch.trim().replaceFirst("^W/", "").replace("\"", "").trim();
        try {
            int version = Integer.parseInt(value);
            if (version >= 1) return version;
        } catch (NumberFormatException ignored) {
            // answered below
        }
        throw new BusinessRuleViolationException("IF_MATCH_REQUIRED", "This record may have changed since you opened it. Reload the page and try again.");
    }

    public static BusinessRuleViolationException versionConflict() {
        return new BusinessRuleViolationException("VERSION_CONFLICT", "Someone else changed this record. Reload the page and try again.");
    }

    public static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
