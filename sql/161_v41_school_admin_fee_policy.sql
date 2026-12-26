BEGIN;

-- DOC-5 (decided 25 Dec 2026, TPA-22): every School Admin may set up fee items and the fee policy of their own
-- school. Before this only the tenant-wide owner post could, so a school's second Admin was refused.
-- Approving fees (FEE_STRUCTURE_APPROVE) stays with the Principal.
INSERT INTO ref.standard_role_action (standard_role_action_id, role_code, action_code, limited_to)
SELECT COALESCE((SELECT max(standard_role_action_id) FROM ref.standard_role_action), 0) + 1,
       'SCHOOL_ADMIN', 'FEE_POLICY_SET', 'Own institution'
 WHERE NOT EXISTS (SELECT 1 FROM ref.standard_role_action
                    WHERE role_code = 'SCHOOL_ADMIN' AND action_code = 'FEE_POLICY_SET');

-- Tenants that already exist gain it without being set up again.
INSERT INTO app.role_action (tenant_id, role_action_id, role_definition_id, action_code, created_by, updated_by)
SELECT rd.tenant_id, gen_random_uuid(), rd.role_definition_id, 'FEE_POLICY_SET', rd.created_by, rd.created_by
  FROM app.role_definition rd
 WHERE rd.role_origin = 'STANDARD' AND rd.base_standard_role = 'SCHOOL_ADMIN'
   AND NOT EXISTS (SELECT 1 FROM app.role_action existing
                    WHERE existing.tenant_id = rd.tenant_id AND existing.role_definition_id = rd.role_definition_id
                      AND existing.action_code = 'FEE_POLICY_SET');

COMMIT;
