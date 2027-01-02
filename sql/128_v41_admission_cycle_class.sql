-- Product Owner decision: a SCHOOL admits by Class, a COLLEGE admits by Program.
-- Migration 63 made admission_cycle.program_id NOT NULL, so a school could never create a cycle.
-- Rule after this migration: exactly one of program_id / class_id.
-- Institution type is enforced by the composite foreign keys, which include institution_id:
--   class_id   -> app.school_class (only SCHOOL institutions can own a class)
--   program_id -> app.program (needs a department, and only COLLEGE institutions have departments)
-- Row-level security on app.admission_cycle is unchanged.
BEGIN;

ALTER TABLE app.admission_cycle ADD COLUMN IF NOT EXISTS class_id uuid;
ALTER TABLE app.admission_cycle ALTER COLUMN program_id DROP NOT NULL;

ALTER TABLE app.admission_cycle DROP CONSTRAINT IF EXISTS ck_admission_cycle_program_or_class;
ALTER TABLE app.admission_cycle ADD CONSTRAINT ck_admission_cycle_program_or_class
    CHECK (num_nonnulls(program_id, class_id) = 1);

ALTER TABLE app.admission_cycle DROP CONSTRAINT IF EXISTS fk_admission_cycle_class;
ALTER TABLE app.admission_cycle ADD CONSTRAINT fk_admission_cycle_class
    FOREIGN KEY (tenant_id, institution_id, class_id)
    REFERENCES app.school_class (tenant_id, institution_id, class_id);

-- The program must belong to the cycle's own institution (it was only tenant-checked before).
ALTER TABLE app.admission_cycle DROP CONSTRAINT IF EXISTS fk_admission_cycle_program;
ALTER TABLE app.admission_cycle ADD CONSTRAINT fk_admission_cycle_program
    FOREIGN KEY (tenant_id, institution_id, program_id)
    REFERENCES app.program (tenant_id, institution_id, program_id);

CREATE INDEX IF NOT EXISTS ix_admission_cycle_class
    ON app.admission_cycle (tenant_id, institution_id, class_id);
CREATE INDEX IF NOT EXISTS ix_admission_cycle_program
    ON app.admission_cycle (tenant_id, institution_id, program_id);

COMMIT;
