-- 172: exam rules and patterns in use, university exams, outside marks, college marks approval (batch 2, UD-47).
-- WHAT: links a paper to an exam pattern (app.exam_pattern, D4), keeps the marks of each part, marks an exam cycle as
--       a university exam made by the Controller, and records where a paper submission came from.
-- WHY:  the D4 tables exam_rule / exam_pattern / exam_pattern_component exist but nothing used them. The live marks are
--       on exam_schedule / exam_mark (T7), so the pattern is linked there instead of starting a second marks store.
-- SAFE: only additions. A paper with no pattern works as before; school marks approval (MARKS_SCHOOL) is not touched.
-- Idempotent. Rollback: 172r_v41_exam_features_rollback.sql.
BEGIN;

-- 1. A paper may follow a pattern (internal / external parts). NULL = one total mark, as before.
ALTER TABLE app.exam_schedule ADD COLUMN IF NOT EXISTS exam_pattern_id uuid;
ALTER TABLE app.exam_schedule DROP CONSTRAINT IF EXISTS fk_exam_schedule_pattern;
ALTER TABLE app.exam_schedule ADD CONSTRAINT fk_exam_schedule_pattern
    FOREIGN KEY (tenant_id, exam_pattern_id) REFERENCES app.exam_pattern(tenant_id, exam_pattern_id) ON DELETE RESTRICT;
CREATE INDEX IF NOT EXISTS ix_exam_schedule_pattern ON app.exam_schedule(tenant_id, exam_pattern_id)
    WHERE exam_pattern_id IS NOT NULL;

-- 2. University exams: one group id shared by the cycles of all colleges in the same university exam.
ALTER TABLE app.exam_cycle ADD COLUMN IF NOT EXISTS schedule_owner text NOT NULL DEFAULT 'ADMIN_OR_CLERK';
ALTER TABLE app.exam_cycle ADD COLUMN IF NOT EXISTS university_exam_id uuid;
ALTER TABLE app.exam_cycle DROP CONSTRAINT IF EXISTS ck_exam_cycle_type;
ALTER TABLE app.exam_cycle ADD CONSTRAINT ck_exam_cycle_type
    CHECK (cycle_type IN ('INTERNAL','MID_TERM','FINAL_SEMESTER','UNIVERSITY'));
ALTER TABLE app.exam_cycle DROP CONSTRAINT IF EXISTS ck_exam_cycle_owner;
ALTER TABLE app.exam_cycle ADD CONSTRAINT ck_exam_cycle_owner
    CHECK (schedule_owner IN ('CONTROLLER','ADMIN_OR_CLERK')
       AND (cycle_type = 'UNIVERSITY') = (schedule_owner = 'CONTROLLER')
       AND (cycle_type = 'UNIVERSITY') = (university_exam_id IS NOT NULL));
CREATE UNIQUE INDEX IF NOT EXISTS ux_exam_cycle_university
    ON app.exam_cycle(tenant_id, university_exam_id, institution_id, semester_id)
    WHERE university_exam_id IS NOT NULL;

-- 3. Marks of each part of a paper. exam_mark.marks_obtained stays the total that results read.
CREATE TABLE IF NOT EXISTS app.exam_mark_component (
    tenant_id uuid NOT NULL,
    exam_mark_component_id uuid NOT NULL,
    institution_id uuid NOT NULL,
    exam_mark_id uuid NOT NULL,
    component_id uuid NOT NULL,
    marks_obtained numeric(6,2) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    updated_by uuid NOT NULL,
    row_version integer NOT NULL DEFAULT 1,
    CONSTRAINT pk_exam_mark_component PRIMARY KEY (tenant_id, exam_mark_component_id),
    CONSTRAINT fk_exam_mark_component_mark FOREIGN KEY (tenant_id, exam_mark_id)
        REFERENCES app.exam_mark(tenant_id, exam_mark_id) ON DELETE RESTRICT,
    CONSTRAINT fk_exam_mark_component_component FOREIGN KEY (tenant_id, institution_id, component_id)
        REFERENCES app.exam_pattern_component(tenant_id, institution_id, component_id) ON DELETE RESTRICT,
    CONSTRAINT uq_exam_mark_component UNIQUE (tenant_id, exam_mark_id, component_id),
    CONSTRAINT ck_exam_mark_component_marks CHECK (marks_obtained >= 0),
    CONSTRAINT ck_exam_mark_component_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_exam_mark_component_upd CHECK (updated_at >= created_at)
);
COMMENT ON TABLE app.exam_mark_component IS 'Marks of one part (internal or external) of a paper that follows an exam pattern. Migration 172.';

-- The part must belong to the paper's own pattern, and its marks may not pass that part's maximum [EX-17].
CREATE OR REPLACE FUNCTION app.fn_exam_mark_component_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_max numeric;
BEGIN
  SELECT c.max_marks INTO v_max
    FROM app.exam_mark m
    JOIN app.exam_schedule es ON es.tenant_id = m.tenant_id AND es.exam_schedule_id = m.exam_schedule_id
    JOIN app.exam_pattern_component c ON c.tenant_id = es.tenant_id AND c.exam_pattern_id = es.exam_pattern_id
     AND c.component_id = NEW.component_id
   WHERE m.tenant_id = NEW.tenant_id AND m.exam_mark_id = NEW.exam_mark_id;
  IF v_max IS NULL THEN
    RAISE EXCEPTION 'EXAM_PART_NOT_IN_PATTERN: this part does not belong to the paper''s exam pattern' USING ERRCODE = '23514';
  END IF;
  IF NEW.marks_obtained > v_max THEN
    RAISE EXCEPTION 'EXAM_PART_ABOVE_MAXIMUM: marks are above the maximum of this part' USING ERRCODE = '23514';
  END IF;
  RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS trg_guard ON app.exam_mark_component;
CREATE TRIGGER trg_guard BEFORE INSERT OR UPDATE ON app.exam_mark_component
    FOR EACH ROW EXECUTE FUNCTION app.fn_exam_mark_component_guard();
DROP TRIGGER IF EXISTS trg_touch ON app.exam_mark_component;
CREATE TRIGGER trg_touch BEFORE UPDATE ON app.exam_mark_component FOR EACH ROW EXECUTE FUNCTION app.fn_touch();

ALTER TABLE app.exam_mark_component ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.exam_mark_component FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.exam_mark_component;
CREATE POLICY p_tenant ON app.exam_mark_component
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
DROP POLICY IF EXISTS p_institution ON app.exam_mark_component;
CREATE POLICY p_institution ON app.exam_mark_component AS RESTRICTIVE
    USING (current_setting('app.institution_scope', true) = 'ALL'
           OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]))
    WITH CHECK (current_setting('app.institution_scope', true) = 'ALL'
           OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]));
GRANT SELECT, INSERT, UPDATE, DELETE ON app.exam_mark_component TO edu_app;
GRANT SELECT ON app.exam_mark_component TO edu_report;

-- 4. Where a submission came from: the teacher, or outside marks uploaded by the Examination Clerk [EX-01, PQ-42].
ALTER TABLE app.exam_paper_submission ADD COLUMN IF NOT EXISTS source text NOT NULL DEFAULT 'TEACHER';
ALTER TABLE app.exam_paper_submission ADD COLUMN IF NOT EXISTS source_file_name text;
ALTER TABLE app.exam_paper_submission DROP CONSTRAINT IF EXISTS ck_exam_paper_submission_source;
ALTER TABLE app.exam_paper_submission ADD CONSTRAINT ck_exam_paper_submission_source
    CHECK (source IN ('TEACHER','EXTERNAL') AND (source = 'EXTERNAL') = (source_file_name IS NOT NULL)
       AND char_length(source_file_name) <= 255);

COMMIT;
