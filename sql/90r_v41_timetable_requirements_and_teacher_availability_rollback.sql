BEGIN;
DO $guard$
BEGIN
 IF EXISTS(SELECT 1 FROM app.subject_weekly_requirement)
    OR EXISTS(SELECT 1 FROM app.teacher_availability)
    OR EXISTS(SELECT 1 FROM app.timetable_substitute_suggestion) THEN
  RAISE EXCEPTION 'ROLLBACK_90_REFUSED: timetable requirements, teacher availability or substitute suggestions exist; export or remove them before rollback';
 END IF;
END
$guard$;
DROP TABLE app.timetable_substitute_suggestion;
DROP TABLE app.teacher_availability;
DROP TABLE app.subject_weekly_requirement;
COMMIT;
