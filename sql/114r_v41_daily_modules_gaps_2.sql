BEGIN;

CREATE OR REPLACE VIEW app.v_attendance_percentage WITH (security_invoker=true) AS
SELECT e.tenant_id,e.institution_id,e.enrollment_id,e.student_profile_id,e.section_id,e.academic_session_id,
       count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD') AS total_valid_sessions,
       count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD' AND a.status='PRESENT') AS sessions_attended,
       count(DISTINCT s.attendance_session_id) FILTER (
        WHERE s.held_status='HELD' AND a.status IS DISTINCT FROM 'PRESENT'
         AND EXISTS(SELECT 1 FROM app.attendance_medical_exemption m
          WHERE m.tenant_id=e.tenant_id AND m.institution_id=e.institution_id
           AND m.enrollment_id=e.enrollment_id AND m.status='APPROVED'
           AND s.attendance_date BETWEEN m.start_date AND m.end_date)
       ) AS exempted_medical_sessions,
       CASE WHEN count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD')=0 THEN 0
        ELSE round(100.0*count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD' AND a.status='PRESENT')
          / count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD'),2) END AS standard_percentage,
       CASE WHEN count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD')=0 THEN 0
        ELSE round(100.0*(count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD' AND a.status='PRESENT')
          + count(DISTINCT s.attendance_session_id) FILTER (
             WHERE s.held_status='HELD' AND a.status IS DISTINCT FROM 'PRESENT'
              AND EXISTS(SELECT 1 FROM app.attendance_medical_exemption m
               WHERE m.tenant_id=e.tenant_id AND m.institution_id=e.institution_id
                AND m.enrollment_id=e.enrollment_id AND m.status='APPROVED'
                AND s.attendance_date BETWEEN m.start_date AND m.end_date)))
          / count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD'),2) END AS adjusted_percentage
FROM app.student_enrollment e
LEFT JOIN app.attendance_session s ON s.tenant_id=e.tenant_id AND s.institution_id=e.institution_id
 AND (s.section_id=e.section_id OR EXISTS(SELECT 1 FROM app.subject_group_member gm
   WHERE gm.tenant_id=s.tenant_id AND gm.institution_id=s.institution_id
    AND gm.subject_group_id=s.subject_group_id AND gm.enrollment_id=e.enrollment_id))
LEFT JOIN app.attendance_entry a ON a.tenant_id=s.tenant_id AND a.institution_id=s.institution_id
 AND a.attendance_session_id=s.attendance_session_id AND a.enrollment_id=e.enrollment_id
 AND a.academic_year=s.academic_year
WHERE e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
GROUP BY e.tenant_id,e.institution_id,e.enrollment_id,e.student_profile_id,e.section_id,e.academic_session_id;

COMMIT;
