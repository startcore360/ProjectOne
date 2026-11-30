BEGIN;
DROP TRIGGER IF EXISTS trg_staff_attendance_correction_request_immutable ON app.staff_attendance_correction_request;
DROP TRIGGER IF EXISTS trg_staff_attendance_correction_decision_immutable ON app.staff_attendance_correction_decision;
DROP TABLE IF EXISTS app.staff_attendance_correction_decision;
DROP TABLE IF EXISTS app.staff_attendance_correction_request;
DROP FUNCTION IF EXISTS app.fn_staff_attendance_correction_no_self_approval();
DROP FUNCTION IF EXISTS app.fn_staff_attendance_correction_append_only();
COMMIT;
