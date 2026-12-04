BEGIN;

-- Product Owner decision (TPA-09, 2026-12-02): the School Admin, as the top post of a school, may lock a
-- term as well as unlock it. Before this the standard template let only the Principal lock
-- (TERM_LOCK) while the School Admin could already unlock (TERM_UNLOCK). A term is open until
-- someone locks it (migration 121), so the top post needs both ends.
WITH grants(role_code, action_code, limited_to) AS (
    VALUES ('SCHOOL_ADMIN', 'TERM_LOCK', 'Own institution')
), missing AS (
    SELECT g.*
      FROM grants g
      JOIN ref.standard_role r ON r.role_code = g.role_code
     WHERE NOT EXISTS (
        SELECT 1 FROM ref.standard_role_action existing
         WHERE existing.role_code = g.role_code AND existing.action_code = g.action_code)
), numbered AS (
    SELECT COALESCE((SELECT max(standard_role_action_id) FROM ref.standard_role_action), 0)
           + row_number() OVER (ORDER BY role_code, action_code) AS id,
           role_code, action_code, limited_to
      FROM missing
)
INSERT INTO ref.standard_role_action (standard_role_action_id, role_code, action_code, limited_to)
SELECT id, role_code, action_code, limited_to FROM numbered
ON CONFLICT DO NOTHING;

-- Bring existing standard School Admin role definitions in line with the template.
INSERT INTO app.role_action (tenant_id, role_action_id, role_definition_id, action_code, created_by, updated_by)
SELECT rd.tenant_id, gen_random_uuid(), rd.role_definition_id, sra.action_code, rd.created_by, rd.created_by
  FROM app.role_definition rd
  JOIN ref.standard_role_action sra ON sra.role_code = rd.base_standard_role
 WHERE rd.role_origin = 'STANDARD'
   AND rd.base_standard_role = 'SCHOOL_ADMIN'
   AND sra.action_code = 'TERM_LOCK'
   AND NOT EXISTS (
        SELECT 1 FROM app.role_action existing
         WHERE existing.tenant_id = rd.tenant_id
           AND existing.role_definition_id = rd.role_definition_id
           AND existing.action_code = sra.action_code);

COMMIT;
