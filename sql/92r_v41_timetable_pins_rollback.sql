BEGIN;
DO $guard$
BEGIN
 IF EXISTS(SELECT 1 FROM app.timetable_pin) THEN
  RAISE EXCEPTION 'ROLLBACK_92_REFUSED: timetable pins exist; export or remove them before rollback';
 END IF;
END
$guard$;
DROP TRIGGER IF EXISTS trg_touch ON app.timetable_pin;
DROP TRIGGER IF EXISTS trg_timetable_pin_scope_guard ON app.timetable_pin;
DROP FUNCTION IF EXISTS app.fn_timetable_pin_scope_guard();
DROP TABLE app.timetable_pin;
COMMIT;
