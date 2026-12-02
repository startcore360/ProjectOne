package com.edu360.api.attendance.staffcheckin;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * WHAT: the few staff details a check-in reviewer needs next to a selfie - name, staff code,
 * designation and department - for many check-ins at once.
 *
 * HOW: one query for the whole page (no per-row lookups): user_account (display name fallback) ->
 * staff_profile (full name, staff code) -> the ACTIVE, current staff_assignment(s) -> department.
 * A staff member with assignments at several institutions gets the assignment at the check-in's
 * own institution. Only these four non-contact fields are read; never email, phone or ID numbers.
 *
 * WHY here and not on the inbox query: the visible rows are decided first (engine rules), and
 * only those rows are enriched, so a reviewer never causes details of other staff to be read.
 */
@Component
public class StaffCheckinStaffDirectory {

    /** One staff member as shown to a reviewer; any field may be null when the data is not there. */
    public record StaffSummary(String displayName, String staffCode, String designation, String departmentName) {
        static final StaffSummary EMPTY = new StaffSummary(null, null, null, null);
    }

    /** The staff member and the institution whose assignment should describe them. */
    public record Subject(UUID userId, UUID institutionId) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    public StaffCheckinStaffDirectory(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Summaries keyed by subject; a subject that matches nothing maps to an all-null summary. */
    public Map<Subject, StaffSummary> summaries(UUID tenantId, Collection<Subject> subjects) {
        Map<Subject, StaffSummary> result = new HashMap<>();
        if (subjects == null || subjects.isEmpty()) {
            return result;
        }
        Set<UUID> userIds = new HashSet<>();
        subjects.forEach(s -> userIds.add(s.userId()));
        List<Row> rows = jdbc.query("""
                SELECT ua.user_account_id, COALESCE(sp.full_name, ua.display_name) AS display_name, sp.staff_code,
                       sa.institution_id, sa.designation, d.department_name
                  FROM app.user_account ua
                  LEFT JOIN app.staff_profile sp
                    ON sp.tenant_id = ua.tenant_id AND sp.user_account_id = ua.user_account_id
                  LEFT JOIN app.staff_assignment sa
                    ON sa.tenant_id = sp.tenant_id AND sa.staff_profile_id = sp.staff_profile_id
                   AND sa.status = 'ACTIVE' AND (sa.effective_to IS NULL OR sa.effective_to >= CURRENT_DATE)
                  LEFT JOIN app.department d
                    ON d.tenant_id = sa.tenant_id AND d.department_id = sa.department_id
                 WHERE ua.tenant_id = :tenantId AND ua.user_account_id IN (:userIds)
                 ORDER BY ua.user_account_id, sa.effective_from DESC NULLS LAST
                """, Map.of("tenantId", tenantId, "userIds", userIds),
                (rs, i) -> new Row(rs.getObject("user_account_id", UUID.class), rs.getString("display_name"),
                        rs.getString("staff_code"), rs.getObject("institution_id", UUID.class),
                        rs.getString("designation"), rs.getString("department_name")));
        for (Subject subject : subjects) {
            StaffSummary atInstitution = null;
            StaffSummary anyRow = null;
            for (Row row : rows) {
                if (!subject.userId().equals(row.userId())) {
                    continue;
                }
                if (anyRow == null) {
                    // Name and code only: an assignment elsewhere must not describe this check-in.
                    anyRow = new StaffSummary(row.displayName(), row.staffCode(), null, null);
                }
                if (atInstitution == null && subject.institutionId() != null
                        && subject.institutionId().equals(row.institutionId())) {
                    atInstitution = new StaffSummary(row.displayName(), row.staffCode(), row.designation(),
                            row.departmentName());
                }
            }
            result.put(subject, atInstitution != null ? atInstitution : anyRow != null ? anyRow : StaffSummary.EMPTY);
        }
        return result;
    }

    private record Row(UUID userId, String displayName, String staffCode, UUID institutionId, String designation,
            String departmentName) {
    }
}
