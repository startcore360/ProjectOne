-- Rollback of 172. Refuses to run while the new features hold data, so no marks or exams are lost silently.
BEGIN;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM app.exam_mark_component) OR EXISTS (SELECT 1 FROM app.exam_cycle WHERE cycle_type = 'UNIVERSITY')
     OR EXISTS (SELECT 1 FROM app.exam_schedule WHERE exam_pattern_id IS NOT NULL)
     OR EXISTS (SELECT 1 FROM app.exam_paper_submission WHERE source = 'EXTERNAL') THEN
    RAISE EXCEPTION '172r: exam patterns, university exams or outside marks are in use; remove them first';
  END IF;
END $$;
ALTER TABLE app.exam_paper_submission DROP CONSTRAINT IF EXISTS ck_exam_paper_submission_source;
ALTER TABLE app.exam_paper_submission DROP COLUMN IF EXISTS source_file_name;
ALTER TABLE app.exam_paper_submission DROP COLUMN IF EXISTS source;
DROP TABLE IF EXISTS app.exam_mark_component;
DROP FUNCTION IF EXISTS app.fn_exam_mark_component_guard();
DROP INDEX IF EXISTS app.ux_exam_cycle_university;
ALTER TABLE app.exam_cycle DROP CONSTRAINT IF EXISTS ck_exam_cycle_owner;
ALTER TABLE app.exam_cycle DROP CONSTRAINT IF EXISTS ck_exam_cycle_type;
ALTER TABLE app.exam_cycle ADD CONSTRAINT ck_exam_cycle_type CHECK (cycle_type IN ('INTERNAL','MID_TERM','FINAL_SEMESTER'));
ALTER TABLE app.exam_cycle DROP COLUMN IF EXISTS university_exam_id;
ALTER TABLE app.exam_cycle DROP COLUMN IF EXISTS schedule_owner;
DROP INDEX IF EXISTS app.ix_exam_schedule_pattern;
ALTER TABLE app.exam_schedule DROP CONSTRAINT IF EXISTS fk_exam_schedule_pattern;
ALTER TABLE app.exam_schedule DROP COLUMN IF EXISTS exam_pattern_id;
COMMIT;
