-- EDU 360 V4.1 - learning features: homework status, syllabus and subject groups (PART-1, batch 1).
-- 1. Migration 67 replaced app.assignment and dropped the link from app.homework_status. This puts it back.
-- 2. A subject has at most one PUBLISHED syllabus per academic year (D4 syllabus: "Previous version superseded").
-- 3. A subject group takes only students of the same academic year as its subject (D4 subject_group_member).
-- No row is changed. Stops with an error if existing rows break a rule. Rollback: 170r_v41_learning_features_rollback.sql.
BEGIN;

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uq_assignment_tiid' AND conrelid = 'app.assignment'::regclass) THEN
    ALTER TABLE app.assignment ADD CONSTRAINT uq_assignment_tiid UNIQUE (tenant_id, institution_id, assignment_id);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_homework_status_assignment_id' AND conrelid = 'app.homework_status'::regclass) THEN
    ALTER TABLE app.homework_status ADD CONSTRAINT fk_homework_status_assignment_id
      FOREIGN KEY (tenant_id, institution_id, assignment_id)
      REFERENCES app.assignment (tenant_id, institution_id, assignment_id) ON DELETE RESTRICT;
  END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS ux_syllabus_published
  ON app.syllabus (tenant_id, subject_id, academic_session_id) NULLS NOT DISTINCT
  WHERE status = 'PUBLISHED';

CREATE OR REPLACE FUNCTION app.fn_subject_group_member_guard()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF NOT EXISTS (
    SELECT 1
      FROM app.subject_group g
      JOIN app.course_offering co ON co.tenant_id = g.tenant_id AND co.course_offering_id = g.course_offering_id
      JOIN app.student_enrollment e ON e.tenant_id = g.tenant_id AND e.institution_id = g.institution_id
                                   AND e.academic_session_id = co.academic_session_id
     WHERE g.tenant_id = NEW.tenant_id AND g.institution_id = NEW.institution_id
       AND g.subject_group_id = NEW.subject_group_id AND e.enrollment_id = NEW.enrollment_id
  ) THEN
    RAISE EXCEPTION 'SUBJECT_GROUP_SESSION_MISMATCH' USING ERRCODE = '23514';
  END IF;
  RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_subject_group_member_guard ON app.subject_group_member;
CREATE TRIGGER trg_subject_group_member_guard
  BEFORE INSERT OR UPDATE ON app.subject_group_member
  FOR EACH ROW EXECUTE FUNCTION app.fn_subject_group_member_guard();

COMMIT;
