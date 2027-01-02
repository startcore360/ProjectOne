package com.edu360.api.campusops;

import com.edu360.api.identity.UserType;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * WHAT: the one rule for "may this person see this notice board item" ({@code app.notice_bulletin}), as an SQL
 * fragment plus its parameters. Both the institution notice board ({@link CampusOperationsService#listNotices}) and
 * the self-service notice list ({@code SelfServiceService#getNotices}) add it to their WHERE clause.
 *
 * HOW: the fragment starts with {@code AND (...)} and expects the notice table to be aliased {@code n}. It reads
 * {@code n.audience_kind} and {@code n.audience_id}:
 * <ul>
 *   <li>Parent (GUARDIAN): INSTITUTION and PARENTS notices, plus CLASS / SECTION / SEMESTER / PROGRAM / DEPARTMENT
 *       notices of a group that one of their children is in. Only an ACTIVE link to the child counts, and only the
 *       child's IN_PROGRESS enrolment in the notice's own institution.</li>
 *   <li>Everyone else: INSTITUTION notices; STAFF notices only when the user type is STAFF; CLASS / SECTION /
 *       SEMESTER / PROGRAM / DEPARTMENT notices of the group their own IN_PROGRESS enrolment is in (students); and
 *       DEPARTMENT notices of a department where they hold an ACTIVE staff assignment (staff).</li>
 * </ul>
 *
 * WHY one shared class: FN-48 (P1 privacy) was a "Staff only" notice reaching students and parents because the
 * self-service list had its own query and only checked the target roles. Keeping one copy of the rule stops the
 * two lists from drifting apart again. The rule itself is unchanged from what the notice board already used.
 */
public final class NoticeAudienceFilter {

    /** An SQL fragment for the WHERE clause and the values for its {@code ?} marks, in order. */
    public record Clause(String sql, List<Object> params) {
        public Clause {
            Objects.requireNonNull(sql, "sql");
            params = List.copyOf(params);
        }
    }

    /** One parameter: the parent's user account id. */
    static final String GUARDIAN_SQL = """
            AND (
              n.audience_kind IN ('INSTITUTION','PARENTS')
              OR (n.audience_kind IN ('CLASS','SECTION','SEMESTER','PROGRAM','DEPARTMENT') AND EXISTS(
                SELECT 1 FROM app.student_guardian_link gl
                JOIN app.guardian_profile gp ON gp.tenant_id=gl.tenant_id AND gp.guardian_profile_id=gl.guardian_profile_id
                JOIN app.student_profile sp ON sp.tenant_id=gl.tenant_id AND sp.student_profile_id=gl.student_profile_id
                JOIN app.student_enrollment se ON se.tenant_id=sp.tenant_id AND se.student_profile_id=sp.student_profile_id
                  AND se.institution_id=sp.institution_id AND se.outcome='IN_PROGRESS'
                JOIN app.section sec ON sec.tenant_id=se.tenant_id AND sec.institution_id=se.institution_id AND sec.section_id=se.section_id
                LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.institution_id=sec.institution_id AND sem.semester_id=sec.semester_id
                LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
                LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
                WHERE gl.tenant_id=n.tenant_id AND gp.user_account_id=?
                  AND gl.status='ACTIVE' AND sp.institution_id=n.institution_id
                  AND ((n.audience_kind='CLASS' AND sec.class_id=n.audience_id)
                    OR (n.audience_kind='SECTION' AND sec.section_id=n.audience_id)
                    OR (n.audience_kind='SEMESTER' AND sem.semester_id=n.audience_id)
                    OR (n.audience_kind='PROGRAM' AND pr.program_id=n.audience_id)
                    OR (n.audience_kind='DEPARTMENT' AND pr.department_id=n.audience_id))
              ))
            )
            """;

    /** Three parameters: the user-type flag ("STAFF" or another type name), then the user account id twice. */
    static final String MEMBER_SQL = """
            AND (
              n.audience_kind='INSTITUTION'
              OR (n.audience_kind='STAFF' AND ?='STAFF')
              OR EXISTS(
                SELECT 1 FROM app.student_profile sp
                JOIN app.student_enrollment se ON se.tenant_id=sp.tenant_id AND se.student_profile_id=sp.student_profile_id
                  AND se.institution_id=sp.institution_id AND se.outcome='IN_PROGRESS'
                JOIN app.section sec ON sec.tenant_id=se.tenant_id AND sec.institution_id=se.institution_id AND sec.section_id=se.section_id
                LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.institution_id=sec.institution_id AND sem.semester_id=sec.semester_id
                LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
                LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
                WHERE sp.tenant_id=n.tenant_id AND sp.user_account_id=? AND sp.institution_id=n.institution_id
                  AND ((n.audience_kind='CLASS' AND sec.class_id=n.audience_id)
                    OR (n.audience_kind='SECTION' AND sec.section_id=n.audience_id)
                    OR (n.audience_kind='SEMESTER' AND sem.semester_id=n.audience_id)
                    OR (n.audience_kind='PROGRAM' AND pr.program_id=n.audience_id)
                    OR (n.audience_kind='DEPARTMENT' AND pr.department_id=n.audience_id))
              )
              OR EXISTS(
                SELECT 1 FROM app.staff_profile st
                JOIN app.staff_assignment sa ON sa.tenant_id=st.tenant_id AND sa.staff_profile_id=st.staff_profile_id
                WHERE st.tenant_id=n.tenant_id AND st.user_account_id=? AND sa.institution_id=n.institution_id
                  AND sa.status='ACTIVE' AND n.audience_kind='DEPARTMENT' AND sa.department_id=n.audience_id
              )
            )
            """;

    /** Name of the class, section or other group notice {@code n} was written for; null for the whole institution. */
    public static final String AUDIENCE_LABEL = """
                   CASE n.audience_kind
                     WHEN 'CLASS' THEN (SELECT c.class_name FROM app.school_class c WHERE c.tenant_id=n.tenant_id AND c.class_id=n.audience_id)
                     WHEN 'SECTION' THEN (SELECT COALESCE(c.class_name||' ','')||s.section_name FROM app.section s
                        LEFT JOIN app.school_class c ON c.tenant_id=s.tenant_id AND c.class_id=s.class_id
                        WHERE s.tenant_id=n.tenant_id AND s.section_id=n.audience_id)
                     WHEN 'DEPARTMENT' THEN (SELECT d.department_name FROM app.department d WHERE d.tenant_id=n.tenant_id AND d.department_id=n.audience_id)
                     WHEN 'PROGRAM' THEN (SELECT pr.program_name FROM app.program pr WHERE pr.tenant_id=n.tenant_id AND pr.program_id=n.audience_id)
                     WHEN 'SEMESTER' THEN (SELECT sm.label FROM app.semester sm WHERE sm.tenant_id=n.tenant_id AND sm.semester_id=n.audience_id)
                   END
            """;

    private NoticeAudienceFilter() {
    }

    /**
     * The audience rule for one viewer. The user type must come from the authenticated principal, never from the
     * request. A missing user type is treated as "not staff and not a parent", so it can only widen nothing.
     */
    public static Clause forViewer(UserType userType, UUID userAccountId) {
        Objects.requireNonNull(userAccountId, "userAccountId");
        if (userType == UserType.GUARDIAN) {
            return new Clause(GUARDIAN_SQL, List.of(userAccountId));
        }
        String typeFlag = userType == null ? "" : userType.name();
        return new Clause(MEMBER_SQL, List.of(typeFlag, userAccountId, userAccountId));
    }
}
