BEGIN;

-- QA 2026-12-01 (F4, owner decision): the owner posts (School Admin, College Admin, University Admin) add
-- staff, verify staff documents and set institution ID formats (docs/TOP_POST_AUTHORITY_RULES.md rows 22,
-- 167, 168 say "Gains"). The code list PermissionEvaluatorService.TOP_POST_GAINED_ACTIONS already lets
-- owner posts use them; this migration also records the grants so the role screens show them.
-- Idempotent: safe to run on a database that already has some of the rows.

INSERT INTO ref.standard_role_action (standard_role_action_id, role_code, action_code, limited_to) VALUES
  (1852,'COLLEGE_ADMIN','STAFF_RECORD_MANAGE','Own scope (schools: School Admin)'),
  (1853,'UNIVERSITY_ADMIN','STAFF_RECORD_MANAGE','Own scope (schools: School Admin)'),
  (1854,'COLLEGE_ADMIN','STAFF_DOCUMENT_VERIFY','Own scope'),
  (1855,'UNIVERSITY_ADMIN','STAFF_DOCUMENT_VERIFY','Own scope'),
  (1856,'COLLEGE_ADMIN','INSTITUTION_CREATE_DRAFT','Institution ID formats and setup of the owner post'),
  (1857,'SCHOOL_ADMIN','INSTITUTION_CREATE_DRAFT','Institution ID formats and setup of the owner post')
ON CONFLICT DO NOTHING;

-- Backfill: every existing tenant role definition of these three standard roles gets the actions the
-- standard role now holds. The never-allowed trigger accepts them because the standard role holds them.
INSERT INTO app.role_action (tenant_id, role_action_id, role_definition_id, action_code, created_by, updated_by)
SELECT rd.tenant_id, gen_random_uuid(), rd.role_definition_id, s.action_code, rd.created_by, rd.created_by
  FROM app.role_definition rd
  JOIN ref.standard_role_action s
    ON s.role_code = COALESCE(rd.base_standard_role, rd.role_code)
   AND s.action_code IN ('STAFF_RECORD_MANAGE','STAFF_DOCUMENT_VERIFY','INSTITUTION_CREATE_DRAFT')
 WHERE rd.role_origin = 'STANDARD'
   AND rd.role_code IN ('COLLEGE_ADMIN','SCHOOL_ADMIN','UNIVERSITY_ADMIN')
   AND NOT EXISTS (SELECT 1 FROM app.role_action ra
                    WHERE ra.tenant_id = rd.tenant_id AND ra.role_definition_id = rd.role_definition_id
                      AND ra.action_code = s.action_code);

COMMIT;
