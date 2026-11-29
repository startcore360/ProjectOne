-- Rollback C8 migration 93. Run only when C8 semester-targeted structures are no longer in use.
BEGIN;
DROP INDEX IF EXISTS app.ix_fee_structure_semester_scope;
ALTER TABLE app.fee_structure DROP CONSTRAINT IF EXISTS fk_fee_structure_semester;
ALTER TABLE app.fee_structure DROP CONSTRAINT IF EXISTS ck_fee_structure_r1;
ALTER TABLE app.fee_structure
    ADD CONSTRAINT ck_fee_structure_r1
    CHECK (num_nonnulls(program_year_id, class_id) = 1);
ALTER TABLE app.fee_structure DROP COLUMN IF EXISTS semester_id;
DROP INDEX IF EXISTS app.uq_fee_policy_name_scope;
ALTER TABLE app.fee_policy DROP CONSTRAINT IF EXISTS ck_fee_policy_policy_name;
ALTER TABLE app.fee_policy DROP COLUMN IF EXISTS policy_name;
COMMIT;
