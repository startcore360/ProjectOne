BEGIN;
DO $guard$
BEGIN
 IF EXISTS (SELECT 1 FROM app.staff_attendance_correction_request)
    OR EXISTS (SELECT 1 FROM app.staff_attendance_correction_decision)
    OR EXISTS (SELECT 1 FROM app.staff_daily_attendance_revision) THEN
  RAISE EXCEPTION 'ROLLBACK_100_REFUSED: correction requests or decisions exist';
 END IF;
END $guard$;
DROP TRIGGER IF EXISTS trg_staff_attendance_correction_request_immutable ON app.staff_attendance_correction_request;
DROP TRIGGER IF EXISTS trg_staff_attendance_correction_decision_immutable ON app.staff_attendance_correction_decision;
DROP TRIGGER IF EXISTS trg_staff_daily_attendance_revision_scope_guard ON app.staff_daily_attendance_revision;
DROP TRIGGER IF EXISTS trg_staff_daily_attendance_revision_immutable ON app.staff_daily_attendance_revision;
DROP TABLE IF EXISTS app.staff_daily_attendance_revision;
DROP TABLE IF EXISTS app.staff_attendance_correction_decision;
DROP TABLE IF EXISTS app.staff_attendance_correction_request;
DROP FUNCTION IF EXISTS app.fn_staff_daily_attendance_revision_scope_guard();
DROP FUNCTION IF EXISTS app.fn_staff_attendance_correction_no_self_approval();
DROP FUNCTION IF EXISTS app.fn_staff_attendance_correction_append_only();
COMMIT;
