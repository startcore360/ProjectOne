package com.edu360.api.academic;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.files.FileService;
import com.edu360.api.files.FileUploadResponse;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class AssignmentService {
    private final JdbcTemplate jdbc;
    private final FileService files;
    private final PermissionEvaluatorService permissions;
    private final ObjectMapper objectMapper;

    public AssignmentService(JdbcTemplate jdbc, FileService files, PermissionEvaluatorService permissions, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.files = files;
        this.permissions = permissions;
        this.objectMapper = objectMapper;
    }

    private com.edu360.api.student.TeacherSectionAccess teachers;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTeacherSectionAccess(com.edu360.api.student.TeacherSectionAccess teachers) { this.teachers = teachers; }

    /**
     * TPA-27: what the caller may set work for. A teacher gets ownOnly=true and only the sections and subjects they
     * teach now. Other roles get ownOnly=false and no items: they choose from the full school lists.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> choices(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        authorize(tenantId, actor, "ASSIGNMENT_CREATE", institutionId);
        if (teachers == null || !teachers.isRestricted()) return Map.of("ownOnly", false, "items", List.of());
        return Map.of("ownOnly", true, "items", jdbc.queryForList("""
                SELECT DISTINCT al.section_id AS "sectionId", al.course_offering_id AS "courseOfferingId",
                       concat_ws(' - ', COALESCE(sc.class_name, sem.label), sec.section_name) AS "sectionName",
                       sub.subject_name AS "subjectName"
                  FROM app.subject_allocation al
                  JOIN app.staff_assignment sa ON sa.tenant_id=al.tenant_id AND sa.staff_assignment_id=al.staff_assignment_id
                  JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                  JOIN app.section sec ON sec.tenant_id=al.tenant_id AND sec.section_id=al.section_id AND sec.status='ACTIVE'
                  JOIN app.academic_session ses ON ses.tenant_id=sec.tenant_id AND ses.academic_session_id=sec.academic_session_id
                  JOIN app.course_offering co ON co.tenant_id=al.tenant_id AND co.course_offering_id=al.course_offering_id
                  JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
                  LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.semester_id=sec.semester_id
                 WHERE al.tenant_id=? AND al.institution_id=? AND sp.user_account_id=?
                   AND al.status='ACTIVE' AND sa.status='ACTIVE' AND ses.status<>'CLOSED'
                 ORDER BY "sectionName", "subjectName"
                """, tenantId, institutionId, actor.userAccountId()));
    }

    private void requireTaughtSubject(UUID tenantId, TenantPrincipal actor, UUID sectionId, UUID courseOfferingId) {
        if (teachers == null || !teachers.isRestricted()) return;
        Boolean teaches = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM app.subject_allocation al
                  JOIN app.staff_assignment sa ON sa.tenant_id=al.tenant_id AND sa.staff_assignment_id=al.staff_assignment_id
                  JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                 WHERE al.tenant_id=? AND al.section_id=? AND al.course_offering_id=? AND sp.user_account_id=?
                   AND al.status='ACTIVE' AND sa.status='ACTIVE')
                """, Boolean.class, tenantId, sectionId, courseOfferingId, actor.userAccountId());
        if (!Boolean.TRUE.equals(teaches)) {
            throw new BusinessRuleViolationException("ASSIGNMENT_SUBJECT_NOT_TAUGHT",
                    "You can set work only for a subject you teach in this section. Ask your Admin to give you this subject.",
                    "courseOfferingId");
        }
    }

    @Transactional
    public Map<String, Object> create(UUID tenantId, TenantPrincipal actor, CreateAssignmentRequest request) {
        authorize(tenantId, actor, "ASSIGNMENT_CREATE", request.institutionId());
        requireTaughtSubject(tenantId, actor, request.sectionId(), request.courseOfferingId());
        requireFutureDue(request.dueAt());
        UUID id = UUID.randomUUID();
        String rubric = request.rubricJson() == null || request.rubricJson().isBlank()
                ? "[{\"criterion\":\"Overall\",\"weight\":100}]" : request.rubricJson();
        validateRubric(rubric);
        jdbc.update("""
                INSERT INTO app.assignment
                (tenant_id, assignment_id, institution_id, section_id, course_offering_id, teacher_user_id,
                 title, description, max_marks, due_at, allow_late_submission, late_penalty_percent_per_day,
                 rubric_json, status, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, 'DRAFT', ?, ?)
                """, tenantId, id, request.institutionId(), request.sectionId(), request.courseOfferingId(),
                actor.userAccountId(), request.title().trim(), request.description(), request.maxMarks(),
                java.time.OffsetDateTime.ofInstant(request.dueAt(), java.time.ZoneOffset.UTC), request.allowLateSubmission(),
                request.latePenaltyPercentPerDay() == null ? BigDecimal.ZERO : request.latePenaltyPercentPerDay(),
                rubric, actor.userAccountId(), actor.userAccountId());
        return get(tenantId, actor, id);
    }

    /** CT-05: students cannot hand in work whose time is already over, so it is refused when saved and when published. */
    private static void requireFutureDue(Instant dueAt) {
        if (dueAt != null && dueAt.isBefore(Instant.now().minusSeconds(60))) {
            throw new BusinessRuleViolationException("ASSIGNMENT_DUE_PASSED",
                    "The due date has already passed. Create the assignment with a later due date.", "dueAt");
        }
    }

    /** True for a teacher who neither wrote this work nor teaches (or is class teacher of) its section (CT-02). */
    private boolean outsideOwnClasses(UUID tenantId, TenantPrincipal actor, Object teacherUserId, Object sectionId) {
        return teachers != null && teachers.isRestricted() && !actor.userAccountId().equals(teacherUserId)
                && !teachers.listableSections(tenantId, actor.userAccountId()).contains(sectionId);
    }

    /** DRAFT to PUBLISHED, or PUBLISHED to CLOSED. Only the teacher who wrote it (QA-084). */
    @Transactional
    public Map<String, Object> changeStatus(UUID tenantId, TenantPrincipal actor, UUID assignmentId, String from, String to) {
        Map<String, Object> row;
        try {
            row = jdbc.queryForMap("SELECT institution_id, teacher_user_id, status, due_at FROM app.assignment WHERE tenant_id = ? AND assignment_id = ?",
                    tenantId, assignmentId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("Assignment not found.");
        }
        authorize(tenantId, actor, "ASSIGNMENT_CREATE", (UUID) row.get("institution_id"));
        if (!actor.userAccountId().equals(row.get("teacher_user_id"))) {
            throw new BusinessRuleViolationException("ASSIGNMENT_OWNER_REQUIRED", "Only the teacher who created this assignment can change it.");
        }
        String current = String.valueOf(row.get("status"));
        if (current.equals(to)) return get(tenantId, actor, assignmentId);
        if (!current.equals(from)) {
            throw new BusinessRuleViolationException("ASSIGNMENT_STATUS_INVALID",
                    "DRAFT".equals(from) ? "Only a draft assignment can be published." : "Only a published assignment can be closed.");
        }
        if ("PUBLISHED".equals(to) && row.get("due_at") instanceof java.sql.Timestamp due) requireFutureDue(due.toInstant());
        jdbc.update("UPDATE app.assignment SET status = ?, updated_by = ?, updated_at = now() WHERE tenant_id = ? AND assignment_id = ?",
                to, actor.userAccountId(), tenantId, assignmentId);
        return get(tenantId, actor, assignmentId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID sectionId) {
        authorizeAny(tenantId, actor, institutionId, "ASSIGNMENT_CREATE", "ASSIGNMENT_VIEW_OWN", "ASSIGNMENT_EVALUATE", "HOMEWORK_COMPLIANCE_VIEW", "TENANT_OVERSIGHT_VIEW");
        // FN-52 (Round 4): ASSIGNMENT_VIEW_OWN means own. A student or parent sees only PUBLISHED work of their own
        // (or their linked child's) current section; before, this listed every assignment in the tenant, drafts too.
        boolean ownOnly = actor.userType() == com.edu360.api.identity.UserType.STUDENT
                || actor.userType() == com.edu360.api.identity.UserType.GUARDIAN;
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT assignment_id, institution_id, section_id, course_offering_id, teacher_user_id,
                       title, description, max_marks, due_at, allow_late_submission,
                       late_penalty_percent_per_day, rubric_json, status, created_at
                  FROM app.assignment a
                 WHERE tenant_id = ? AND (?::uuid IS NULL OR institution_id = ?)
                   AND (?::uuid IS NULL OR section_id = ?)
                   AND (NOT ?::boolean OR (a.status = 'PUBLISHED' AND EXISTS (
                        SELECT 1 FROM app.student_profile sp
                          JOIN app.student_enrollment e ON e.tenant_id = sp.tenant_id AND e.student_profile_id = sp.student_profile_id
                               AND e.outcome = 'IN_PROGRESS' AND e.ended_on IS NULL
                         WHERE sp.tenant_id = a.tenant_id AND e.section_id = a.section_id
                           AND (sp.user_account_id = ? OR EXISTS (
                                SELECT 1 FROM app.student_guardian_link gl
                                  JOIN app.guardian_profile gp ON gp.tenant_id = gl.tenant_id AND gp.guardian_profile_id = gl.guardian_profile_id
                                 WHERE gl.tenant_id = sp.tenant_id AND gl.student_profile_id = sp.student_profile_id
                                   AND gl.status = 'ACTIVE' AND gp.user_account_id = ?)))))
                 ORDER BY due_at DESC
                """, tenantId, institutionId, institutionId, sectionId, sectionId, ownOnly,
                actor.userAccountId(), actor.userAccountId());
        if (teachers == null || !teachers.isRestricted()) return rows;
        // CT-02: a teacher sees their own work and the work of the sections they teach or are class teacher of.
        java.util.Set<UUID> own = teachers.listableSections(tenantId, actor.userAccountId());
        return rows.stream().filter(row -> actor.userAccountId().equals(row.get("teacher_user_id"))
                || own.contains(row.get("section_id"))).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> get(UUID tenantId, TenantPrincipal actor, UUID assignmentId) {
        Map<String, Object> row = jdbc.query("""
                SELECT assignment_id, institution_id, section_id, course_offering_id, teacher_user_id,
                       title, description, max_marks, due_at, allow_late_submission,
                       late_penalty_percent_per_day, rubric_json, status, created_at
                  FROM app.assignment WHERE tenant_id = ? AND assignment_id = ?
                """, rs -> rs.next() ? new java.util.LinkedHashMap<String, Object>() {{
                    put("assignmentId", rs.getObject("assignment_id"));
                    put("institutionId", rs.getObject("institution_id"));
                    put("sectionId", rs.getObject("section_id"));
                    put("courseOfferingId", rs.getObject("course_offering_id"));
                    put("teacherUserId", rs.getObject("teacher_user_id"));
                    put("title", rs.getString("title"));
                    put("description", rs.getString("description"));
                    put("maxMarks", rs.getBigDecimal("max_marks"));
                    put("dueAt", rs.getTimestamp("due_at").toInstant());
                    put("allowLateSubmission", rs.getBoolean("allow_late_submission"));
                    put("latePenaltyPercentPerDay", rs.getBigDecimal("late_penalty_percent_per_day"));
                    put("rubric", rs.getString("rubric_json"));
                    put("status", rs.getString("status"));
                    put("createdAt", rs.getTimestamp("created_at").toInstant());
                }} : null, tenantId, assignmentId);
        if (row == null) throw new ResourceNotFoundException("Assignment not found.");
        authorizeAny(tenantId, actor, (UUID) row.get("institutionId"), "ASSIGNMENT_CREATE", "ASSIGNMENT_VIEW_OWN", "ASSIGNMENT_EVALUATE", "HOMEWORK_COMPLIANCE_VIEW", "TENANT_OVERSIGHT_VIEW");
        if (outsideOwnClasses(tenantId, actor, row.get("teacherUserId"), row.get("sectionId"))) {
            throw new ResourceNotFoundException("Assignment not found.");
        }
        // FN-52: a student or parent may open only published work of their own (or linked child's) section.
        if ((actor.userType() == com.edu360.api.identity.UserType.STUDENT
                || actor.userType() == com.edu360.api.identity.UserType.GUARDIAN)
                && !Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM app.assignment a
                      JOIN app.student_enrollment e ON e.tenant_id = a.tenant_id AND e.section_id = a.section_id
                           AND e.outcome = 'IN_PROGRESS' AND e.ended_on IS NULL
                      JOIN app.student_profile sp ON sp.tenant_id = e.tenant_id AND sp.student_profile_id = e.student_profile_id
                     WHERE a.tenant_id = ? AND a.assignment_id = ? AND a.status = 'PUBLISHED'
                       AND (sp.user_account_id = ? OR EXISTS (
                            SELECT 1 FROM app.student_guardian_link gl
                              JOIN app.guardian_profile gp ON gp.tenant_id = gl.tenant_id AND gp.guardian_profile_id = gl.guardian_profile_id
                             WHERE gl.tenant_id = sp.tenant_id AND gl.student_profile_id = sp.student_profile_id
                               AND gl.status = 'ACTIVE' AND gp.user_account_id = ?)))
                    """, Boolean.class, tenantId, assignmentId, actor.userAccountId(), actor.userAccountId()))) {
            throw new ResourceNotFoundException("Assignment not found.");
        }
        return row;
    }

    @Transactional(readOnly = true)
    public List<Map<String,Object>> submissions(UUID tenantId,TenantPrincipal teacher,UUID assignmentId) {
        Map<String,Object> assignment;
        try {
            assignment=jdbc.queryForMap("SELECT institution_id,teacher_user_id FROM app.assignment WHERE tenant_id=? AND assignment_id=?",tenantId,assignmentId);
        } catch(org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("Assignment not found.");
        }
        authorize(tenantId,teacher,"ASSIGNMENT_EVALUATE",(UUID)assignment.get("institution_id"));
        if(!teacher.userAccountId().equals(assignment.get("teacher_user_id")))
            throw new BusinessRuleViolationException("ASSIGNMENT_OWNER_REQUIRED","Only the assigned teacher can review submissions for this assignment.");
        return jdbc.queryForList("""
                SELECT s.submission_id,s.submitted_at,s.is_late,s.late_penalty_marks,s.status,
                       s.marks_awarded,s.final_marks,s.feedback,s.file_id,p.full_name,p.student_code,p.admission_id,
                       f.original_filename
                  FROM app.assignment_submission s
                  JOIN app.student_profile p ON p.tenant_id=s.tenant_id AND p.student_profile_id=s.student_profile_id
                  JOIN app.file_object f ON f.tenant_id=s.tenant_id AND f.file_id=s.file_id
                 WHERE s.tenant_id=? AND s.assignment_id=?
                 ORDER BY s.submitted_at,p.full_name
                """,tenantId,assignmentId);
    }

    @Transactional(readOnly = true)
    public List<Map<String,Object>> homeworkCompliance(UUID tenantId,TenantPrincipal actor,UUID institutionId,
            LocalDate fromDate,LocalDate toDate) {
        authorize(tenantId,actor,"HOMEWORK_COMPLIANCE_VIEW",institutionId);
        if(fromDate!=null&&toDate!=null&&toDate.isBefore(fromDate))
            throw new BusinessRuleViolationException("HOMEWORK_COMPLIANCE_DATE_RANGE","The end date must be on or after the start date.");
        return jdbc.queryForList("""
                WITH per_assignment AS (
                    SELECT a.assignment_id,a.teacher_user_id,a.section_id,date_trunc('week',a.due_at)::date AS week_start,
                           count(DISTINCT e.enrollment_id) AS expected_count,
                           count(DISTINCT sub.submission_id) AS submitted_count,
                           count(DISTINCT sub.submission_id) FILTER (WHERE sub.status='GRADED') AS graded_count
                      FROM app.assignment a
                      JOIN app.section sec ON sec.tenant_id=a.tenant_id AND sec.institution_id=a.institution_id AND sec.section_id=a.section_id
                      LEFT JOIN app.student_enrollment e ON e.tenant_id=sec.tenant_id AND e.institution_id=sec.institution_id
                       AND e.section_id=sec.section_id AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                      LEFT JOIN app.assignment_submission sub ON sub.tenant_id=a.tenant_id
                       AND sub.assignment_id=a.assignment_id AND sub.student_profile_id=e.student_profile_id
                     WHERE a.tenant_id=? AND a.institution_id=? AND a.status IN ('PUBLISHED','CLOSED')
                       AND (?::date IS NULL OR a.due_at::date>=?::date)
                       AND (?::date IS NULL OR a.due_at::date<=?::date)
                     GROUP BY a.assignment_id,a.teacher_user_id,a.section_id,date_trunc('week',a.due_at)::date
                )
                SELECT COALESCE(sc.class_name,pr.program_name) AS class_or_program,
                       COALESCE(sec.section_name,sem.label) AS section_or_semester,
                       ua.display_name AS teacher_name,pa.week_start,
                       count(*) AS assignments,
                       sum(pa.expected_count) AS expected_submissions,
                       sum(pa.submitted_count) AS submitted_submissions,
                       sum(pa.graded_count) AS graded_submissions,
                       greatest(sum(pa.expected_count)-sum(pa.submitted_count),0) AS outstanding_submissions,
                       CASE WHEN sum(pa.expected_count)=0 THEN 100
                            ELSE round(100.0*sum(pa.submitted_count)/sum(pa.expected_count),2) END AS compliance_percentage
                  FROM per_assignment pa
                  JOIN app.assignment a ON a.tenant_id=? AND a.assignment_id=pa.assignment_id
                  JOIN app.section sec ON sec.tenant_id=a.tenant_id AND sec.institution_id=a.institution_id AND sec.section_id=pa.section_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.institution_id=sec.institution_id AND sc.class_id=sec.class_id
                  LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.institution_id=sec.institution_id AND sem.semester_id=sec.semester_id
                  LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
                  LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
                  JOIN app.user_account ua ON ua.tenant_id=a.tenant_id AND ua.user_account_id=pa.teacher_user_id
                 GROUP BY COALESCE(sc.class_name,pr.program_name),COALESCE(sec.section_name,sem.label),ua.display_name,pa.week_start
                 ORDER BY pa.week_start DESC,class_or_program,teacher_name
                """,tenantId,institutionId,fromDate,fromDate,toDate,toDate,tenantId);
    }

    @Transactional
    public Map<String, Object> submit(UUID tenantId, TenantPrincipal student, UUID assignmentId,
            UUID studentProfileId, UUID institutionId, MultipartFile upload) {
        authorize(tenantId, student, "ASSIGNMENT_SUBMIT", institutionId);
        Map<String, Object> assignment = jdbc.queryForMap("""
                SELECT institution_id, due_at, allow_late_submission, max_marks, late_penalty_percent_per_day, status
                  FROM app.assignment WHERE tenant_id = ? AND assignment_id = ?
                """, tenantId, assignmentId);
        if (!"PUBLISHED".equals(assignment.get("status"))) throw new BusinessRuleViolationException("ASSIGNMENT_CLOSED", "This assignment is not accepting submissions.");
        Instant now = Instant.now();
        Instant dueAt = ((java.sql.Timestamp) assignment.get("due_at")).toInstant();
        boolean late = now.isAfter(dueAt);
        if (late && !Boolean.TRUE.equals(assignment.get("allow_late_submission"))) {
            throw new BusinessRuleViolationException("LATE_SUBMISSION_NOT_ALLOWED", "The assignment deadline has passed.");
        }
        Boolean ownsProfile = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM app.student_profile
                                WHERE tenant_id = ? AND student_profile_id = ? AND user_account_id = ? AND status = 'ACTIVE')
                """, Boolean.class, tenantId, studentProfileId, student.userAccountId());
        if (!Boolean.TRUE.equals(ownsProfile)) throw new ResourceNotFoundException("Active student profile not found.");
        Boolean enrolledInSection = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM app.student_enrollment e
                                JOIN app.assignment a ON a.tenant_id = e.tenant_id AND a.section_id = e.section_id
                               WHERE e.tenant_id = ? AND e.student_profile_id = ?
                                 AND a.assignment_id = ? AND e.outcome = 'IN_PROGRESS' AND e.ended_on IS NULL)
                """, Boolean.class, tenantId, studentProfileId, assignmentId);
        if (!Boolean.TRUE.equals(enrolledInSection)) {
            throw new ResourceNotFoundException("Student is not enrolled in the assignment section.");
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM app.assignment_submission WHERE tenant_id = ? AND assignment_id = ? AND student_profile_id = ?)",
                Boolean.class, tenantId, assignmentId, studentProfileId))) {
            throw new BusinessRuleViolationException("ALREADY_SUBMITTED", "You have already handed in this work.");
        }
        FileUploadResponse file = files.upload(student, upload, "ASSIGNMENT_SUBMISSION", (UUID) assignment.get("institution_id"), null, null);
        if (!"CLEAN".equals(file.scanStatus()) || !"ACTIVE".equals(file.status())) {
            throw new BusinessRuleViolationException("SUBMISSION_FILE_NOT_CLEAN", "Submission was not accepted because the uploaded file did not pass malware scanning.");
        }
        BigDecimal penalty = BigDecimal.ZERO;
        if (late) {
            long days = Math.max(1, (Duration.between(dueAt, now).toSeconds() + 86399) / 86400);
            penalty = ((BigDecimal) assignment.get("max_marks"))
                    .multiply((BigDecimal) assignment.get("late_penalty_percent_per_day"))
                    .multiply(BigDecimal.valueOf(days)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                    .min((BigDecimal) assignment.get("max_marks"));
        }
        UUID submissionId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.assignment_submission
                (tenant_id, submission_id, assignment_id, student_profile_id, submitted_at, file_id, file_sha256,
                 is_late, late_penalty_marks, status, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'SUBMITTED', ?, ?)
                """, tenantId, submissionId, assignmentId, studentProfileId, com.edu360.api.time.SqlTime.utc(now), file.fileId(),
                file.sha256(), late, penalty, student.userAccountId(), student.userAccountId());
        return jdbc.queryForMap("""
                SELECT submission_id, assignment_id, student_profile_id, submitted_at, is_late,
                       late_penalty_marks, status FROM app.assignment_submission
                 WHERE tenant_id = ? AND submission_id = ?
                """, tenantId, submissionId);
    }

    @Transactional
    public Map<String, Object> grade(UUID tenantId, TenantPrincipal teacher, UUID submissionId,
            BigDecimal marks, String feedback, List<RubricMark> rubricMarks) {
        Map<String, Object> submission = jdbc.queryForMap("""
                SELECT s.assignment_id, s.late_penalty_marks, a.max_marks, a.institution_id, a.rubric_json::text AS rubric_json, a.teacher_user_id
                  FROM app.assignment_submission s JOIN app.assignment a
                    ON a.tenant_id = s.tenant_id AND a.assignment_id = s.assignment_id
                 WHERE s.tenant_id = ? AND s.submission_id = ?
                """, tenantId, submissionId);
        authorize(tenantId, teacher, "ASSIGNMENT_EVALUATE", (UUID) submission.get("institution_id"));
        if (!teacher.userAccountId().equals(submission.get("teacher_user_id"))) {
            throw new BusinessRuleViolationException("ASSIGNMENT_OWNER_REQUIRED", "Only the assigned teacher may grade this submission.");
        }
        BigDecimal max = (BigDecimal) submission.get("max_marks");
        if (marks == null || marks.signum() < 0 || marks.compareTo(max) > 0) {
            throw new BusinessRuleViolationException("INVALID_MARKS", "Marks must be between zero and the assignment maximum.");
        }
        BigDecimal finalMarks = marks.subtract((BigDecimal) submission.get("late_penalty_marks")).max(BigDecimal.ZERO);
        validateAndPersistRubric(tenantId, submissionId, teacher, (String) submission.get("rubric_json"),
                max, marks, rubricMarks);
        jdbc.update("""
                UPDATE app.assignment_submission
                   SET marks_awarded = ?, final_marks = ?, feedback = ?, status = 'GRADED',
                       graded_by_user_id = ?, graded_at = now(), updated_at = now(), updated_by = ?,
                       row_version = row_version + 1
                 WHERE tenant_id = ? AND submission_id = ?
                """, marks, finalMarks, feedback, teacher.userAccountId(), teacher.userAccountId(), tenantId, submissionId);
        return jdbc.queryForMap("""
                SELECT submission_id, marks_awarded, late_penalty_marks, final_marks, feedback, status, graded_at
                  FROM app.assignment_submission WHERE tenant_id = ? AND submission_id = ?
                """, tenantId, submissionId);
    }

    private void validateAndPersistRubric(UUID tenantId, UUID submissionId, TenantPrincipal teacher,
            String rubricJson, BigDecimal maxMarks, BigDecimal totalMarks, List<RubricMark> scores) {
        if (scores == null || scores.isEmpty()) {
            throw new BusinessRuleViolationException("RUBRIC_SCORES_REQUIRED", "Every weighted rubric criterion must be scored.");
        }
        try {
            JsonNode rubric = objectMapper.readTree(rubricJson);
            Map<String, BigDecimal> maximums = new java.util.LinkedHashMap<>();
            for (JsonNode item : rubric) {
                BigDecimal maximum = maxMarks.multiply(item.get("weight").decimalValue())
                        .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
                maximums.put(item.get("criterion").asText(), maximum);
            }
            BigDecimal awarded = BigDecimal.ZERO;
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (RubricMark score : scores) {
                BigDecimal maximum = maximums.get(score.criterion());
                if (maximum == null || !seen.add(score.criterion()) || score.marksAwarded() == null
                        || score.marksAwarded().signum() < 0 || score.marksAwarded().compareTo(maximum) > 0) {
                    throw new BusinessRuleViolationException("INVALID_RUBRIC_SCORE", "Rubric score is missing, duplicated or outside its weighted maximum.");
                }
                awarded = awarded.add(score.marksAwarded());
            }
            if (seen.size() != maximums.size() || awarded.compareTo(totalMarks) != 0) {
                throw new BusinessRuleViolationException("RUBRIC_TOTAL_MISMATCH", "Rubric scores must cover every criterion and sum to the total marks awarded.");
            }
            for (RubricMark score : scores) {
                jdbc.update("""
                        INSERT INTO app.submission_grade
                        (tenant_id, submission_grade_id, submission_id, rubric_item_key, marks_awarded,
                         comments, graded_by_user_id)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """, tenantId, UUID.randomUUID(), submissionId, score.criterion(),
                        score.marksAwarded(), score.comments(), teacher.userAccountId());
            }
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new BusinessRuleViolationException("INVALID_ASSIGNMENT_RUBRIC", "Stored assignment rubric is invalid.");
        }
    }

    public record RubricMark(String criterion, BigDecimal marksAwarded, String comments) {}

    private void validateRubric(String rubric) {
        try {
            JsonNode root = objectMapper.readTree(rubric);
            if (!root.isArray() || root.isEmpty()) {
                throw new BusinessRuleViolationException("INVALID_ASSIGNMENT_RUBRIC", "Rubric must be a non-empty array of weighted criteria.");
            }
            BigDecimal total = BigDecimal.ZERO;
            for (JsonNode item : root) {
                JsonNode weight = item.get("weight");
                if (weight == null || !weight.isNumber() || weight.decimalValue().signum() <= 0
                        || item.get("criterion") == null || !item.get("criterion").isTextual()
                        || item.get("criterion").asText().isBlank()) {
                    throw new BusinessRuleViolationException("INVALID_ASSIGNMENT_RUBRIC", "Each rubric criterion requires a name and positive numeric weight.");
                }
                total = total.add(weight.decimalValue());
            }
            if (total.compareTo(new BigDecimal("100")) != 0) {
                throw new BusinessRuleViolationException("INVALID_ASSIGNMENT_RUBRIC", "Rubric weights must total exactly 100 percent.");
            }
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new BusinessRuleViolationException("INVALID_ASSIGNMENT_RUBRIC", "Rubric must contain valid JSON.");
        }
    }

    private void authorizeAny(UUID tenantId, TenantPrincipal actor, UUID institutionId, String... actions) {
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        RbacScope scope = institutionId == null ? RbacScope.tenant() : RbacScope.institution(institutionId);
        for (String action : actions) {
            if (permissions.can(principal, action, scope, RbacTarget.NONE).allowed()) return;
        }
        permissions.authorize(principal, actions[0], scope, RbacTarget.NONE);
    }

    private void authorize(UUID tenantId, TenantPrincipal actor, String action, UUID institutionId) {
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), action,
                institutionId == null ? RbacScope.tenant() : RbacScope.institution(institutionId), RbacTarget.NONE);
    }
}
