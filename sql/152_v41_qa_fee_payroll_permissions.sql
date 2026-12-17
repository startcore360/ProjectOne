BEGIN;

-- QA fixes BLK-03 and BLK-07.
--
-- BLK-03: when a standalone school has no School Accountant (or the accountant is
--   absent), the School Admin acts as the fee-collection backup and must be able to
--   record an offline (cash/cheque) payment, exactly like the accountant. Grant the
--   School Admin PAYMENT_OFFLINE_RECORD; fee-structure approval stays Principal-only.
--
-- BLK-07: the payroll screen's staff picker reads the staff directory, which needs
--   STAFF_RECORD_VIEW. The School Accountant already holds the payroll actions
--   (PAYROLL_GENERATE, SALARY_INDIVIDUAL_VIEW) but not STAFF_RECORD_VIEW, so payroll
--   failed to load. Grant the School Accountant STAFF_RECORD_VIEW in their own scope.
WITH grants(role_code, action_code, limited_to) AS (
    VALUES
      ('SCHOOL_ADMIN', 'PAYMENT_OFFLINE_RECORD', 'Own institution'),
      ('SCHOOL_ACCOUNTANT', 'STAFF_RECORD_VIEW', 'Own scope')
), missing AS (
    SELECT g.*
      FROM grants g
      JOIN ref.standard_role r ON r.role_code = g.role_code
     WHERE NOT EXISTS (
        SELECT 1
          FROM ref.standard_role_action existing
         WHERE existing.role_code = g.role_code
           AND existing.action_code = g.action_code
     )
), numbered AS (
    SELECT COALESCE((SELECT max(standard_role_action_id) FROM ref.standard_role_action), 0)
           + row_number() OVER (ORDER BY role_code, action_code) AS id,
           role_code, action_code, limited_to
      FROM missing
)
INSERT INTO ref.standard_role_action (standard_role_action_id, role_code, action_code, limited_to)
SELECT id, role_code, action_code, limited_to
  FROM numbered
ON CONFLICT DO NOTHING;

-- Bring existing standard role definitions in line with the template so live tenants
-- gain the new grants without re-provisioning.
INSERT INTO app.role_action (tenant_id, role_action_id, role_definition_id, action_code, created_by, updated_by)
SELECT rd.tenant_id, gen_random_uuid(), rd.role_definition_id, sra.action_code, rd.created_by, rd.created_by
  FROM app.role_definition rd
  JOIN ref.standard_role_action sra
    ON sra.role_code = rd.base_standard_role
 WHERE rd.role_origin = 'STANDARD'
   AND ( (rd.base_standard_role = 'SCHOOL_ADMIN'      AND sra.action_code = 'PAYMENT_OFFLINE_RECORD')
      OR (rd.base_standard_role = 'SCHOOL_ACCOUNTANT' AND sra.action_code = 'STAFF_RECORD_VIEW') )
   AND NOT EXISTS (
        SELECT 1
          FROM app.role_action existing
         WHERE existing.tenant_id = rd.tenant_id
           AND existing.role_definition_id = rd.role_definition_id
           AND existing.action_code = sra.action_code
   );

COMMIT;
