-- Rollback of 169b: removes the three tables again. Roll back 176 and 170 first.
-- Refuses while any of the three holds a row, so no homework mark, feedback or file link is ever lost.
-- WARNING: 01_schema.sql creates these tables too. After this rollback 170 and 176 cannot be applied until 169b is applied again.
BEGIN;
DO $guard$
DECLARE t text; v_found boolean;
BEGIN
  IF EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_homework_status_assignment_id' AND conrelid = to_regclass('app.homework_status')) THEN
    RAISE EXCEPTION 'ROLLBACK_169B_REFUSED: app.homework_status is linked to app.assignment; roll back 176 and 170 first';
  END IF;
  FOREACH t IN ARRAY ARRAY['homework_status', 'assignment_feedback', 'assignment_submission_file'] LOOP
    CONTINUE WHEN to_regclass('app.' || t) IS NULL;
    EXECUTE format('LOCK TABLE app.%I IN ACCESS EXCLUSIVE MODE', t);
    EXECUTE format('SELECT EXISTS (SELECT 1 FROM app.%I)', t) INTO v_found;
    IF v_found THEN
      RAISE EXCEPTION 'ROLLBACK_169B_REFUSED: app.% holds rows; they are never deleted here', t;
    END IF;
  END LOOP;
END;
$guard$;
DROP TABLE IF EXISTS app.homework_status;
DROP TABLE IF EXISTS app.assignment_feedback;
DROP TABLE IF EXISTS app.assignment_submission_file;
COMMIT;
