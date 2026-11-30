BEGIN;
DO $guard$
BEGIN
 IF EXISTS(SELECT 1 FROM app.subject_weekly_requirement)
    OR EXISTS(SELECT 1 FROM app.teacher_availability) THEN
  RAISE EXCEPTION 'ROLLBACK_90_REFUSED: timetable requirements or teacher availability exist; export or remove them before rollback';
 END IF;
END
$guard$;
DROP TABLE app.teacher_availability;
DROP TABLE app.subject_weekly_requirement;
COMMIT;
