BEGIN;
DO $$
BEGIN
    IF (SELECT count(*) FROM ref.standard_role_action
         WHERE role_code = 'SCHOOL_ADMIN' AND action_code = 'FEE_POLICY_SET') <> 1 THEN
        RAISE EXCEPTION 'FEE_POLICY_GAP: School Admin must hold FEE_POLICY_SET exactly once';
    END IF;
    IF EXISTS (SELECT 1 FROM ref.standard_role_action
                WHERE role_code = 'SCHOOL_ADMIN' AND action_code = 'FEE_STRUCTURE_APPROVE') THEN
        RAISE EXCEPTION 'FEE_POLICY_LEAK: approving fees must stay with the Principal';
    END IF;
    IF EXISTS (SELECT 1 FROM app.role_definition rd
                WHERE rd.role_origin = 'STANDARD' AND rd.base_standard_role = 'SCHOOL_ADMIN'
                  AND NOT EXISTS (SELECT 1 FROM app.role_action ra WHERE ra.tenant_id = rd.tenant_id
                                     AND ra.role_definition_id = rd.role_definition_id AND ra.action_code = 'FEE_POLICY_SET')) THEN
        RAISE EXCEPTION 'FEE_POLICY_BACKFILL_GAP: an existing School Admin role is missing FEE_POLICY_SET';
    END IF;
END$$;
ROLLBACK;
