BEGIN;
DO $guard$
BEGIN
 IF EXISTS (SELECT 1 FROM app.staff_daily_attendance) THEN
  RAISE EXCEPTION 'ROLLBACK_99_REFUSED: daily staff attendance history exists';
 END IF;
 IF EXISTS (SELECT 1 FROM app.staff_attendance_rule) THEN
  RAISE EXCEPTION 'ROLLBACK_99_REFUSED: institution attendance rules exist';
 END IF;
END $guard$;
DROP TABLE IF EXISTS app.staff_daily_attendance;
DROP TABLE IF EXISTS app.staff_attendance_rule;
COMMIT;
