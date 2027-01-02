BEGIN;

-- School Admin owns the institution setup guide and needs to configure the
-- attendance geofence and create the initial fee structure. Fee approval
-- remains restricted to the Principal role.
WITH grants(role_code, action_code, limited_to) AS (
    VALUES
      ('SCHOOL_ADMIN', 'STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE', 'Own institution'),
      ('SCHOOL_ADMIN', 'FEE_STRUCTURE_CREATE', 'Own institution')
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

-- Bring existing standard School Admin role definitions in line with the template.
INSERT INTO app.role_action (tenant_id, role_action_id, role_definition_id, action_code, created_by, updated_by)
SELECT rd.tenant_id, gen_random_uuid(), rd.role_definition_id, sra.action_code, rd.created_by, rd.created_by
  FROM app.role_definition rd
  JOIN ref.standard_role_action sra
    ON sra.role_code = rd.base_standard_role
 WHERE rd.role_origin = 'STANDARD'
   AND rd.base_standard_role = 'SCHOOL_ADMIN'
   AND sra.action_code IN ('STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE', 'FEE_STRUCTURE_CREATE')
   AND NOT EXISTS (
        SELECT 1
          FROM app.role_action existing
         WHERE existing.tenant_id = rd.tenant_id
           AND existing.role_definition_id = rd.role_definition_id
           AND existing.action_code = sra.action_code
   );

COMMIT;
