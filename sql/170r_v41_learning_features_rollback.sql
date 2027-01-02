-- Rollback of 170. Removes rules only; no row is changed.
BEGIN;
DROP TRIGGER IF EXISTS trg_subject_group_member_guard ON app.subject_group_member;
DROP FUNCTION IF EXISTS app.fn_subject_group_member_guard();
DROP INDEX IF EXISTS app.ux_syllabus_published;
ALTER TABLE app.homework_status DROP CONSTRAINT IF EXISTS fk_homework_status_assignment_id;
ALTER TABLE app.assignment DROP CONSTRAINT IF EXISTS uq_assignment_tiid;
COMMIT;
