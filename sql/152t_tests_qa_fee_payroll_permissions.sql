BEGIN;
DO $$
BEGIN
    -- BLK-03: School Admin is the fee-collection backup.
    IF NOT EXISTS (
        SELECT 1 FROM ref.standard_role_action
         WHERE role_code = 'SCHOOL_ADMIN'
           AND action_code = 'PAYMENT_OFFLINE_RECORD'
           AND limited_to = 'Own institution'
    ) THEN
        RAISE EXCEPTION 'QA_PERM_GAP: School Admin missing PAYMENT_OFFLINE_RECORD';
    END IF;

    -- BLK-07: School Accountant can read staff records so payroll loads.
    IF NOT EXISTS (
        SELECT 1 FROM ref.standard_role_action
         WHERE role_code = 'SCHOOL_ACCOUNTANT'
           AND action_code = 'STAFF_RECORD_VIEW'
           AND limited_to = 'Own scope'
    ) THEN
        RAISE EXCEPTION 'QA_PERM_GAP: School Accountant missing STAFF_RECORD_VIEW';
    END IF;

    -- Fee-structure approval must stay out of the School Admin grant (unchanged guard).
    IF EXISTS (
        SELECT 1 FROM ref.standard_role_action
         WHERE role_code = 'SCHOOL_ADMIN' AND action_code = 'FEE_STRUCTURE_APPROVE'
    ) THEN
        RAISE EXCEPTION 'QA_PERM_LEAK: fee structure approval must remain Principal-only';
    END IF;

    -- Existing standard role definitions must have the new grants backfilled.
    IF EXISTS (
        SELECT 1
          FROM app.role_definition rd
          JOIN ref.standard_role_action sra ON sra.role_code = rd.base_standard_role
         WHERE rd.role_origin = 'STANDARD'
           AND ( (rd.base_standard_role = 'SCHOOL_ADMIN'      AND sra.action_code = 'PAYMENT_OFFLINE_RECORD')
              OR (rd.base_standard_role = 'SCHOOL_ACCOUNTANT' AND sra.action_code = 'STAFF_RECORD_VIEW') )
           AND NOT EXISTS (
                SELECT 1 FROM app.role_action ra
                 WHERE ra.tenant_id = rd.tenant_id
                   AND ra.role_definition_id = rd.role_definition_id
                   AND ra.action_code = sra.action_code
           )
    ) THEN
        RAISE EXCEPTION 'QA_PERM_BACKFILL_GAP: existing standard roles missing the new grants';
    END IF;
END$$;
ROLLBACK;
