package com.edu360.api.academic;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.selfservice.InAppNotifier;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * WHAT: the grade bands of a grading scheme version (app.grade_band, EX-16), plus the two follow-ups of a scheme
 * change: retiring the version it replaces and telling the Principal (D1 §1360, C5: "the Principal is notified of
 * every change").
 *
 * HOW: plain JDBC on the existing tables. Bands can only be written while the version is DRAFT; the database
 * (fn_grade_band_lock) refuses any later change, so a published result always keeps the bands it was graded with.
 *
 * WHY a separate component: GradingSchemeService is JPA-based and its unit tests build it by hand; keeping the band
 * SQL here (injected optionally) leaves those tests and the service's constructor unchanged.
 */
@Component
public class GradeBandStore {
    private static final Logger log = LoggerFactory.getLogger(GradeBandStore.class);
    public static final String SCHEME_CHANGED_TRIGGER = "GRADING_SCHEME_CHANGED";

    private JdbcTemplate jdbc;
    private InAppNotifier notifier;

    @Autowired(required = false)
    public void setDataSource(DataSource dataSource) { this.jdbc = new JdbcTemplate(dataSource); }

    @Autowired(required = false)
    public void setInAppNotifier(InAppNotifier notifier) { this.notifier = notifier; }

    public boolean available() { return jdbc != null; }

    /** Refuses a band list that cannot grade every mark from 0 to 100 in a sensible way. */
    public static void validate(List<CreateGradingSchemeRequest.Band> bands) {
        if (bands == null || bands.isEmpty()) {
            throw new BusinessRuleViolationException("GRADE_BANDS_REQUIRED",
                    "Add at least one grade band, starting with one at 0%.");
        }
        Set<String> labels = new HashSet<>();
        Set<BigDecimal> starts = new HashSet<>();
        for (CreateGradingSchemeRequest.Band band : bands) {
            String label = band.label() == null ? "" : band.label().trim();
            if (label.isEmpty() || label.length() > 5) {
                throw new BusinessRuleViolationException("GRADE_BAND_LABEL",
                        "Each grade needs a short name of 1 to 5 characters, such as A1 or B.");
            }
            if (!labels.add(label.toUpperCase(Locale.ROOT))) {
                throw new BusinessRuleViolationException("GRADE_BAND_DUPLICATE",
                        "The grade \"" + label + "\" is listed twice. Give each grade its own name.");
            }
            BigDecimal start = band.lowerPercent();
            if (start == null || start.signum() < 0 || start.compareTo(BigDecimal.valueOf(100)) > 0) {
                throw new BusinessRuleViolationException("GRADE_BAND_RANGE",
                        "Each grade must start at a percentage from 0 to 100.");
            }
            if (!starts.add(start.stripTrailingZeros())) {
                throw new BusinessRuleViolationException("GRADE_BAND_OVERLAP",
                        "Two grades start at " + start.stripTrailingZeros().toPlainString() + "%. Each grade needs a different starting percentage.");
            }
            if (band.gradePoints() == null || band.gradePoints().signum() < 0) {
                throw new BusinessRuleViolationException("GRADE_BAND_POINTS", "Grade points cannot be negative.");
            }
        }
        if (bands.stream().noneMatch(b -> b.lowerPercent().signum() == 0)) {
            throw new BusinessRuleViolationException("GRADE_BAND_NO_ZERO",
                    "The lowest grade must start at 0%, so every mark gets a grade.");
        }
        if (bands.stream().noneMatch(CreateGradingSchemeRequest.Band::pass)) {
            throw new BusinessRuleViolationException("GRADE_BAND_NO_PASS", "Mark at least one grade as a pass.");
        }
        // A pass grade can never sit below a fail grade.
        List<CreateGradingSchemeRequest.Band> ordered = new ArrayList<>(bands);
        ordered.sort(Comparator.comparing(CreateGradingSchemeRequest.Band::lowerPercent));
        boolean seenPass = false;
        for (CreateGradingSchemeRequest.Band band : ordered) {
            if (band.pass()) seenPass = true;
            else if (seenPass) {
                throw new BusinessRuleViolationException("GRADE_BAND_PASS_ORDER",
                        "The fail grade \"" + band.label().trim() + "\" is above a pass grade. Pass grades must be the higher ones.");
            }
        }
    }

    public void insert(UUID tenantId, UUID schemeVersionId, List<CreateGradingSchemeRequest.Band> bands, UUID actor) {
        Timestamp now = Timestamp.from(Instant.now());
        for (CreateGradingSchemeRequest.Band band : bands) {
            jdbc.update("""
                    INSERT INTO app.grade_band (tenant_id, grade_band_id, grading_scheme_version_id, lower_percent,
                        grade_label, grade_points, is_pass_grade, created_at, created_by, updated_at, updated_by, row_version)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,1)
                    """, tenantId, UUID.randomUUID(), schemeVersionId, band.lowerPercent(), band.label().trim(),
                    band.gradePoints(), band.pass(), now, actor, now, actor);
        }
    }

    /** Bands of a version, highest first. */
    public List<GradingSchemeResponse.BandView> bands(UUID tenantId, UUID schemeVersionId) {
        if (jdbc == null) return List.of();
        return jdbc.query("""
                SELECT grade_label, lower_percent, grade_points, is_pass_grade FROM app.grade_band
                 WHERE tenant_id=? AND grading_scheme_version_id=? ORDER BY lower_percent DESC
                """, (rs, i) -> new GradingSchemeResponse.BandView(rs.getString(1), rs.getBigDecimal(2),
                        rs.getBigDecimal(3), rs.getBoolean(4)), tenantId, schemeVersionId);
    }

    /** Next free version number for a scheme name in the same scope (unique per tenant, institution, name). */
    public int nextVersionNo(UUID tenantId, UUID institutionId, String schemeName) {
        if (jdbc == null) return 1;
        Integer max = jdbc.queryForObject("""
                SELECT max(version_no) FROM app.grading_scheme_version
                 WHERE tenant_id=? AND institution_id IS NOT DISTINCT FROM ?::uuid AND scheme_name=?
                """, Integer.class, tenantId, institutionId, schemeName);
        return max == null ? 1 : max + 1;
    }

    /** One active scheme per scope: the version being activated replaces the one that was active. */
    public int retireOtherActive(UUID tenantId, UUID institutionId, UUID keepId, UUID actor) {
        if (jdbc == null) return 0;
        return jdbc.update("""
                UPDATE app.grading_scheme_version SET status='RETIRED', updated_at=now(), updated_by=?, row_version=row_version+1
                 WHERE tenant_id=? AND institution_id IS NOT DISTINCT FROM ?::uuid AND status='ACTIVE'
                   AND grading_scheme_version_id<>?
                """, actor, tenantId, institutionId, keepId);
    }

    /** Tells every Principal in scope that the grading scheme changed (best effort, never blocks the change). */
    public void notifyPrincipals(UUID tenantId, UUID institutionId, UUID schemeVersionId, String schemeName,
            String whatHappened, UUID actor) {
        if (jdbc == null || notifier == null) return;
        try {
            List<UUID> principals = jdbc.query("""
                    SELECT DISTINCT ura.user_account_id
                      FROM app.user_role_assignment ura
                      JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
                     WHERE ura.tenant_id=? AND coalesce(rd.base_standard_role, rd.role_code) IN ('SCHOOL_PRINCIPAL','PRINCIPAL_COLLEGE')
                       AND ura.status='ACTIVE' AND rd.status='ACTIVE'
                       AND (ura.effective_to IS NULL OR ura.effective_to>now())
                       AND (?::uuid IS NULL OR ura.scope_type='TENANT' OR ura.institution_id=?::uuid)
                    """, (rs, i) -> rs.getObject(1, UUID.class), tenantId, institutionId, institutionId);
            for (UUID principal : principals) {
                if (principal.equals(actor)) continue;
                notifier.notify(tenantId, principal, institutionId, SCHEME_CHANGED_TRIGGER,
                        "Grading scheme " + whatHappened + ": " + schemeName,
                        "The grading scheme \"" + schemeName + "\" was " + whatHappened
                                + ("made active".equals(whatHappened)
                                        ? ". Results published from now on use its grade bands."
                                        : ". It is not used for results until it is made active."),
                        "GRADING_SCHEME_VERSION", schemeVersionId, actor, "NORMAL",
                        "grading-scheme-" + whatHappened + "-" + schemeVersionId + "-" + principal);
            }
        } catch (RuntimeException ex) {
            log.warn("Could not notify Principals of a grading scheme change [tenant={}, scheme={}]", tenantId, schemeVersionId, ex);
        }
    }
}
