package com.edu360.api.portal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.academic.StudentResultPdfService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.guardian.GuardianChildReadGuard;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.identity.UserType;
import com.edu360.api.learning.StudyMaterialService;
import com.edu360.api.learning.SyllabusService;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

/**
 * Read-only C17 portal feeds. Identity and ownership always come from TenantPrincipal;
 * child selectors are accepted only after GuardianChildReadGuard rechecks the ACTIVE link.
 */
@RestController
@RequestMapping("/api/tenants/{tenantId}/portal")
public class RolePortalReadController {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final StudentProfileRepository students;
    private final GuardianChildReadGuard guardianGuard;
    private StudentResultPdfService resultPdf;

    /** A setter, so tests that never download can build the controller without it. */
    @Autowired
    public void setResultPdf(StudentResultPdfService resultPdf) { this.resultPdf = resultPdf; }

    private StudyMaterialService studyMaterials;
    private SyllabusService syllabi;

    /** A setter for the same reason. */
    @Autowired
    public void setLearning(StudyMaterialService studyMaterials, SyllabusService syllabi) {
        this.studyMaterials = studyMaterials;
        this.syllabi = syllabi;
    }

    public RolePortalReadController(JdbcTemplate jdbc, PermissionEvaluatorService permissions,
            StudentProfileRepository students, GuardianChildReadGuard guardianGuard) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.students = students;
        this.guardianGuard = guardianGuard;
    }

    @GetMapping("/student/timetable")
    public ResponseEntity<List<Map<String,Object>>> studentTimetable(@PathVariable UUID tenantId, Authentication auth) {
        StudentProfile student = ownStudent(tenantId, principal(auth, tenantId));
        authorize(tenantId, principal(auth, tenantId), "TIMETABLE_VIEW", student.getInstitutionId());
        assertStudentLoginAllowed(tenantId, student);
        return ResponseEntity.ok(jdbc.queryForList("""
            SELECT ts.timetable_slot_id AS slot_key, ts.day_of_week, ts.period_no, ts.start_time, ts.end_time,
                   ts.room_label, ts.is_online, subj.subject_name AS subject_name,
                   CASE WHEN sub.substitute_assignment_id IS NOT NULL THEN true ELSE false END AS substituted
              FROM app.student_enrollment e
              JOIN app.timetable_slot ts ON ts.tenant_id=e.tenant_id AND (ts.section_id=e.section_id OR (ts.subject_group_id IS NOT NULL AND EXISTS (SELECT 1 FROM app.subject_group_member gm WHERE gm.tenant_id=e.tenant_id AND gm.institution_id=e.institution_id AND gm.enrollment_id=e.enrollment_id AND gm.subject_group_id=ts.subject_group_id)))
              JOIN app.subject_allocation a ON a.tenant_id=ts.tenant_id AND a.subject_allocation_id=ts.subject_allocation_id AND a.institution_id=ts.institution_id AND a.status='ACTIVE'
              JOIN app.course_offering co ON co.tenant_id=a.tenant_id AND co.institution_id=a.institution_id AND co.course_offering_id=a.course_offering_id AND co.institution_id=ts.institution_id
              JOIN app.subject subj ON subj.tenant_id=co.tenant_id AND subj.institution_id=co.institution_id AND subj.subject_id=co.subject_id AND subj.institution_id=co.institution_id
              LEFT JOIN app.substitute_assignment sub ON sub.tenant_id=a.tenant_id
                   AND sub.institution_id=ts.institution_id AND sub.subject_allocation_id=a.subject_allocation_id AND CURRENT_DATE BETWEEN sub.start_date AND sub.end_date AND sub.ended_at IS NULL
             WHERE e.tenant_id=? AND e.institution_id=? AND e.student_profile_id=? AND ts.institution_id=e.institution_id
               AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
               AND ts.status='PUBLISHED' AND CURRENT_DATE BETWEEN ts.valid_from AND COALESCE(ts.valid_to, DATE '9999-12-31')
               AND ts.day_of_week=EXTRACT(ISODOW FROM CURRENT_DATE)
             ORDER BY ts.period_no
            """, tenantId, student.getInstitutionId(), student.getStudentProfileId()));
    }

    @GetMapping("/student/homework")
    public ResponseEntity<List<Map<String,Object>>> studentHomework(@PathVariable UUID tenantId, Authentication auth) {
        TenantPrincipal p=principal(auth,tenantId); StudentProfile s=ownStudent(tenantId,p);
        authorizeOwn(tenantId,p,"ASSIGNMENT_VIEW_OWN",s.getInstitutionId()); assertStudentLoginAllowed(tenantId,s);
        return ResponseEntity.ok(jdbc.queryForList("""
            SELECT a.assignment_id AS item_key,a.title,'HOMEWORK' AS assignment_kind,a.due_at,a.status
              FROM app.student_enrollment e
              JOIN app.assignment a ON a.tenant_id=e.tenant_id AND a.section_id=e.section_id
             WHERE e.tenant_id=? AND e.institution_id=? AND e.student_profile_id=? AND a.institution_id=e.institution_id
               AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
               AND a.status='PUBLISHED' AND a.due_at::date=CURRENT_DATE
             ORDER BY a.due_at,a.title
            """,tenantId,s.getInstitutionId(),s.getStudentProfileId()));
    }

    /**
     * FN-52 (decision 23 Dec 2026): the student's own Homework page. View-only (D3: a school student holds
     * ASSIGNMENT_VIEW_OWN, not ASSIGNMENT_SUBMIT). Published homework of the student's current section only,
     * from 14 days ago onwards, soonest due first.
     */
    @GetMapping("/student/homework/list")
    public ResponseEntity<List<Map<String,Object>>> studentHomeworkList(@PathVariable UUID tenantId, Authentication auth) {
        TenantPrincipal p=principal(auth,tenantId); StudentProfile s=ownStudent(tenantId,p);
        authorizeOwn(tenantId,p,"ASSIGNMENT_VIEW_OWN",s.getInstitutionId()); assertStudentLoginAllowed(tenantId,s);
        return ResponseEntity.ok(homeworkFor(tenantId,s));
    }

    @GetMapping("/guardian/children/{studentId}/homework")
    public ResponseEntity<List<Map<String,Object>>> guardianHomework(@PathVariable UUID tenantId,@PathVariable UUID studentId,Authentication auth) {
        StudentProfile s=linkedChild(tenantId,auth,studentId); authorizeOwn(tenantId,principal(auth,tenantId),"ASSIGNMENT_VIEW_OWN",s.getInstitutionId());
        return ResponseEntity.ok(homeworkFor(tenantId,s));
    }

    @GetMapping("/student/study-materials")
    public List<Map<String,Object>> studentStudyMaterials(@PathVariable UUID tenantId, Authentication auth) {
        TenantPrincipal p=principal(auth,tenantId); StudentProfile s=ownStudent(tenantId,p);
        authorizeOwn(tenantId,p,"STUDY_MATERIAL_VIEW",s.getInstitutionId()); assertStudentLoginAllowed(tenantId,s);
        return studyMaterials.forStudent(tenantId,s.getInstitutionId(),s.getStudentProfileId());
    }

    @GetMapping("/guardian/children/{studentId}/study-materials")
    public List<Map<String,Object>> guardianStudyMaterials(@PathVariable UUID tenantId,@PathVariable UUID studentId,Authentication auth) {
        StudentProfile s=linkedChild(tenantId,auth,studentId); authorizeOwn(tenantId,principal(auth,tenantId),"STUDY_MATERIAL_VIEW",s.getInstitutionId());
        return studyMaterials.forStudent(tenantId,s.getInstitutionId(),s.getStudentProfileId());
    }

    @GetMapping("/student/syllabus")
    public List<Map<String,Object>> studentSyllabus(@PathVariable UUID tenantId, Authentication auth) {
        TenantPrincipal p=principal(auth,tenantId); StudentProfile s=ownStudent(tenantId,p);
        authorizeOwn(tenantId,p,"SYLLABUS_VIEW",s.getInstitutionId()); assertStudentLoginAllowed(tenantId,s);
        return syllabi.forStudent(tenantId,s.getInstitutionId(),s.getStudentProfileId());
    }

    @GetMapping("/guardian/children/{studentId}/syllabus")
    public List<Map<String,Object>> guardianSyllabus(@PathVariable UUID tenantId,@PathVariable UUID studentId,Authentication auth) {
        StudentProfile s=linkedChild(tenantId,auth,studentId); authorizeOwn(tenantId,principal(auth,tenantId),"SYLLABUS_VIEW",s.getInstitutionId());
        return syllabi.forStudent(tenantId,s.getInstitutionId(),s.getStudentProfileId());
    }

    /**
     * Open work of the current section from two weeks ago onwards, plus closed work due in the last two weeks and work
     * marked in the last 30 days, so feedback stays readable. School rows carry the teacher's homework status; college
     * rows carry the student's own submission.
     */
    private List<Map<String,Object>> homeworkFor(UUID tenantId,StudentProfile s) {
        return jdbc.queryForList("""
            SELECT a.assignment_id,a.title,a.description,a.due_at,a.max_marks,sub.subject_name,
                   a.status AS assignment_status,a.institution_id,e.student_profile_id,a.allow_late_submission,a.late_penalty_percent_per_day,
                   (sec.class_id IS NULL) AS online_submission,
                   hs.status AS homework_status,hs.teacher_remark,
                   subm.submitted_at,subm.is_late,subm.status AS submission_status,subm.feedback,subm.final_marks,subm.late_penalty_marks
              FROM app.student_enrollment e
              JOIN app.assignment a ON a.tenant_id=e.tenant_id AND a.section_id=e.section_id AND a.institution_id=e.institution_id
              JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.section_id=e.section_id
              LEFT JOIN app.course_offering co ON co.tenant_id=a.tenant_id AND co.course_offering_id=a.course_offering_id
              LEFT JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
              LEFT JOIN app.homework_status hs ON hs.tenant_id=a.tenant_id AND hs.assignment_id=a.assignment_id AND hs.enrollment_id=e.enrollment_id
              LEFT JOIN app.assignment_submission subm ON subm.tenant_id=a.tenant_id AND subm.assignment_id=a.assignment_id AND subm.student_profile_id=e.student_profile_id
             WHERE e.tenant_id=? AND e.institution_id=? AND e.student_profile_id=?
               AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
               AND a.status IN ('PUBLISHED','CLOSED') AND (a.due_at >= CURRENT_DATE - 14 OR subm.graded_at >= CURRENT_DATE - 30
                    OR hs.marked_at >= CURRENT_DATE - 30)
             ORDER BY a.due_at,a.title
            """,tenantId,s.getInstitutionId(),s.getStudentProfileId());
    }

    @GetMapping("/student/attendance")
    public ResponseEntity<Map<String,Object>> studentAttendance(@PathVariable UUID tenantId, Authentication auth) {
        TenantPrincipal p=principal(auth,tenantId); StudentProfile s=ownStudent(tenantId,p);
        authorizeOwn(tenantId,p,"ATTENDANCE_VIEW_OWN",s.getInstitutionId()); assertStudentLoginAllowed(tenantId,s);
        return ResponseEntity.ok(jdbc.queryForMap("""
            SELECT COUNT(*) FILTER (WHERE ae.status IN ('PRESENT','ABSENT','ON_APPROVED_LEAVE')) AS marked_sessions,
                   COUNT(*) FILTER (WHERE ae.status='PRESENT') AS present_sessions,
                   CASE WHEN COUNT(*) FILTER (WHERE ae.status IN ('PRESENT','ABSENT','ON_APPROVED_LEAVE'))=0 THEN NULL
                        ELSE ROUND(100.0*COUNT(*) FILTER (WHERE ae.status='PRESENT') /
                          COUNT(*) FILTER (WHERE ae.status IN ('PRESENT','ABSENT','ON_APPROVED_LEAVE')),2) END AS attendance_percentage
              FROM app.student_enrollment e
              JOIN app.attendance_entry ae ON ae.tenant_id=e.tenant_id AND ae.institution_id=e.institution_id AND ae.enrollment_id=e.enrollment_id
              JOIN app.attendance_session ses ON ses.tenant_id=ae.tenant_id
                   AND ses.attendance_session_id=ae.attendance_session_id AND ses.institution_id=e.institution_id
             WHERE e.tenant_id=? AND e.institution_id=? AND e.student_profile_id=? AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
               AND ses.held_status='HELD'
            """,tenantId,s.getInstitutionId(),s.getStudentProfileId()));
    }

    @GetMapping("/student/results")
    public ResponseEntity<List<Map<String,Object>>> studentResults(@PathVariable UUID tenantId, Authentication auth) {
        TenantPrincipal p=principal(auth,tenantId); StudentProfile s=ownStudent(tenantId,p);
        authorizeOwn(tenantId,p,"RESULT_VIEW_OWN",s.getInstitutionId()); assertStudentLoginAllowed(tenantId,s);
        return ResponseEntity.ok(publishedResults(tenantId,s));
    }

    /** EX-27: the student downloads their own published marksheet or report card. itemKey is the row's item_key. */
    @GetMapping(value = "/student/results/{itemKey}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> studentResultPdf(@PathVariable UUID tenantId, @PathVariable UUID itemKey, Authentication auth) {
        TenantPrincipal p=principal(auth,tenantId); StudentProfile s=ownStudent(tenantId,p);
        authorizeOwn(tenantId,p,"RESULT_VIEW_OWN",s.getInstitutionId()); assertStudentLoginAllowed(tenantId,s);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=result.pdf")
                .contentType(MediaType.APPLICATION_PDF).body(resultPdf.render(tenantId,s,itemKey));
    }

    @GetMapping("/student/fees")
    public ResponseEntity<List<Map<String,Object>>> studentFees(@PathVariable UUID tenantId, Authentication auth) {
        TenantPrincipal p=principal(auth,tenantId); StudentProfile s=ownStudent(tenantId,p);
        authorizeOwn(tenantId,p,"FEE_VIEW_OWN",s.getInstitutionId()); assertStudentLoginAllowed(tenantId,s);
        return ResponseEntity.ok(feeDues(tenantId,s));
    }

    @GetMapping("/teacher/timetable")
    public ResponseEntity<List<Map<String,Object>>> teacherTimetable(@PathVariable UUID tenantId, Authentication auth) {
        TenantPrincipal p=principal(auth,tenantId);
        List<UUID> authorizedInstitutions = authorizedTeacherInstitutions(tenantId,p,"TIMETABLE_VIEW");
        return ResponseEntity.ok(filterTeacherInstitutions(jdbc.queryForList("""
            WITH own_staff AS (
                SELECT sa.staff_assignment_id,sa.institution_id
                  FROM app.staff_profile sp
                  JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id AND sa.staff_profile_id=sp.staff_profile_id
                 WHERE sp.tenant_id=? AND sp.user_account_id=? AND sp.employment_status='ACTIVE'
                   AND sa.status='ACTIVE' AND CURRENT_DATE BETWEEN sa.effective_from AND COALESCE(sa.effective_to,DATE '9999-12-31')
            ), own_slots AS (
                SELECT ts.timetable_slot_id AS slot_key,ts.institution_id,ts.day_of_week,ts.period_no,
                       ts.start_time,ts.end_time,ts.room_label,ts.is_online,ts.section_id,ts.subject_group_id,COALESCE(sc.class_name,sem.label,sg.group_name) AS class_or_program,COALESCE(sec.section_name,sg.group_name) AS section_name,subj.subject_name,false AS substituted
                  FROM own_staff os
                  JOIN app.subject_allocation al ON al.tenant_id=? AND al.institution_id=os.institution_id AND al.staff_assignment_id=os.staff_assignment_id AND al.status='ACTIVE'
                  JOIN app.timetable_slot ts ON ts.tenant_id=al.tenant_id AND ts.institution_id=al.institution_id AND ts.subject_allocation_id=al.subject_allocation_id
                  LEFT JOIN app.section sec ON sec.tenant_id=ts.tenant_id AND sec.institution_id=ts.institution_id AND sec.section_id=ts.section_id AND sec.institution_id=ts.institution_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.institution_id=sec.institution_id AND sc.class_id=sec.class_id AND sc.institution_id=sec.institution_id
                  LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.institution_id=sec.institution_id AND sem.semester_id=sec.semester_id AND sem.institution_id=sec.institution_id
                  LEFT JOIN app.subject_group sg ON sg.tenant_id=ts.tenant_id AND sg.institution_id=ts.institution_id AND sg.subject_group_id=ts.subject_group_id
                  JOIN app.course_offering co ON co.tenant_id=al.tenant_id AND co.course_offering_id=al.course_offering_id AND co.institution_id=ts.institution_id
                  JOIN app.subject subj ON subj.tenant_id=co.tenant_id AND subj.subject_id=co.subject_id AND subj.institution_id=co.institution_id
                 WHERE ts.status='PUBLISHED' AND CURRENT_DATE BETWEEN ts.valid_from AND COALESCE(ts.valid_to,DATE '9999-12-31')
                   AND ts.day_of_week=EXTRACT(ISODOW FROM CURRENT_DATE)
                   AND NOT EXISTS (SELECT 1 FROM app.substitute_assignment active_sub
                        WHERE active_sub.tenant_id=ts.tenant_id AND active_sub.institution_id=ts.institution_id AND active_sub.subject_allocation_id=al.subject_allocation_id
                          AND CURRENT_DATE BETWEEN active_sub.start_date AND active_sub.end_date AND active_sub.ended_at IS NULL)
            ), substitute_slots AS (
                SELECT ts.timetable_slot_id AS slot_key,ts.institution_id,ts.day_of_week,ts.period_no,
                       ts.start_time,ts.end_time,ts.room_label,ts.is_online,ts.section_id,ts.subject_group_id,COALESCE(sc.class_name,sem.label,sg.group_name) AS class_or_program,COALESCE(sec.section_name,sg.group_name) AS section_name,subj.subject_name,true AS substituted
                  FROM own_staff os
                  JOIN app.substitute_assignment sub ON sub.tenant_id=? AND sub.institution_id=os.institution_id AND sub.substitute_staff_assignment_id=os.staff_assignment_id
                       AND CURRENT_DATE BETWEEN sub.start_date AND sub.end_date AND sub.ended_at IS NULL
                  JOIN app.timetable_slot ts ON ts.tenant_id=sub.tenant_id AND ts.institution_id=sub.institution_id AND ts.subject_allocation_id=sub.subject_allocation_id
                  LEFT JOIN app.section sec ON sec.tenant_id=ts.tenant_id AND sec.institution_id=ts.institution_id AND sec.section_id=ts.section_id AND sec.institution_id=ts.institution_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.institution_id=sec.institution_id AND sc.class_id=sec.class_id AND sc.institution_id=sec.institution_id
                  LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.institution_id=sec.institution_id AND sem.semester_id=sec.semester_id AND sem.institution_id=sec.institution_id
                  LEFT JOIN app.subject_group sg ON sg.tenant_id=ts.tenant_id AND sg.institution_id=ts.institution_id AND sg.subject_group_id=ts.subject_group_id
                  JOIN app.subject_allocation al ON al.tenant_id=sub.tenant_id AND al.institution_id=sub.institution_id AND al.subject_allocation_id=sub.subject_allocation_id AND al.institution_id=ts.institution_id AND al.status='ACTIVE'
                  JOIN app.course_offering co ON co.tenant_id=al.tenant_id AND co.course_offering_id=al.course_offering_id AND co.institution_id=ts.institution_id
                  JOIN app.subject subj ON subj.tenant_id=co.tenant_id AND subj.subject_id=co.subject_id AND subj.institution_id=co.institution_id
                 WHERE ts.status='PUBLISHED' AND CURRENT_DATE BETWEEN ts.valid_from AND COALESCE(ts.valid_to,DATE '9999-12-31')
                   AND ts.day_of_week=EXTRACT(ISODOW FROM CURRENT_DATE)
            )
            SELECT * FROM own_slots
            UNION
            SELECT * FROM substitute_slots
            ORDER BY start_time
            """,tenantId,p.userAccountId(),tenantId,tenantId),authorizedInstitutions));
    }

    @GetMapping("/teacher/attendance-to-mark")
    public ResponseEntity<List<Map<String,Object>>> teacherAttendanceToMark(@PathVariable UUID tenantId, Authentication auth) {
        TenantPrincipal p=principal(auth,tenantId); List<UUID> authorizedInstitutions = authorizedTeacherInstitutions(tenantId,p,"ATTENDANCE_MARK");
        return ResponseEntity.ok(filterTeacherInstitutions(jdbc.queryForList("""
            WITH own_staff AS (
                SELECT sa.staff_assignment_id
                  FROM app.staff_profile sp
                  JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id AND sa.staff_profile_id=sp.staff_profile_id
                 WHERE sp.tenant_id=? AND sp.user_account_id=? AND sp.employment_status='ACTIVE'
                   AND sa.status='ACTIVE' AND CURRENT_DATE BETWEEN sa.effective_from AND COALESCE(sa.effective_to,DATE '9999-12-31')
            )
            SELECT DISTINCT ts.section_id,ts.subject_group_id,ts.institution_id,ts.period_no,ts.start_time,ts.end_time,
                   COALESCE(sc.class_name,sem.label,sg.group_name) AS class_or_program,COALESCE(sec.section_name,sg.group_name) AS section_name
              FROM own_staff os
              JOIN app.timetable_slot ts ON ts.tenant_id=? AND ts.status='PUBLISHED'
                   AND CURRENT_DATE BETWEEN ts.valid_from AND COALESCE(ts.valid_to,DATE '9999-12-31')
                   AND ts.day_of_week=EXTRACT(ISODOW FROM CURRENT_DATE)
              LEFT JOIN app.section sec ON sec.tenant_id=ts.tenant_id AND sec.institution_id=ts.institution_id AND sec.section_id=ts.section_id AND sec.institution_id=ts.institution_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.institution_id=sec.institution_id AND sc.class_id=sec.class_id AND sc.institution_id=sec.institution_id
              LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.institution_id=sec.institution_id AND sem.semester_id=sec.semester_id AND sem.institution_id=sec.institution_id
              LEFT JOIN app.subject_group sg ON sg.tenant_id=ts.tenant_id AND sg.institution_id=ts.institution_id AND sg.subject_group_id=ts.subject_group_id
              LEFT JOIN app.attendance_session ses ON ses.tenant_id=ts.tenant_id
                   AND ses.institution_id=ts.institution_id AND ses.timetable_slot_id=ts.timetable_slot_id AND ses.attendance_date=CURRENT_DATE
             WHERE (
                (EXISTS (SELECT 1 FROM app.subject_allocation al
                         WHERE al.tenant_id=ts.tenant_id AND al.institution_id=ts.institution_id AND al.subject_allocation_id=ts.subject_allocation_id AND al.institution_id=ts.institution_id
                           AND al.staff_assignment_id=os.staff_assignment_id AND al.status='ACTIVE')
                 AND NOT EXISTS (SELECT 1 FROM app.substitute_assignment active_sub
                            WHERE active_sub.tenant_id=ts.tenant_id AND active_sub.institution_id=ts.institution_id
                              AND active_sub.subject_allocation_id=ts.subject_allocation_id
                              AND CURRENT_DATE BETWEEN active_sub.start_date AND active_sub.end_date AND active_sub.ended_at IS NULL))
                OR EXISTS (SELECT 1 FROM app.substitute_assignment sub
                            WHERE sub.tenant_id=ts.tenant_id AND sub.institution_id=ts.institution_id AND sub.subject_allocation_id=ts.subject_allocation_id
                              AND sub.substitute_staff_assignment_id=os.staff_assignment_id
                              AND CURRENT_DATE BETWEEN sub.start_date AND sub.end_date AND sub.ended_at IS NULL)
             ) AND ses.attendance_session_id IS NULL
             ORDER BY ts.start_time
            """,tenantId,p.userAccountId(),tenantId),authorizedInstitutions));
    }

    @GetMapping("/teacher/homework-to-check")
    public ResponseEntity<List<Map<String,Object>>> teacherHomework(@PathVariable UUID tenantId, Authentication auth) {
        TenantPrincipal p=principal(auth,tenantId); List<UUID> authorizedInstitutions = authorizedTeacherInstitutions(tenantId,p,"ASSIGNMENT_EVALUATE");
        return ResponseEntity.ok(filterTeacherInstitutions(jdbc.queryForList("""
            SELECT a.assignment_id AS item_key,a.institution_id,a.section_id,a.title,a.due_at,
                   sc.class_name AS class_or_program,sec.section_name AS section_name,
                   COUNT(sub.submission_id) FILTER (WHERE sub.status='SUBMITTED') AS awaiting_check
              FROM app.staff_profile sp
              JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id AND sa.staff_profile_id=sp.staff_profile_id
              JOIN app.subject_allocation al ON al.tenant_id=sa.tenant_id AND al.institution_id=sa.institution_id AND al.staff_assignment_id=sa.staff_assignment_id
              JOIN app.assignment a ON a.tenant_id=al.tenant_id AND a.institution_id=al.institution_id AND a.course_offering_id=al.course_offering_id
                   AND a.section_id=al.section_id
              LEFT JOIN app.section sec ON sec.tenant_id=a.tenant_id AND sec.institution_id=a.institution_id AND sec.section_id=a.section_id AND sec.institution_id=a.institution_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.institution_id=sec.institution_id AND sc.class_id=sec.class_id AND sc.institution_id=sec.institution_id
              LEFT JOIN app.assignment_submission sub ON sub.tenant_id=a.tenant_id AND sub.assignment_id=a.assignment_id
             WHERE sp.tenant_id=? AND sp.user_account_id=? AND sp.employment_status='ACTIVE'
               AND sa.status='ACTIVE' AND CURRENT_DATE BETWEEN sa.effective_from AND COALESCE(sa.effective_to,DATE '9999-12-31')
               AND al.status='ACTIVE' AND a.status='PUBLISHED' AND a.teacher_user_id=?
             GROUP BY a.assignment_id,a.institution_id,a.section_id,a.title,a.due_at,sc.class_name,sec.section_name
            HAVING COUNT(sub.submission_id) FILTER (WHERE sub.status='SUBMITTED')>0
             ORDER BY a.due_at
            """,tenantId,p.userAccountId(),p.userAccountId()),authorizedInstitutions));
    }

    @GetMapping("/teacher/marks-due")
    public ResponseEntity<List<Map<String,Object>>> teacherMarksDue(@PathVariable UUID tenantId, Authentication auth) {
        TenantPrincipal p=principal(auth,tenantId); List<UUID> authorizedInstitutions = authorizedTeacherInstitutions(tenantId,p,"MARKS_ENTER");
        return ResponseEntity.ok(filterTeacherInstitutions(jdbc.queryForList("""
            SELECT DISTINCT ms.marks_submission_id AS item_key,ms.institution_id,e.exam_name,
                   COALESCE(sc.class_name,sem.label,sg.group_name) AS class_or_program,COALESCE(sec.section_name,sg.group_name) AS section_name,ms.status
              FROM app.staff_profile sp
              JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id AND sa.staff_profile_id=sp.staff_profile_id
              JOIN app.subject_allocation al ON al.tenant_id=sa.tenant_id AND al.institution_id=sa.institution_id AND al.staff_assignment_id=sa.staff_assignment_id
              JOIN app.marks_submission ms ON ms.tenant_id=al.tenant_id AND ms.institution_id=al.institution_id AND ms.course_offering_id=al.course_offering_id
                   AND ((ms.section_id IS NOT NULL AND ms.section_id=al.section_id) OR (ms.subject_group_id IS NOT NULL AND ms.subject_group_id=al.subject_group_id))
              JOIN app.exam e ON e.tenant_id=ms.tenant_id AND e.institution_id=ms.institution_id AND e.exam_id=ms.exam_id AND e.institution_id=ms.institution_id
              LEFT JOIN app.section sec ON sec.tenant_id=ms.tenant_id AND sec.institution_id=ms.institution_id AND sec.section_id=ms.section_id AND sec.institution_id=ms.institution_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.institution_id=sec.institution_id AND sc.class_id=sec.class_id AND sc.institution_id=sec.institution_id
              LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.institution_id=sec.institution_id AND sem.semester_id=sec.semester_id AND sem.institution_id=sec.institution_id
              LEFT JOIN app.subject_group sg ON sg.tenant_id=ms.tenant_id AND sg.institution_id=ms.institution_id AND sg.subject_group_id=ms.subject_group_id
             WHERE sp.tenant_id=? AND sp.user_account_id=? AND sp.employment_status='ACTIVE'
               AND sa.status='ACTIVE' AND CURRENT_DATE BETWEEN sa.effective_from AND COALESCE(sa.effective_to,DATE '9999-12-31')
               AND al.status='ACTIVE'
               AND ms.status IN ('DRAFT','REJECTED')
             ORDER BY e.exam_name
            """,tenantId,p.userAccountId()),authorizedInstitutions));
    }

    /**
     * PDF-ST-1c: the staff member's own school leadership - who the Principal is, and the Head of
     * Department for each department they belong to. Directory information every staff member needs
     * to know who to escalate to. Scoped by the caller's own active staff assignment and RLS, so it
     * only ever returns leadership for institutions/departments the staff member actually belongs to.
     */
    @GetMapping("/teacher/leadership")
    public ResponseEntity<Map<String,Object>> teacherLeadership(@PathVariable UUID tenantId, Authentication auth) {
        TenantPrincipal p = principal(auth, tenantId);
        if (p.userType() != UserType.STAFF) throw new UnauthorizedException("Staff account required.");
        List<Map<String,Object>> principals = jdbc.queryForList("""
            SELECT DISTINCT ua.display_name AS name, i.institution_name AS institution
              FROM app.staff_profile sp
              JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id AND sa.staff_profile_id=sp.staff_profile_id
                   AND sa.status='ACTIVE' AND sa.institution_id IS NOT NULL
                   AND CURRENT_DATE BETWEEN sa.effective_from AND COALESCE(sa.effective_to,DATE '9999-12-31')
              JOIN app.user_role_assignment ura ON ura.tenant_id=sp.tenant_id AND ura.status='ACTIVE'
                   AND ura.scope_type='INSTITUTION' AND ura.institution_id=sa.institution_id
                   AND (ura.effective_to IS NULL OR ura.effective_to > now())
              JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
                   AND rd.role_code IN ('SCHOOL_PRINCIPAL','PRINCIPAL_COLLEGE')
              JOIN app.user_account ua ON ua.tenant_id=ura.tenant_id AND ua.user_account_id=ura.user_account_id
                   AND ua.status='ACTIVE'
              JOIN app.institution i ON i.tenant_id=sa.tenant_id AND i.institution_id=sa.institution_id
             WHERE sp.tenant_id=? AND sp.user_account_id=? AND sp.employment_status='ACTIVE'
             ORDER BY i.institution_name, ua.display_name
            """, tenantId, p.userAccountId());
        List<Map<String,Object>> heads = jdbc.queryForList("""
            SELECT DISTINCT ua.display_name AS name, d.department_name AS department
              FROM app.staff_profile sp
              JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id AND sa.staff_profile_id=sp.staff_profile_id
                   AND sa.status='ACTIVE' AND sa.department_id IS NOT NULL
                   AND CURRENT_DATE BETWEEN sa.effective_from AND COALESCE(sa.effective_to,DATE '9999-12-31')
              JOIN app.user_role_assignment ura ON ura.tenant_id=sp.tenant_id AND ura.status='ACTIVE'
                   AND ura.scope_type='DEPARTMENT' AND ura.department_id=sa.department_id
                   AND (ura.effective_to IS NULL OR ura.effective_to > now())
              JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
                   AND rd.role_code='HEAD_OF_DEPARTMENT'
              JOIN app.user_account ua ON ua.tenant_id=ura.tenant_id AND ua.user_account_id=ura.user_account_id
                   AND ua.status='ACTIVE'
              JOIN app.department d ON d.tenant_id=sa.tenant_id AND d.department_id=sa.department_id
             WHERE sp.tenant_id=? AND sp.user_account_id=? AND sp.employment_status='ACTIVE'
             ORDER BY d.department_name, ua.display_name
            """, tenantId, p.userAccountId());
        Map<String,Object> body = new java.util.LinkedHashMap<>();
        body.put("principals", principals);
        body.put("heads", heads);
        return ResponseEntity.ok(body);
    }

    /**
     * PDF-ST-1b: the parent/guardian contact list for the class teacher's own class(es). Strictly
     * scoped by the caller's own active class_teacher_assignment, so a teacher only ever sees the
     * guardians of students in a section they are the class teacher of. Gated on STUDENT_SEARCH
     * (the class teacher's "own scope" student action); a staff member who is not a class teacher of
     * any section gets an empty list. guardian_profile is tenant-wide under RLS, so the join - not
     * RLS - is what limits this to the caller's class.
     */
    @GetMapping("/teacher/class-guardians")
    public ResponseEntity<List<Map<String,Object>>> teacherClassGuardians(@PathVariable UUID tenantId, Authentication auth) {
        TenantPrincipal p = principal(auth, tenantId);
        List<UUID> authorizedInstitutions = authorizedTeacherInstitutions(tenantId, p, "STUDENT_SEARCH");
        return ResponseEntity.ok(filterTeacherInstitutions(jdbc.queryForList("""
            SELECT stu.full_name AS student_name, stu.student_code AS student_code,
                   sec.institution_id AS institution_id, sec.section_name AS section_name, sc.class_name AS class_name,
                   gp.full_name AS guardian_name, sgl.relationship AS relationship, sgl.is_primary AS is_primary,
                   gp.mobile AS mobile, gp.email AS email
              FROM app.staff_profile sp
              JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id AND sa.staff_profile_id=sp.staff_profile_id
                   AND sa.status='ACTIVE' AND CURRENT_DATE BETWEEN sa.effective_from AND COALESCE(sa.effective_to,DATE '9999-12-31')
              JOIN app.class_teacher_assignment cta ON cta.tenant_id=sa.tenant_id AND cta.staff_assignment_id=sa.staff_assignment_id
                   AND cta.institution_id=sa.institution_id
                   AND CURRENT_DATE BETWEEN cta.effective_from AND COALESCE(cta.effective_to,DATE '9999-12-31')
              JOIN app.section sec ON sec.tenant_id=cta.tenant_id AND sec.section_id=cta.section_id AND sec.institution_id=cta.institution_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id AND sc.institution_id=sec.institution_id
              JOIN app.student_enrollment e ON e.tenant_id=cta.tenant_id AND e.section_id=cta.section_id AND e.institution_id=cta.institution_id
                   AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
              JOIN app.student_profile stu ON stu.tenant_id=e.tenant_id AND stu.student_profile_id=e.student_profile_id AND stu.status='ACTIVE'
              JOIN app.student_guardian_link sgl ON sgl.tenant_id=stu.tenant_id AND sgl.student_profile_id=stu.student_profile_id AND sgl.status='ACTIVE'
              JOIN app.guardian_profile gp ON gp.tenant_id=sgl.tenant_id AND gp.guardian_profile_id=sgl.guardian_profile_id
             WHERE sp.tenant_id=? AND sp.user_account_id=? AND sp.employment_status='ACTIVE'
             ORDER BY sc.class_name, sec.section_name, stu.full_name, sgl.is_primary DESC, gp.full_name
            """, tenantId, p.userAccountId()), authorizedInstitutions));
    }

    @GetMapping("/guardian/children/{studentId}/attendance")
    public ResponseEntity<Map<String,Object>> guardianAttendance(@PathVariable UUID tenantId,@PathVariable UUID studentId,Authentication auth) {
        StudentProfile s=linkedChild(tenantId,auth,studentId); authorizeOwn(tenantId,principal(auth,tenantId),"ATTENDANCE_VIEW_OWN",s.getInstitutionId());
        return ResponseEntity.ok(jdbc.queryForMap("""
            SELECT COUNT(*) FILTER (WHERE ae.status IN ('PRESENT','ABSENT','ON_APPROVED_LEAVE')) AS marked_sessions,
                   COUNT(*) FILTER (WHERE ae.status='PRESENT') AS present_sessions,
                   CASE WHEN COUNT(*) FILTER (WHERE ae.status IN ('PRESENT','ABSENT','ON_APPROVED_LEAVE'))=0 THEN NULL
                        ELSE ROUND(100.0*COUNT(*) FILTER (WHERE ae.status='PRESENT')/
                          COUNT(*) FILTER (WHERE ae.status IN ('PRESENT','ABSENT','ON_APPROVED_LEAVE')),2) END AS attendance_percentage
              FROM app.student_enrollment e JOIN app.attendance_entry ae ON ae.tenant_id=e.tenant_id AND ae.institution_id=e.institution_id AND ae.enrollment_id=e.enrollment_id
              JOIN app.attendance_session ses ON ses.tenant_id=ae.tenant_id AND ses.institution_id=e.institution_id AND ses.attendance_session_id=ae.attendance_session_id AND ses.held_status='HELD'
             WHERE e.tenant_id=? AND e.institution_id=? AND e.student_profile_id=? AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
            """,tenantId,s.getInstitutionId(),s.getStudentProfileId()));
    }

    @GetMapping("/guardian/children/{studentId}/results")
    public ResponseEntity<List<Map<String,Object>>> guardianResults(@PathVariable UUID tenantId,@PathVariable UUID studentId,Authentication auth) {
        StudentProfile s=linkedChild(tenantId,auth,studentId); authorizeOwn(tenantId,principal(auth,tenantId),"RESULT_VIEW_OWN",s.getInstitutionId());
        return ResponseEntity.ok(publishedResults(tenantId,s));
    }

    /** TPA-25: a parent downloads a linked child's published marksheet or report card. Same checks as the list above. */
    @GetMapping(value = "/guardian/children/{studentId}/results/{itemKey}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> guardianResultPdf(@PathVariable UUID tenantId,@PathVariable UUID studentId,
            @PathVariable UUID itemKey,Authentication auth) {
        StudentProfile s=linkedChild(tenantId,auth,studentId); authorizeOwn(tenantId,principal(auth,tenantId),"RESULT_VIEW_OWN",s.getInstitutionId());
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=result.pdf")
                .contentType(MediaType.APPLICATION_PDF).body(resultPdf.render(tenantId,s,itemKey));
    }

    @GetMapping("/guardian/children/{studentId}/fees")
    public ResponseEntity<List<Map<String,Object>>> guardianFees(@PathVariable UUID tenantId,@PathVariable UUID studentId,Authentication auth) {
        StudentProfile s=linkedChild(tenantId,auth,studentId); TenantPrincipal p=principal(auth,tenantId);
        requirePrimaryGuardianFeeLink(tenantId,p,s); authorizeOwn(tenantId,p,"FEE_VIEW_OWN",s.getInstitutionId());
        return ResponseEntity.ok(feeDues(tenantId,s));
    }

    @GetMapping("/guardian/children/{studentId}/receipts")
    public ResponseEntity<List<Map<String,Object>>> guardianReceipts(@PathVariable UUID tenantId,@PathVariable UUID studentId,Authentication auth) {
        StudentProfile s=linkedChild(tenantId,auth,studentId); TenantPrincipal p=principal(auth,tenantId);
        requirePrimaryGuardianFeeLink(tenantId,p,s); authorizeOwn(tenantId,p,"FEE_VIEW_OWN",s.getInstitutionId());
        return ResponseEntity.ok(jdbc.queryForList("""
            SELECT r.receipt_id AS item_key,p.payment_id AS payment_key,r.receipt_label,r.amount,r.issued_at,r.status
              FROM app.student_fee_account fa JOIN app.payment p ON p.tenant_id=fa.tenant_id AND p.institution_id=? AND p.student_fee_account_id=fa.student_fee_account_id
              JOIN app.receipt r ON r.tenant_id=p.tenant_id AND r.institution_id=p.institution_id AND r.payment_id=p.payment_id
             WHERE fa.tenant_id=? AND fa.student_profile_id=? AND p.status='PAID' AND r.status='ISSUED'
             ORDER BY r.issued_at DESC
            """,s.getInstitutionId(),tenantId,s.getStudentProfileId()));
    }

    @GetMapping("/student/exams")
    public ResponseEntity<List<Map<String,Object>>> studentExams(@PathVariable UUID tenantId, Authentication auth) {
        TenantPrincipal p=principal(auth,tenantId); StudentProfile s=ownStudent(tenantId,p);
        authorizeOwn(tenantId,p,"EXAM_SCHEDULE_VIEW_OWN",s.getInstitutionId()); assertStudentLoginAllowed(tenantId,s);
        return ResponseEntity.ok(upcomingExams(tenantId,s,true));
    }

    @GetMapping("/guardian/children/{studentId}/exams")
    public ResponseEntity<List<Map<String,Object>>> guardianExams(@PathVariable UUID tenantId,@PathVariable UUID studentId,Authentication auth) {
        StudentProfile s=linkedChild(tenantId,auth,studentId); authorizeOwn(tenantId,principal(auth,tenantId),"EXAM_SCHEDULE_VIEW_OWN",s.getInstitutionId());
        // Fee matters are for the main (primary) guardian, as on the fee pages.
        return ResponseEntity.ok(upcomingExams(tenantId,s,primaryGuardian(tenantId,principal(auth,tenantId),s)));
    }

    /** The latest risk flag of the child's current enrolment; both values are null when none was computed. */
    @GetMapping("/guardian/children/{studentId}/risk")
    public ResponseEntity<Map<String,Object>> guardianRisk(@PathVariable UUID tenantId,@PathVariable UUID studentId,Authentication auth) {
        StudentProfile s=linkedChild(tenantId,auth,studentId); authorizeOwn(tenantId,principal(auth,tenantId),"RISK_VIEW_OWN",s.getInstitutionId());
        List<Map<String,Object>> flags=jdbc.queryForList("""
            SELECT rf.attendance_level,rf.academic_risk
              FROM app.student_enrollment e
              JOIN app.risk_flag rf ON rf.tenant_id=e.tenant_id AND rf.institution_id=e.institution_id AND rf.enrollment_id=e.enrollment_id
             WHERE e.tenant_id=? AND e.institution_id=? AND e.student_profile_id=?
               AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
             ORDER BY rf.computed_at DESC LIMIT 1
            """,tenantId,s.getInstitutionId(),s.getStudentProfileId());
        Map<String,Object> body=new java.util.LinkedHashMap<>();
        body.put("attendance_level",flags.isEmpty()?null:flags.get(0).get("attendance_level"));
        body.put("academic_risk",flags.isEmpty()?null:flags.get(0).get("academic_risk"));
        return ResponseEntity.ok(body);
    }

    @GetMapping("/guardian/children/{studentId}/leave")
    public ResponseEntity<Map<String,Object>> guardianLeave(@PathVariable UUID tenantId,@PathVariable UUID studentId,Authentication auth) {
        StudentProfile s=linkedChild(tenantId,auth,studentId); authorizeOwn(tenantId,principal(auth,tenantId),"STUDENT_LEAVE_APPLY",s.getInstitutionId());
        Long pending=jdbc.queryForObject("""
            SELECT COUNT(*)
              FROM app.student_enrollment e
              JOIN app.leave_request lr ON lr.tenant_id=e.tenant_id AND lr.institution_id=e.institution_id AND lr.for_enrollment_id=e.enrollment_id
             WHERE e.tenant_id=? AND e.institution_id=? AND e.student_profile_id=?
               AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
               AND lr.status='PENDING'
            """,Long.class,tenantId,s.getInstitutionId(),s.getStudentProfileId());
        return ResponseEntity.ok(Map.of("pending",pending==null?0L:pending));
    }

    /**
     * Next papers of the student's current class (school) or semester (college), from both timetable sources.
     * Only approved timetables are listed: DRAFT and pending-approval ones are never returned.
     * Each paper of an exam cycle also says how the student's own hall ticket stands (READY, HELD, RELEASED or
     * NOT_MADE) and, when held, why in plain words. Papers of the older timetable have no hall ticket fields.
     */
    private List<Map<String,Object>> upcomingExams(UUID tenantId,StudentProfile s,boolean mayKnowFees) {
        List<Map<String,Object>> rows=jdbc.queryForList("""
            WITH mine AS (
                SELECT e.tenant_id,e.institution_id,e.academic_session_id,sec.class_id,sec.semester_id
                  FROM app.student_enrollment e
                  JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.institution_id=e.institution_id AND sec.section_id=e.section_id
                 WHERE e.tenant_id=? AND e.institution_id=? AND e.student_profile_id=?
                   AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
            ), papers AS (
                SELECT es.exam_schedule_id AS item_key,ec.cycle_name AS exam_name,subj.subject_name,es.exam_date,es.start_time,es.end_time,
                       ec.exam_cycle_id
                  FROM mine m
                  JOIN app.exam_cycle ec ON ec.tenant_id=m.tenant_id AND ec.institution_id=m.institution_id
                       AND ec.academic_session_id=m.academic_session_id AND ec.status IN ('SCHEDULED','IN_PROGRESS')
                  JOIN app.exam_schedule es ON es.tenant_id=ec.tenant_id AND es.exam_cycle_id=ec.exam_cycle_id
                  JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.institution_id=m.institution_id
                       AND co.course_offering_id=es.course_offering_id AND (co.class_id=m.class_id OR co.semester_id=m.semester_id)
                  JOIN app.subject subj ON subj.tenant_id=co.tenant_id AND subj.institution_id=co.institution_id AND subj.subject_id=co.subject_id
                UNION ALL
                SELECT it.exam_schedule_item_id,x.exam_name,subj.subject_name,it.exam_date,it.start_time,it.end_time,
                       CAST(NULL AS uuid)
                  FROM mine m
                  JOIN app.exam x ON x.tenant_id=m.tenant_id AND x.institution_id=m.institution_id
                       AND x.academic_session_id=m.academic_session_id AND x.status='SCHEDULED'
                       AND (x.class_id=m.class_id OR x.semester_id=m.semester_id)
                  JOIN app.exam_schedule_item it ON it.tenant_id=x.tenant_id AND it.institution_id=x.institution_id AND it.exam_id=x.exam_id
                  JOIN app.course_offering co ON co.tenant_id=it.tenant_id AND co.institution_id=it.institution_id
                       AND co.course_offering_id=it.course_offering_id AND (co.class_id=m.class_id OR co.semester_id=m.semester_id)
                  JOIN app.subject subj ON subj.tenant_id=co.tenant_id AND subj.institution_id=co.institution_id AND subj.subject_id=co.subject_id
            )
            SELECT p.item_key,p.exam_name,p.subject_name,p.exam_date,p.start_time,p.end_time,p.exam_cycle_id,
                   CASE WHEN p.exam_cycle_id IS NULL THEN NULL
                        WHEN h.hall_ticket_id IS NULL THEN 'NOT_MADE'
                        WHEN NOT h.is_eligible THEN 'HELD'
                        WHEN EXISTS (SELECT 1 FROM app.hall_ticket_override o
                                      WHERE o.tenant_id=h.tenant_id AND o.hall_ticket_id=h.hall_ticket_id) THEN 'RELEASED'
                        ELSE 'READY' END AS hall_ticket_status,
                   CASE WHEN NOT h.is_eligible THEN h.ineligible_reason END AS hall_ticket_reason
              FROM papers p
              LEFT JOIN app.hall_ticket h ON h.tenant_id=? AND h.exam_cycle_id=p.exam_cycle_id AND h.student_profile_id=?
             WHERE p.exam_date>=CURRENT_DATE
             ORDER BY p.exam_date,p.start_time,p.subject_name
             LIMIT 10
            """,tenantId,s.getInstitutionId(),s.getStudentProfileId(),tenantId,s.getStudentProfileId());
        rows.forEach(row->{
            Object reason=row.remove("hall_ticket_reason");
            if(reason!=null) row.put("hall_ticket_note",hallTicketNote(reason.toString(),mayKnowFees));
        });
        return rows;
    }

    /** The stored hold code (ExaminationService.generateHallTickets) in words a family understands. */
    static String hallTicketNote(String reason,boolean mayKnowFees) {
        return switch (reason) {
            case "ATTENDANCE_SHORTAGE" -> "Attendance is below the required level.";
            case "ATTENDANCE_DATA_UNAVAILABLE" -> "Attendance could not be checked.";
            case "FEE_DUES" -> mayKnowFees ? "Some fees are overdue." : ASK_OFFICE;
            case "FEE_BALANCE_UNAVAILABLE" -> mayKnowFees ? "Fees could not be checked." : ASK_OFFICE;
            default -> ASK_OFFICE;
        };
    }

    private static final String ASK_OFFICE="Please ask the office for the reason.";

    private void requirePrimaryGuardianFeeLink(UUID tenantId,TenantPrincipal guardian,StudentProfile child) {
        if (!primaryGuardian(tenantId,guardian,child)) {
            throw new ResourceNotFoundException("Fee information is not available for this linked child.");
        }
    }

    private boolean primaryGuardian(UUID tenantId,TenantPrincipal guardian,StudentProfile child) {
        Boolean primary = jdbc.queryForObject("""
            SELECT EXISTS (
                SELECT 1
                  FROM app.student_guardian_link gl
                  JOIN app.guardian_profile gp
                    ON gp.tenant_id=gl.tenant_id AND gp.guardian_profile_id=gl.guardian_profile_id
                 WHERE gl.tenant_id=? AND gl.student_profile_id=?
                   AND gl.status='ACTIVE' AND gl.is_primary=true
                   AND gp.user_account_id=?
            )
            """,Boolean.class,tenantId,child.getStudentProfileId(),guardian.userAccountId());
        return Boolean.TRUE.equals(primary);
    }

    /** BLK-09: legacy results, published exam cycles and published report cards (see PublishedResultsReader). */
    private List<Map<String,Object>> publishedResults(UUID tenantId,StudentProfile s) {
        return new com.edu360.api.academic.PublishedResultsReader(jdbc)
                .forStudent(tenantId,s.getInstitutionId(),s.getStudentProfileId());
    }

    private List<Map<String,Object>> feeDues(UUID tenantId,StudentProfile s) {
        return jdbc.queryForList("""
            SELECT i.student_installment_id AS item_key,
                   -- UX-35: a parent sees "Overdue" on an unpaid instalment past its due date, as the accountant does.
                   'Instalment '||i.installment_no||CASE WHEN i.due_date<CURRENT_DATE THEN ' · Overdue' ELSE '' END AS title,
                   i.due_date,i.billed_amount,i.installment_no,
                   i.status,(i.due_date<CURRENT_DATE) AS overdue,fa.currency_code
              FROM app.student_fee_account fa JOIN app.fee_assignment f ON f.tenant_id=fa.tenant_id AND f.institution_id=?
                   AND f.student_fee_account_id=fa.student_fee_account_id AND f.status='ACTIVE'
              JOIN app.student_installment i ON i.tenant_id=f.tenant_id AND i.institution_id=f.institution_id
                   AND i.fee_assignment_id=f.fee_assignment_id AND i.student_fee_account_id=fa.student_fee_account_id
             WHERE fa.tenant_id=? AND fa.student_profile_id=? AND fa.status='ACTIVE'
               AND i.status='UNPAID'
             ORDER BY i.due_date,i.installment_no
            """,s.getInstitutionId(),tenantId,s.getStudentProfileId());
    }

    private StudentProfile ownStudent(UUID tenantId,TenantPrincipal p) {
        if (p.userType() != UserType.STUDENT) throw new UnauthorizedException("Student account required.");
        return students.findByTenantIdAndUserAccountId(tenantId,p.userAccountId())
                .filter(s -> "ACTIVE".equals(s.getStatus()))
                .orElseThrow(() -> new ResourceNotFoundException("Active student profile not found."));
    }

    private StudentProfile linkedChild(UUID tenantId,Authentication auth,UUID studentId) {
        TenantPrincipal p=principal(auth,tenantId);
        try { return guardianGuard.requireActiveGuardianChild(tenantId,p,studentId); }
        catch(ResourceNotFoundException ex) { throw new ResourceNotFoundException("This child is not linked to your guardian account."); }
    }

    private void assertStudentLoginAllowed(UUID tenantId,StudentProfile s) {
        Boolean enabled;
        try {
            enabled=jdbc.queryForObject("""
                SELECT CASE WHEN sec.class_id IS NULL THEN true ELSE COALESCE(sc.student_login_enabled,false) END
                  FROM app.student_enrollment e JOIN app.section sec ON sec.tenant_id=e.tenant_id
                       AND sec.section_id=e.section_id AND sec.institution_id=e.institution_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id AND sc.institution_id=sec.institution_id
                       AND sc.institution_id=sec.institution_id
                 WHERE e.tenant_id=? AND e.institution_id=? AND e.student_profile_id=?
                   AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                 ORDER BY e.started_on DESC LIMIT 1
                """,Boolean.class,tenantId,s.getInstitutionId(),s.getStudentProfileId());
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new UnauthorizedException("No active enrollment is available for this student portal. Contact your institution Admin.");
        }
        if(!Boolean.TRUE.equals(enabled)) throw new UnauthorizedException("Student portal access is turned off for this Class. Contact your School Admin.");
    }

    private List<UUID> authorizedTeacherInstitutions(UUID tenantId,TenantPrincipal p,String action) {
        if (p.userType() != UserType.STAFF) throw new UnauthorizedException("Staff account required.");
        List<UUID> institutions=jdbc.queryForList("""
            SELECT DISTINCT sa.institution_id FROM app.staff_profile sp
              JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id AND sa.staff_profile_id=sp.staff_profile_id
             WHERE sp.tenant_id=? AND sp.user_account_id=? AND sp.employment_status='ACTIVE' AND sa.status='ACTIVE' AND CURRENT_DATE BETWEEN sa.effective_from AND COALESCE(sa.effective_to,DATE '9999-12-31')
               AND sa.institution_id IS NOT NULL
            """,UUID.class,tenantId,p.userAccountId());
        if(institutions.isEmpty()) throw new ResourceNotFoundException("No active staff allocation was found for this account.");
        RbacPrincipal rbac = new RbacPrincipal(tenantId,p.userAccountId());
        List<UUID> allowed = new ArrayList<>();
        for (UUID institution : institutions) {
            if (permissions.can(rbac,action,RbacScope.institution(institution),RbacTarget.NONE).allowed()) {
                permissions.authorize(rbac,action,RbacScope.institution(institution),RbacTarget.NONE);
                allowed.add(institution);
            }
        }
        if (allowed.isEmpty()) permissions.authorize(rbac,action,RbacScope.institution(institutions.get(0)),RbacTarget.NONE);
        return List.copyOf(allowed);
    }

    private List<Map<String,Object>> filterTeacherInstitutions(List<Map<String,Object>> rows,List<UUID> allowed) {
        return rows.stream().filter(row -> allowed.contains(row.get("institution_id"))).toList();
    }

    private void authorizeOwn(UUID tenantId,TenantPrincipal p,String action,UUID institutionId) {
        RbacPrincipal principal = new RbacPrincipal(tenantId,p.userAccountId());
        // Personal actions use the authenticated actor's own active scope, and the resolved
        // student's institution must match when the actor's role is institution-scoped.
        RbacScope ownScope = permissions.ownScope(principal);
        if (ownScope.institutionId() != null && !ownScope.institutionId().equals(institutionId)) {
            throw new UnauthorizedException("This personal record is outside your active role's institution.");
        }
        permissions.authorize(principal,action,ownScope,RbacTarget.NONE);
    }

    private void authorize(UUID tenantId,TenantPrincipal p,String action,UUID institutionId) {
        RbacPrincipal rbac = new RbacPrincipal(tenantId,p.userAccountId());
        if (PermissionEvaluatorService.PERSONAL_ACTIONS.contains(action)) {
            RbacScope ownScope = permissions.ownScope(rbac);
            if (ownScope.institutionId() != null && !ownScope.institutionId().equals(institutionId)) {
                throw new UnauthorizedException("This personal record is outside your active role's institution.");
            }
            permissions.authorize(rbac,action,ownScope,RbacTarget.NONE);
            return;
        }
        permissions.authorize(rbac,action,RbacScope.institution(institutionId),RbacTarget.NONE);
    }

    private TenantPrincipal principal(Authentication auth,UUID tenantId) {
        if(auth==null || !(auth.getPrincipal() instanceof TenantPrincipal p))
            throw new UnauthorizedException("Authenticated tenant principal required.");
        if(!tenantId.equals(p.tenantId())) throw new UnauthorizedException("Tenant mismatch between path and authentication.");
        return p;
    }
}
