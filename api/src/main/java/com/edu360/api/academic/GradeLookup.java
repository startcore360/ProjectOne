package com.edu360.api.academic;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * WHAT: the grade label for a percentage, from the grading scheme in force today for an institution.
 * HOW: the institution's own ACTIVE scheme wins; otherwise the tenant-wide ACTIVE scheme (institution_id
 * NULL), which is what a School Admin creates on Academic governance > Grading schemes. Within a scheme
 * the band with the highest lower_percent at or below the percentage is used.
 * WHY: QA RT-22 / FN-10 - the old lookup only matched an institution-owned scheme, so every grade stayed
 * "-" for tenant-wide schemes, and exam results never got a grade at all.
 */
public class GradeLookup {

    private final JdbcTemplate jdbc;

    public GradeLookup(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Grade label, or null when there is no percentage or no active scheme with bands. */
    public String gradeFor(UUID tenantId, UUID institutionId, BigDecimal percentage) {
        if (percentage == null || tenantId == null) return null;
        List<String> grades = jdbc.queryForList("""
                SELECT gb.grade_label FROM app.grading_scheme_version gsv
                  JOIN app.grade_band gb ON gb.tenant_id=gsv.tenant_id AND gb.grading_scheme_version_id=gsv.grading_scheme_version_id
                 WHERE gsv.tenant_id=? AND (gsv.institution_id=? OR gsv.institution_id IS NULL) AND gsv.status='ACTIVE'
                   AND (gsv.effective_from IS NULL OR gsv.effective_from<=current_date)
                   AND gb.lower_percent<=?
                 ORDER BY (gsv.institution_id IS NULL), gsv.effective_from DESC NULLS LAST, gsv.version_no DESC,
                          gb.lower_percent DESC
                 LIMIT 1
                """, String.class, tenantId, institutionId, percentage);
        return grades.isEmpty() ? null : grades.get(0);
    }

    /** UX-43: the grade points of the same band, or null (same scheme and band choice as gradeFor). */
    public BigDecimal pointsFor(UUID tenantId, UUID institutionId, BigDecimal percentage) {
        if (percentage == null || tenantId == null) return null;
        List<BigDecimal> points = jdbc.queryForList("""
                SELECT gb.grade_points FROM app.grading_scheme_version gsv
                  JOIN app.grade_band gb ON gb.tenant_id=gsv.tenant_id AND gb.grading_scheme_version_id=gsv.grading_scheme_version_id
                 WHERE gsv.tenant_id=? AND (gsv.institution_id=? OR gsv.institution_id IS NULL) AND gsv.status='ACTIVE'
                   AND (gsv.effective_from IS NULL OR gsv.effective_from<=current_date)
                   AND gb.lower_percent<=?
                 ORDER BY (gsv.institution_id IS NULL), gsv.effective_from DESC NULLS LAST, gsv.version_no DESC,
                          gb.lower_percent DESC
                 LIMIT 1
                """, BigDecimal.class, tenantId, institutionId, percentage);
        return points.isEmpty() ? null : points.get(0);
    }
}
