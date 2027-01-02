package com.edu360.api.academic.service;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * WHAT: answers "is this person the substitute for this subject, register or class on this day?" (UD-55). Read only.
 * A cover counts while it is not ended (ended_at IS NULL) and only on its own dates.
 */
@Component
public class SubstituteCovers {
    private static final String MINE = """
              FROM app.substitute_assignment sub
              JOIN app.staff_assignment st ON st.tenant_id=sub.tenant_id AND st.staff_assignment_id=sub.substitute_staff_assignment_id AND st.status='ACTIVE'
              JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id AND sp.employment_status='ACTIVE'
              LEFT JOIN app.subject_allocation al ON al.tenant_id=sub.tenant_id AND al.subject_allocation_id=sub.subject_allocation_id
             WHERE sub.tenant_id=? AND sp.user_account_id=? AND sub.ended_at IS NULL
            """;
    private final JdbcTemplate jdbc;

    public SubstituteCovers(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** The cover that lets this person open this register on this day: by subject, or by class for a daily register. */
    UUID forRegister(UUID tenant, UUID user, UUID allocation, UUID section, LocalDate day) {
        return jdbc.query("SELECT sub.substitute_assignment_id" + MINE + """
               AND ?::date BETWEEN sub.start_date AND sub.end_date
               AND ((?::uuid IS NOT NULL AND sub.subject_allocation_id=?::uuid)
                 OR (?::uuid IS NULL AND sub.section_id=?::uuid))
             LIMIT 1
            """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenant, user, day, allocation, allocation, allocation, section);
    }

    /** May this person see the students of the class or group on this day? Also true for a register they opened as substitute. */
    boolean mayOpen(UUID tenant, UUID user, UUID section, UUID group, LocalDate day) {
        return Boolean.TRUE.equals(jdbc.query("SELECT EXISTS(SELECT 1" + MINE + """
               AND ?::date BETWEEN sub.start_date AND sub.end_date
               AND ((?::uuid IS NOT NULL AND (sub.section_id=?::uuid OR al.section_id=?::uuid)) OR al.subject_group_id=?::uuid))
             OR EXISTS(SELECT 1 FROM app.attendance_session s
                 WHERE s.tenant_id=? AND s.marked_by_user_id=? AND s.marked_as='SUBSTITUTE' AND s.attendance_date=?::date
                   AND (s.section_id=?::uuid OR s.subject_group_id=?::uuid))
            """, rs -> rs.next() && rs.getBoolean(1), tenant, user, day, section, section, section, group,
                tenant, user, day, section, group));
    }

    /** Subjects this person covers on this day. */
    Set<UUID> allocationsOn(UUID tenant, UUID user, LocalDate day) {
        return new HashSet<>(jdbc.query("SELECT sub.subject_allocation_id" + MINE
                + " AND ?::date BETWEEN sub.start_date AND sub.end_date AND sub.subject_allocation_id IS NOT NULL",
                (rs, i) -> rs.getObject(1, UUID.class), tenant, user, day));
    }

    /** Classes for the picker of the attendance page: covers that started and ended at most 30 days ago. */
    public Set<UUID> recentSections(UUID tenant, UUID user) {
        return new HashSet<>(jdbc.query("SELECT DISTINCT COALESCE(sub.section_id,al.section_id)" + MINE + """
               AND sub.start_date<=CURRENT_DATE AND sub.end_date>=CURRENT_DATE-30
               AND COALESCE(sub.section_id,al.section_id) IS NOT NULL
            """, (rs, i) -> rs.getObject(1, UUID.class), tenant, user));
    }
}
