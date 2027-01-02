package com.edu360.api.identity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.dto.CreateUserResponse;

/**
 * WHAT: creates a student sign-in account for a student who already exists but has none yet
 * (BLK-01). A student is created with a login only when the class's "view-only student login"
 * switch (STUDENT_LOGIN_SWITCH) is on at creation time; turning it on later did nothing for
 * students who were already on the roll, so there was no way to give them a sign-in.
 *
 * HOW: the account minting itself is UserAccountService.createStudentAccount (Keycloak user,
 * identity link, student role, one-time password) - exactly what student creation uses. This
 * service only decides whether a login is allowed yet, links it onto the existing profile, and
 * offers a per-class bulk run for after the switch is turned on.
 *
 * WHY same rule as creation: "login exists" and "the class allows login" must agree, because the
 * student portal refuses access when a school class has the switch off. So a school student may
 * get a login only when the switch is on; a college student always may (colleges have no switch).
 */
@Service
public class StudentSignInAccountService {

    private final StudentProfileRepository students;
    private final UserAccountService accounts;
    private final PermissionEvaluatorService permissions;
    private final NamedParameterJdbcTemplate jdbc;

    public StudentSignInAccountService(StudentProfileRepository students, UserAccountService accounts,
            PermissionEvaluatorService permissions, NamedParameterJdbcTemplate jdbc) {
        this.students = students;
        this.accounts = accounts;
        this.permissions = permissions;
        this.jdbc = jdbc;
    }

    /** Whether a sign-in account can be made for this student right now, and if not, why. */
    public record Eligibility(boolean hasAccount, boolean eligible, String reason) {}

    /** One sign-in account that was just made. The password is shown once. */
    public record NewStudentLogin(String name, String role, String signInName, String temporaryPassword) {}

    /** A whole-class bulk run: the logins made, and how many students already had one. */
    public record ClassResult(List<NewStudentLogin> created, int alreadyHad) {}

    @Transactional(readOnly = true)
    public Eligibility eligibility(TenantPrincipal actor, UUID studentProfileId) {
        StudentProfile profile = load(actor.tenantId(), studentProfileId);
        return eligibilityFor(actor.tenantId(), profile);
    }

    @Transactional
    public NewStudentLogin createForStudent(TenantPrincipal actor, UUID studentProfileId) {
        UUID tenantId = actor.tenantId();
        StudentProfile profile = load(tenantId, studentProfileId);
        Eligibility eligibility = eligibilityFor(tenantId, profile);
        if (eligibility.hasAccount()) {
            throw new DuplicateResourceException("This student already has a sign-in account.");
        }
        if (!eligibility.eligible()) {
            throw new BusinessRuleViolationException("STUDENT_SIGNIN_NOT_ALLOWED", eligibility.reason());
        }
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        permissions.authorize(principal, "USER_CREATE",
                RbacScope.institution(profile.getInstitutionId()), RbacTarget.NONE);
        return mint(principal, actor.userAccountId(), profile);
    }

    @Transactional
    public ClassResult createForClass(TenantPrincipal actor, UUID classId) {
        UUID tenantId = actor.tenantId();
        Map<String, Object> cls;
        try {
            cls = jdbc.queryForMap("""
                    SELECT sc.institution_id, sc.student_login_enabled, ins.institution_type
                      FROM app.school_class sc
                      JOIN app.institution ins ON ins.tenant_id = sc.tenant_id AND ins.institution_id = sc.institution_id
                     WHERE sc.tenant_id = :t AND sc.class_id = :c
                    """, Map.of("t", tenantId, "c", classId));
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("Class " + classId + " was not found.");
        }
        UUID institutionId = (UUID) cls.get("institution_id");
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        permissions.authorize(principal, "USER_CREATE", RbacScope.institution(institutionId), RbacTarget.NONE);
        if (!Boolean.TRUE.equals(cls.get("student_login_enabled"))) {
            throw new BusinessRuleViolationException("STUDENT_SIGNIN_NOT_ALLOWED",
                    "Student sign-in is turned off for this class. Turn it on first, then create the sign-ins.");
        }

        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT s.student_profile_id, s.student_code, s.full_name, s.institution_id, s.user_account_id
                  FROM app.student_enrollment e
                  JOIN app.section sec ON sec.tenant_id = e.tenant_id AND sec.section_id = e.section_id
                  JOIN app.student_profile s ON s.tenant_id = e.tenant_id AND s.student_profile_id = e.student_profile_id
                 WHERE e.tenant_id = :t AND sec.class_id = :c
                   AND e.outcome = 'IN_PROGRESS' AND e.ended_on IS NULL AND sec.status = 'ACTIVE'
                   AND s.status = 'ACTIVE'
                 ORDER BY s.student_code
                """, Map.of("t", tenantId, "c", classId));

        List<NewStudentLogin> created = new ArrayList<>();
        int alreadyHad = 0;
        for (Map<String, Object> row : rows) {
            if (row.get("user_account_id") != null) {
                alreadyHad++;
                continue;
            }
            StudentProfile profile = load(tenantId, (UUID) row.get("student_profile_id"));
            if (profile.getUserAccountId() != null) {
                alreadyHad++;
                continue;
            }
            created.add(mint(principal, actor.userAccountId(), profile));
        }
        return new ClassResult(created, alreadyHad);
    }

    /** Mints the login, links it onto the existing profile, and returns the one-time password. */
    private NewStudentLogin mint(RbacPrincipal principal, UUID actorUserId, StudentProfile profile) {
        CreateUserResponse account = accounts.createStudentAccount(principal, profile.getFullName(),
                profile.getStudentCode(), profile.getInstitutionId());
        profile.setUserAccountId(account.userAccountId());
        profile.setUpdatedBy(actorUserId);
        students.save(profile);
        return new NewStudentLogin(profile.getFullName(), "STUDENT", profile.getStudentCode(),
                account.temporaryPassword());
    }

    private StudentProfile load(UUID tenantId, UUID studentProfileId) {
        return students.findByTenantIdAndStudentProfileId(tenantId, studentProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found."));
    }

    private Eligibility eligibilityFor(UUID tenantId, StudentProfile profile) {
        boolean hasAccount = profile.getUserAccountId() != null;
        if (hasAccount) {
            return new Eligibility(true, false, "This student already has a sign-in account.");
        }
        if (!"ACTIVE".equals(profile.getStatus())) {
            return new Eligibility(false, false, "Only an active student can get a sign-in account.");
        }
        Map<String, Object> context;
        try {
            context = jdbc.queryForMap("""
                    SELECT ins.institution_type AS institution_type,
                           en.class_id AS class_id,
                           sc.student_login_enabled AS student_login_enabled
                      FROM app.institution ins
                      LEFT JOIN LATERAL (
                          SELECT sec.class_id
                            FROM app.student_enrollment e
                            JOIN app.section sec ON sec.tenant_id = e.tenant_id AND sec.section_id = e.section_id
                           WHERE e.tenant_id = :t AND e.student_profile_id = :sp
                             AND e.outcome = 'IN_PROGRESS' AND e.ended_on IS NULL AND sec.status = 'ACTIVE'
                           ORDER BY e.started_on DESC LIMIT 1
                      ) en ON true
                      LEFT JOIN app.school_class sc ON sc.tenant_id = ins.tenant_id AND sc.class_id = en.class_id
                     WHERE ins.tenant_id = :t AND ins.institution_id = :inst
                    """, Map.of("t", tenantId, "sp", profile.getStudentProfileId(), "inst", profile.getInstitutionId()));
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("Institution not found for this student.");
        }
        String type = (String) context.get("institution_type");
        if ("COLLEGE".equalsIgnoreCase(type)) {
            return new Eligibility(false, true, null);
        }
        if ("SCHOOL".equalsIgnoreCase(type)) {
            if (context.get("class_id") == null) {
                return new Eligibility(false, false,
                        "This student is not in a class yet. Add them to a class, then create the sign-in.");
            }
            if (!Boolean.TRUE.equals(context.get("student_login_enabled"))) {
                return new Eligibility(false, false,
                        "Student sign-in is turned off for this class. Turn it on first in Setup, Student login.");
            }
            return new Eligibility(false, true, null);
        }
        return new Eligibility(false, false, "This kind of institution cannot have student sign-ins.");
    }
}
