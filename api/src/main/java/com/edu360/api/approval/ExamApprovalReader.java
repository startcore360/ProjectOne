package com.edu360.api.approval;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.approval.dto.ApprovalSummaryDto.ExamMarksDetail;
import com.edu360.api.approval.dto.ApprovalSummaryDto.ExamPaper;
import com.edu360.api.approval.dto.ApprovalSummaryDto.ExamTimetableDetail;
import com.edu360.api.approval.dto.ApprovalSummaryDto.StudentMark;

/**
 * WHAT: what an approver must see before approving an exam timetable (EXAM_SCHEDULE_APPROVE) or a paper's marks
 * (MARKS_REVIEW_CLASS_TEACHER, MARKS_APPROVE_PRINCIPAL).
 *
 * WHY (EX-11, EX-17): the requests showed only a title, so papers and marks were approved unseen.
 * Callers check who may read the request before using this class.
 */
final class ExamApprovalReader {

    static final String TIMETABLE_SUBJECT = "EXAM_CYCLE";
    static final String MARKS_SUBJECT = "EXAM_PAPER_SUBMISSION";

    static final String PAPERS_SQL = """
            SELECT sub.subject_name, COALESCE(sc.class_name, sem.label) AS class_name, es.exam_date, es.start_time,
                   es.end_time, es.max_marks, es.pass_marks, COALESCE(r.room_number, r.name) AS room_number,
                   (SELECT string_agg(COALESCE(sp.full_name, ua.display_name), chr(10) ORDER BY COALESCE(sp.full_name, ua.display_name))
                      FROM app.exam_invigilator ei
                      JOIN app.user_account ua ON ua.tenant_id=ei.tenant_id AND ua.user_account_id=ei.staff_user_id
                      LEFT JOIN app.staff_profile sp ON sp.tenant_id=ei.tenant_id AND sp.user_account_id=ei.staff_user_id
                     WHERE ei.tenant_id=es.tenant_id AND ei.exam_schedule_id=es.exam_schedule_id) AS invigilators
              FROM app.exam_schedule es
              JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.course_offering_id=es.course_offering_id
              LEFT JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=co.tenant_id AND sc.class_id=co.class_id
              LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.semester_id=co.semester_id
              LEFT JOIN app.room r ON r.tenant_id=es.tenant_id AND r.room_id=es.room_id
             WHERE es.tenant_id=? AND es.exam_cycle_id=?
             ORDER BY es.exam_date, es.start_time, class_name, sub.subject_name
            """;

    static final String STUDENTS_SQL = """
            SELECT sp.full_name, sp.student_code, em.marks_obtained, em.is_absent
              FROM app.exam_paper_submission ps
              JOIN app.exam_schedule es ON es.tenant_id=ps.tenant_id AND es.exam_schedule_id=ps.exam_schedule_id
              JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.course_offering_id=es.course_offering_id
              JOIN app.student_enrollment e ON e.tenant_id=ps.tenant_id AND e.institution_id=ps.institution_id
               AND e.section_id=ps.section_id AND e.academic_session_id=co.academic_session_id
              JOIN app.student_profile sp ON sp.tenant_id=e.tenant_id AND sp.institution_id=e.institution_id
               AND sp.student_profile_id=e.student_profile_id
              JOIN app.exam_mark em ON em.tenant_id=ps.tenant_id AND em.exam_schedule_id=ps.exam_schedule_id
               AND em.student_profile_id=e.student_profile_id
             WHERE ps.tenant_id=? AND ps.exam_paper_submission_id=?
             ORDER BY sp.full_name, sp.student_code
            """;

    static final String MARKS_HEADER_SQL = """
            SELECT sub.subject_name, CONCAT_WS('-', sc.class_name, sec.section_name) AS section, ec.cycle_name, es.exam_date,
                   es.max_marks, es.pass_marks, COALESCE(sp.full_name, ua.display_name) AS submitted_by
              FROM app.exam_paper_submission ps
              JOIN app.exam_schedule es ON es.tenant_id=ps.tenant_id AND es.exam_schedule_id=ps.exam_schedule_id
              JOIN app.exam_cycle ec ON ec.tenant_id=es.tenant_id AND ec.exam_cycle_id=es.exam_cycle_id
              JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.course_offering_id=es.course_offering_id
              LEFT JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
              JOIN app.section sec ON sec.tenant_id=ps.tenant_id AND sec.section_id=ps.section_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
              JOIN app.user_account ua ON ua.tenant_id=ps.tenant_id AND ua.user_account_id=ps.submitted_by_user_id
              LEFT JOIN app.staff_profile sp ON sp.tenant_id=ps.tenant_id AND sp.user_account_id=ps.submitted_by_user_id
             WHERE ps.tenant_id=? AND ps.exam_paper_submission_id=?
            """;

    /** The same header for a college section, which belongs to a semester instead of a class. */
    static final String COLLEGE_MARKS_HEADER_SQL = MARKS_HEADER_SQL
            .replace("CONCAT_WS('-', sc.class_name, sec.section_name)",
                    "CONCAT_WS('-', CONCAT_WS(' ', pr.program_name, sem.label), sec.section_name)")
            .replace("LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id", """
                    LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.semester_id=sec.semester_id
                    LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
                    LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id""");

    private ExamApprovalReader() {}

    /** One line for the inbox; outside marks also name the uploaded file. Null when it cannot be read. */
    static String collegeMarksTitle(JdbcTemplate jdbc, UUID tenantId, UUID submissionId) {
        return jdbc.query("""
                SELECT CONCAT(CASE WHEN ps.source='EXTERNAL' THEN 'Outside marks' ELSE 'Marks' END, ' · ',
                              COALESCE(sub.subject_name,'Subject'), ' · ',
                              CONCAT_WS('-', CONCAT_WS(' ', pr.program_name, sem.label), sec.section_name), ' · ', ec.cycle_name,
                              ' · File: ' || ps.source_file_name)
                  FROM app.exam_paper_submission ps
                  JOIN app.exam_schedule es ON es.tenant_id=ps.tenant_id AND es.exam_schedule_id=ps.exam_schedule_id
                  JOIN app.exam_cycle ec ON ec.tenant_id=es.tenant_id AND ec.exam_cycle_id=es.exam_cycle_id
                  JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.course_offering_id=es.course_offering_id
                  LEFT JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
                  JOIN app.section sec ON sec.tenant_id=ps.tenant_id AND sec.section_id=ps.section_id
                  LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.semester_id=sec.semester_id
                  LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
                  LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
                 WHERE ps.tenant_id=? AND ps.exam_paper_submission_id=?
                """, (rs, n) -> rs.getString(1), tenantId, submissionId).stream().findFirst().orElse(null);
    }

    /** The timetable, or null when it has no readable paper. */
    static ExamTimetableDetail timetable(JdbcTemplate jdbc, UUID tenantId, UUID cycleId) {
        List<ExamPaper> papers = jdbc.query(PAPERS_SQL, (rs, n) -> new ExamPaper(
                rs.getString("subject_name"), rs.getString("class_name"), rs.getObject("exam_date", LocalDate.class),
                rs.getObject("start_time", LocalTime.class), rs.getObject("end_time", LocalTime.class),
                rs.getBigDecimal("max_marks"), rs.getBigDecimal("pass_marks"), rs.getString("room_number"),
                names(rs.getString("invigilators"))), tenantId, cycleId);
        if (papers.isEmpty()) return null;
        return jdbc.query("SELECT cycle_name, start_date, end_date FROM app.exam_cycle WHERE tenant_id=? AND exam_cycle_id=?",
                (rs, n) -> new ExamTimetableDetail(rs.getString(1), rs.getObject(2, LocalDate.class),
                        rs.getObject(3, LocalDate.class), papers), tenantId, cycleId).stream().findFirst().orElse(null);
    }

    /** The marks that were sent, or null when none can be read. */
    static ExamMarksDetail marks(JdbcTemplate jdbc, UUID tenantId, UUID submissionId) {
        return marks(jdbc, MARKS_HEADER_SQL, tenantId, submissionId);
    }

    static ExamMarksDetail collegeMarks(JdbcTemplate jdbc, UUID tenantId, UUID submissionId) {
        return marks(jdbc, COLLEGE_MARKS_HEADER_SQL, tenantId, submissionId);
    }

    private static ExamMarksDetail marks(JdbcTemplate jdbc, String headerSql, UUID tenantId, UUID submissionId) {
        List<StudentMark> students = jdbc.query(STUDENTS_SQL, (rs, n) -> new StudentMark(rs.getString("full_name"),
                rs.getString("student_code"), rs.getBigDecimal("marks_obtained"), rs.getBoolean("is_absent")),
                tenantId, submissionId);
        if (students.isEmpty()) return null;
        return jdbc.query(headerSql, (rs, n) -> new ExamMarksDetail(rs.getString("subject_name"),
                rs.getString("section"), rs.getString("cycle_name"), rs.getObject("exam_date", LocalDate.class),
                rs.getBigDecimal("max_marks"), rs.getBigDecimal("pass_marks"), rs.getString("submitted_by"), students),
                tenantId, submissionId).stream().findFirst().orElse(null);
    }

    private static List<String> names(String joined) {
        return joined == null || joined.isBlank() ? List.of() : List.of(joined.split("\n"));
    }
}
