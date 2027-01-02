package com.edu360.api.academic;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * CT-21 (26 Dec 2026): a teacher works with the marks of only the sections (or subject groups) they teach a subject to.
 * Being allocated to Grade 2-B Mathematics does not open the Grade 2-A marks of the same paper.
 */
final class TaughtSections {
    /** True for enrolment {@code e} when the user teaches the offering to it. Parameters: course offering id, user account id. */
    static final String TEACHES_ENROLMENT = """
                     EXISTS (SELECT 1 FROM app.subject_allocation al
                       JOIN app.staff_assignment st ON st.tenant_id = al.tenant_id AND st.staff_assignment_id = al.staff_assignment_id
                       JOIN app.staff_profile tp ON tp.tenant_id = st.tenant_id AND tp.staff_profile_id = st.staff_profile_id
                      WHERE al.tenant_id = e.tenant_id AND al.course_offering_id = ? AND al.status = 'ACTIVE'
                        AND tp.user_account_id = ?
                        AND (al.section_id = e.section_id OR EXISTS (SELECT 1 FROM app.subject_group_member gm
                              WHERE gm.tenant_id = al.tenant_id AND gm.subject_group_id = al.subject_group_id
                                AND gm.enrollment_id = e.enrollment_id)))
            """;

    private TaughtSections() {}

    /** The sections whose current students the user teaches this offering to. */
    static Set<UUID> of(JdbcTemplate jdbc, UUID tenantId, UUID userId, UUID courseOfferingId) {
        return new HashSet<>(jdbc.query("""
                SELECT DISTINCT e.section_id FROM app.student_enrollment e
                 WHERE e.tenant_id = ? AND e.section_id IS NOT NULL AND e.outcome = 'IN_PROGRESS' AND e.ended_on IS NULL
                   AND
                """ + TEACHES_ENROLMENT, (rs, i) -> rs.getObject(1, UUID.class), tenantId, courseOfferingId, userId));
    }
}
