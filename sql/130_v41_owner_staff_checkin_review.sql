BEGIN;

-- The owner of a standalone school or college sees staff check-in figures (TPA-01, TPA-06).
INSERT INTO ref.standard_role_action (standard_role_action_id, role_code, action_code, limited_to)
SELECT (SELECT COALESCE(max(standard_role_action_id), 0) FROM ref.standard_role_action) + row_number() OVER (ORDER BY g.role_code),
       g.role_code, 'STAFF_ATTENDANCE_CHECKIN_REVIEW', 'Own institution'
  FROM (VALUES ('SCHOOL_ADMIN'), ('COLLEGE_ADMIN')) AS g(role_code)
 WHERE NOT EXISTS (SELECT 1 FROM ref.standard_role_action x
                    WHERE x.role_code = g.role_code AND x.action_code = 'STAFF_ATTENDANCE_CHECKIN_REVIEW')
ON CONFLICT DO NOTHING;

INSERT INTO app.role_action (tenant_id, role_action_id, role_definition_id, action_code, created_by, updated_by)
SELECT rd.tenant_id, gen_random_uuid(), rd.role_definition_id, 'STAFF_ATTENDANCE_CHECKIN_REVIEW', rd.created_by, rd.created_by
  FROM app.role_definition rd
 WHERE rd.role_origin = 'STANDARD' AND rd.base_standard_role IN ('SCHOOL_ADMIN', 'COLLEGE_ADMIN')
   AND NOT EXISTS (SELECT 1 FROM app.role_action x
                    WHERE x.tenant_id = rd.tenant_id AND x.role_definition_id = rd.role_definition_id
                      AND x.action_code = 'STAFF_ATTENDANCE_CHECKIN_REVIEW');

COMMIT;
