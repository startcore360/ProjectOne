BEGIN;
DROP FUNCTION IF EXISTS app.fn_staff_attendance_eod(uuid,uuid,uuid,date,timestamptz,timestamptz,boolean,boolean,uuid);
DROP TABLE IF EXISTS app.staff_daily_attendance;
DROP TABLE IF EXISTS app.staff_attendance_rule;
COMMIT;
