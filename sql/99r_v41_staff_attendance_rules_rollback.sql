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
DROP FUNCTION IF EXISTS app.fn_staff_attendance_eod(uuid,uuid,uuid,date,timestamptz,timestamptz,boolean,boolean,uuid);
DROP TABLE IF EXISTS app.staff_daily_attendance;
DROP TABLE IF EXISTS app.staff_attendance_rule;
COMMIT;
