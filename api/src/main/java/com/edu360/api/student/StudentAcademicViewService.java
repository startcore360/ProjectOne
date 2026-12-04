package com.edu360.api.student;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * WHAT: read-only attendance and published results of one student, for staff viewing the student record.
 * HOW: the caller needs ATTENDANCE_VIEW or RESULT_VIEW in the student's institution; teacher roles must
 * also have full access to that student (class teacher of the section, per TeacherSectionAccess).
 * WHY: the only earlier reads were the student's and guardian's own portal feeds. Results show published
 * results only, and attendance only registers the teacher has submitted, so no draft leaks to this screen.
 */
@Service
@RequiredArgsConstructor
public class StudentAcademicViewService {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final TeacherSectionAccess teacherAccess;

    @Transactional(readOnly = true)
    public Map<String, Object> attendance(UUID tenantId, TenantPrincipal actor, UUID studentId) {
        UUID institutionId = authorize(tenantId, actor, studentId, "ATTENDANCE_VIEW");
        String from = """
                  FROM app.attendance_entry a
                  JOIN app.attendance_session s ON s.tenant_id=a.tenant_id AND s.attendance_session_id=a.attendance_session_id
                  JOIN app.student_enrollment e ON e.tenant_id=a.tenant_id AND e.enrollment_id=a.enrollment_id
                 WHERE a.tenant_id=? AND a.institution_id=? AND e.student_profile_id=?
                   AND s.submitted_at IS NOT NULL AND a.status<>'NOT_HELD'
                """;
        Map<String, Object> summary = jdbc.queryForMap("""
                SELECT count(*) AS held,
                       count(*) FILTER (WHERE a.status='PRESENT') AS present,
                       count(*) FILTER (WHERE a.status='ABSENT') AS absent,
                       count(*) FILTER (WHERE a.status='ON_APPROVED_LEAVE') AS on_leave
                """ + from, tenantId, institutionId, studentId);
        List<Map<String, Object>> entries = jdbc.queryForList(
                "SELECT to_char(s.attendance_date,'YYYY-MM-DD') AS attendance_date, s.session_kind, a.status " + from
                        + " ORDER BY s.attendance_date DESC, s.session_kind LIMIT 60",
                tenantId, institutionId, studentId);
        List<Map<String, Object>> months = jdbc.queryForList(
                "SELECT to_char(s.attendance_date,'YYYY-MM') AS month, count(*) AS held, "
                        + "count(*) FILTER (WHERE a.status='PRESENT') AS present " + from
                        + " AND s.attendance_date >= date_trunc('month', current_date) - interval '11 months'"
                        + " GROUP BY 1 ORDER BY 1",
                tenantId, institutionId, studentId);
        return Map.of("summary", summary, "entries", entries, "months", months);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> results(UUID tenantId, TenantPrincipal actor, UUID studentId) {
        UUID institutionId = authorize(tenantId, actor, studentId, "RESULT_VIEW");
        List<Map<String, Object>> results = jdbc.queryForList("""
                SELECT r.exam_id, ex.exam_name, r.total_marks, r.max_total_marks, r.percentage, r.overall_outcome
                  FROM app.result r
                  JOIN app.exam ex ON ex.tenant_id=r.tenant_id AND ex.exam_id=r.exam_id
                  JOIN app.result_publication rp ON rp.tenant_id=r.tenant_id AND rp.exam_id=r.exam_id
                   AND rp.institution_id=r.institution_id
                  JOIN app.student_enrollment e ON e.tenant_id=r.tenant_id AND e.enrollment_id=r.enrollment_id
                 WHERE r.tenant_id=? AND r.institution_id=? AND e.student_profile_id=?
                   AND (rp.section_id IS NULL OR rp.section_id=e.section_id)
                   AND r.status='PUBLISHED' AND rp.status='PUBLISHED'
                 ORDER BY rp.published_at DESC
                """, tenantId, institutionId, studentId);
        List<Map<String, Object>> reportCards = jdbc.queryForList("""
                SELECT rc.report_card_id, s.session_label, rc.grade_letter
                  FROM app.report_card rc
                  JOIN app.academic_session s ON s.tenant_id=rc.tenant_id AND s.academic_session_id=rc.academic_session_id
                 WHERE rc.tenant_id=? AND rc.institution_id=? AND rc.student_profile_id=? AND rc.status='PUBLISHED'
                 ORDER BY rc.published_at DESC
                """, tenantId, institutionId, studentId);
        return Map.of("results", results, "reportCards", reportCards);
    }

    private UUID authorize(UUID tenantId, TenantPrincipal actor, UUID studentId, String action) {
        UUID institutionId = jdbc.query("SELECT institution_id FROM app.student_profile WHERE tenant_id=? AND student_profile_id=?",
                rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, studentId);
        if (institutionId == null) throw new ResourceNotFoundException("Student not found.");
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), action,
                RbacScope.institution(institutionId), RbacTarget.NONE);
        if (teacherAccess.isRestricted()
                && teacherAccess.requireStudent(tenantId, actor.userAccountId(), studentId) != TeacherSectionAccess.Level.FULL) {
            throw new UnauthorizedException("Only the class teacher of this student's section can see this.");
        }
        return institutionId;
    }
}
