BEGIN;

-- Product Owner decision (2026-12-02): the School Admin, owner of a standalone school (TPA-06), gets
-- library management and certificate actions for the own institution. College Admin is not changed.
-- Personal actions (CERTIFICATE_REQUEST, LIBRARY_VIEW_OWN, BOOK_SEARCH_RESERVE as self-service) and
-- locked actions are not granted. Self-approval stays blocked by the service and evaluator.
-- Idempotent.
WITH grants(role_code, action_code, limited_to) AS (
    VALUES
      ('SCHOOL_ADMIN', 'CATALOG_MANAGE', 'Own institution'),
      ('SCHOOL_ADMIN', 'LIBRARY_CARD_ISSUE', 'Own institution'),
      ('SCHOOL_ADMIN', 'BOOK_ISSUE_RETURN', 'Own institution'),
      ('SCHOOL_ADMIN', 'RESERVATION_MANAGE', 'Own institution'),
      ('SCHOOL_ADMIN', 'FINE_COLLECT', 'Own institution'),
      ('SCHOOL_ADMIN', 'FINE_WAIVE', 'Own institution'),
      ('SCHOOL_ADMIN', 'INVENTORY_AUDIT', 'Own institution'),
      ('SCHOOL_ADMIN', 'CERTIFICATE_APPROVE', 'Own institution'),
      ('SCHOOL_ADMIN', 'CERTIFICATE_PREPARE', 'Own institution'),
      ('SCHOOL_ADMIN', 'CERTIFICATE_REVOKE', 'Own institution')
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
   AND sra.action_code IN ('CATALOG_MANAGE', 'LIBRARY_CARD_ISSUE', 'BOOK_ISSUE_RETURN', 'RESERVATION_MANAGE',
        'FINE_COLLECT', 'FINE_WAIVE', 'INVENTORY_AUDIT', 'CERTIFICATE_APPROVE', 'CERTIFICATE_PREPARE', 'CERTIFICATE_REVOKE')
   AND NOT EXISTS (
        SELECT 1 FROM app.role_action existing
         WHERE existing.tenant_id = rd.tenant_id
           AND existing.role_definition_id = rd.role_definition_id
           AND existing.action_code = sra.action_code);

COMMIT;
