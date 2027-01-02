-- C8: name-based fee setup and explicit college semester targeting.
-- Existing fee ledger, assignment and payment tables remain the only sources of truth.
BEGIN;

ALTER TABLE app.fee_policy ADD COLUMN IF NOT EXISTS policy_name text;
WITH numbered AS (
    SELECT tenant_id, fee_policy_id,
           ROW_NUMBER() OVER (
               PARTITION BY tenant_id, institution_id
               ORDER BY created_at, fee_policy_id
           ) AS policy_no
      FROM app.fee_policy
)
UPDATE app.fee_policy p
   SET policy_name = 'Fee policy ' || n.policy_no::text
  FROM numbered n
 WHERE n.tenant_id=p.tenant_id AND n.fee_policy_id=p.fee_policy_id AND p.policy_name IS NULL;
ALTER TABLE app.fee_policy ALTER COLUMN policy_name SET NOT NULL;
ALTER TABLE app.fee_policy DROP CONSTRAINT IF EXISTS ck_fee_policy_policy_name;
ALTER TABLE app.fee_policy
    ADD CONSTRAINT ck_fee_policy_policy_name
    CHECK (char_length(policy_name) BETWEEN 2 AND 100);
CREATE UNIQUE INDEX IF NOT EXISTS uq_fee_policy_name_scope
    ON app.fee_policy
       (tenant_id, COALESCE(institution_id, '00000000-0000-0000-0000-000000000000'::uuid),
        lower(policy_name));

-- A college structure may target either a complete program year or one semester.
-- Existing school class and program-year structures retain their current representation.
ALTER TABLE app.fee_structure ADD COLUMN IF NOT EXISTS semester_id uuid;
ALTER TABLE app.fee_structure DROP CONSTRAINT IF EXISTS ck_fee_structure_r1;
ALTER TABLE app.fee_structure
    ADD CONSTRAINT ck_fee_structure_r1
    CHECK (num_nonnulls(program_year_id, class_id, semester_id) = 1);
ALTER TABLE app.fee_structure DROP CONSTRAINT IF EXISTS fk_fee_structure_semester;
ALTER TABLE app.fee_structure
    ADD CONSTRAINT fk_fee_structure_semester
    FOREIGN KEY (tenant_id, institution_id, semester_id)
    REFERENCES app.semester (tenant_id, institution_id, semester_id);
CREATE INDEX IF NOT EXISTS ix_fee_structure_semester_scope
    ON app.fee_structure (tenant_id, institution_id, academic_session_id, semester_id)
    WHERE semester_id IS NOT NULL;

COMMENT ON COLUMN app.fee_policy.policy_name IS
    'Tenant/institution-scoped display name for name-based fee policy selection.';
COMMENT ON COLUMN app.fee_structure.semester_id IS
    'Optional college semester target; mutually exclusive with program_year_id and class_id.';

COMMIT;
