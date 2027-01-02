BEGIN;
-- Refuses to run while any school (class-based) admission cycle exists.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM app.admission_cycle WHERE class_id IS NOT NULL) THEN
        RAISE EXCEPTION 'ROLLBACK_128_BLOCKED: school admission cycles exist; remove them first';
    END IF;
END $$;

DROP INDEX IF EXISTS app.ix_admission_cycle_class;
DROP INDEX IF EXISTS app.ix_admission_cycle_program;
ALTER TABLE app.admission_cycle DROP CONSTRAINT IF EXISTS ck_admission_cycle_program_or_class;
ALTER TABLE app.admission_cycle DROP CONSTRAINT IF EXISTS fk_admission_cycle_class;
ALTER TABLE app.admission_cycle DROP COLUMN IF EXISTS class_id;
ALTER TABLE app.admission_cycle DROP CONSTRAINT IF EXISTS fk_admission_cycle_program;
ALTER TABLE app.admission_cycle ADD CONSTRAINT fk_admission_cycle_program
    FOREIGN KEY (tenant_id, program_id) REFERENCES app.program (tenant_id, program_id);
ALTER TABLE app.admission_cycle ALTER COLUMN program_id SET NOT NULL;
COMMIT;
