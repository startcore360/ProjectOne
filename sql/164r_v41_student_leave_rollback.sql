BEGIN;

-- Rollback of 164_v41_student_leave.sql. The seeded STUDENT_LEAVE leave types are removed only when no
-- leave request uses them (a request row must never lose its leave type).
DROP TRIGGER IF EXISTS trg_attendance_entry_student_leave ON app.attendance_entry;
DROP FUNCTION IF EXISTS app.fn_attendance_entry_student_leave();
DROP FUNCTION IF EXISTS app.fn_student_leave_apply_attendance(uuid, uuid, uuid);
DROP FUNCTION IF EXISTS app.fn_student_leave_school_days(uuid, uuid, date, date);
DELETE FROM app.leave_type lt
 WHERE lt.audience = 'STUDENT' AND lt.leave_code = 'STUDENT_LEAVE'
   AND NOT EXISTS (SELECT 1 FROM app.leave_request lr
                    WHERE lr.tenant_id = lt.tenant_id AND lr.leave_type_id = lt.leave_type_id);

COMMIT;
